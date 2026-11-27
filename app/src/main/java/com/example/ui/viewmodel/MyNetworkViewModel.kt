package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.GunzRadarRepository
import com.example.data.preferences.GUEST_USER_ID
import com.example.data.scanner.DeviceAndNetworkAuditEngines
import com.example.data.scanner.LanNetworkScanner
import com.example.data.security.GuardEventsStore
import com.example.data.security.GuestLocalArchiveStore
import com.example.domain.analyzer.SubnetHelper
import com.example.domain.model.KnownDeviceRecord
import com.example.domain.model.LanDeviceItem
import com.example.domain.model.RouterBaseline
import com.example.domain.model.RouterGuardReport
import com.example.domain.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MyNetworkUiState(
  val scanning: Boolean = false,
  val connectedToWifi: Boolean = true,
  val subnetLabel: String = "-",
  val gatewayIp: String = "-",
  val discoveredDevices: List<LanDeviceItem> = emptyList(),
  val ignoredIps: Set<String> = emptySet(),
  val routerGuardReport: RouterGuardReport? = null,
  val actionMessage: String? = null,
)

@HiltViewModel(assistedFactory = MyNetworkViewModel.Factory::class)
class MyNetworkViewModel
@AssistedInject
constructor(
  @Assisted private val userId: String,
  private val lanScanner: LanNetworkScanner,
  private val auditEngines: DeviceAndNetworkAuditEngines,
  private val guardEventsStore: GuardEventsStore,
  private val repository: GunzRadarRepository,
  private val guestArchive: GuestLocalArchiveStore,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(userId: String): MyNetworkViewModel
  }

  private val isGuest = userId == GUEST_USER_ID
  private val rawScanState = MutableStateFlow(MyNetworkUiState())

  val knownDevicesState: StateFlow<UiState<List<KnownDeviceRecord>>> =
    if (isGuest) {
      guestArchive.knownDevices
        .map<List<KnownDeviceRecord>, UiState<List<KnownDeviceRecord>>> { UiState.Success(it) }
        .stateIn(
          scope = viewModelScope,
          started = SharingStarted.WhileSubscribed(5000L),
          initialValue = UiState.Success(guestArchive.knownDevices.value),
        )
    } else {
      repository
        .observeKnownDevices(userId)
        .map<List<KnownDeviceRecord>, UiState<List<KnownDeviceRecord>>> { UiState.Success(it) }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val rootError = firestoreError ?: error
          Log.w(TAG, "Error observing known LAN devices", rootError)
          emit(UiState.Error(rootError.localizedMessage ?: "Failed to load saved devices"))
        }
        .stateIn(
          scope = viewModelScope,
          started = SharingStarted.WhileSubscribed(5000L),
          initialValue = UiState.Loading,
        )
    }

  val uiState: StateFlow<MyNetworkUiState> =
    combine(rawScanState, knownDevicesState) { scan, knownState ->
        val knownMap =
          (knownState as? UiState.Success)?.data?.associateBy { it.ipAddress }.orEmpty()
        val merged =
          scan.discoveredDevices
            .filterNot { it.ipAddress in scan.ignoredIps }
            .map { dev ->
              val saved = knownMap[dev.ipAddress]
              if (saved != null) {
                dev.copy(customLabel = saved.customLabel, trusted = saved.trusted)
              } else {
                dev
              }
            }
        scan.copy(discoveredDevices = merged)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = MyNetworkUiState(),
      )

  fun scanHomeNetwork() {
    if (rawScanState.value.scanning) return
    rawScanState.update { it.copy(scanning = true, actionMessage = null) }
    viewModelScope.launch {
      val lanDeferred = async { lanScanner.scanLocalNetwork() }
      val routerDeferred = async { auditEngines.runRouterGuard() }
      val snapshot = lanDeferred.await()
      val router = routerDeferred.await()
      rawScanState.update {
        it.copy(
          scanning = false,
          connectedToWifi = snapshot.connectedToWifi,
          subnetLabel = snapshot.subnetLabel,
          gatewayIp = snapshot.gatewayIp.ifBlank { "-" },
          discoveredDevices = snapshot.devices,
          routerGuardReport = router,
          actionMessage = "REFRESHED",
        )
      }
    }
  }

  fun ignoreDevice(ipAddress: String) {
    rawScanState.update { it.copy(ignoredIps = it.ignoredIps + ipAddress) }
  }

  fun restoreIgnoredDevices() {
    rawScanState.update { it.copy(ignoredIps = emptySet(), actionMessage = "RESTORED") }
  }

  fun saveRouterBaseline() {
    val report = rawScanState.value.routerGuardReport ?: return
    if (!report.connectedToWifi || report.ssid.isBlank()) return
    guardEventsStore.saveRouterBaseline(
      RouterBaseline(
        ssid = report.ssid,
        gatewayIp = report.gatewayIp,
        gatewayMac = report.gatewayMac,
        dnsServers = report.dnsServers,
        savedAtMs = System.currentTimeMillis(),
      )
    )
    guardEventsStore.markSsidTrusted(report.ssid, true)
    viewModelScope.launch {
      val refreshed = auditEngines.runRouterGuard()
      rawScanState.update {
        it.copy(routerGuardReport = refreshed, actionMessage = "BASELINE_SAVED")
      }
    }
  }

  fun saveDeviceLabel(device: LanDeviceItem, label: String, trusted: Boolean) {
    viewModelScope.launch {
      if (isGuest) {
        guestArchive.upsertKnownDevice(
          ipAddress = device.ipAddress,
          deviceName = device.deviceName,
          customLabel = label,
          trusted = trusted,
        )
        rawScanState.update { it.copy(actionMessage = "TRUST_LIST_SAVED") }
      } else {
        repository
          .upsertKnownDevice(
            userId = userId,
            ipAddress = device.ipAddress,
            deviceName = device.deviceName,
            customLabel = label,
            trusted = trusted,
          )
          .onSuccess {
            rawScanState.update { it.copy(actionMessage = "TRUST_LIST_SAVED") }
          }
          .onFailure { err ->
            rawScanState.update {
              it.copy(actionMessage = err.localizedMessage ?: "Failed to save label")
            }
          }
      }
    }
  }

  fun deleteSavedDevice(ipAddress: String) {
    viewModelScope.launch {
      val docId = SubnetHelper.sanitizeDeviceId(ipAddress)
      if (isGuest) {
        guestArchive.deleteKnownDevice(docId)
      } else {
        repository.deleteKnownDevice(userId, docId)
      }
      rawScanState.update { it.copy(actionMessage = "DELETED") }
    }
  }

  fun clearMessage() {
    rawScanState.update { it.copy(actionMessage = null) }
  }

  private companion object {
    const val TAG = "MyNetworkVM"
  }
}

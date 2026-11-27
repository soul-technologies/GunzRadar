package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.GunzRadarRepository
import com.example.data.scanner.LanNetworkScanner
import com.example.domain.analyzer.SubnetHelper
import com.example.domain.model.KnownDeviceRecord
import com.example.domain.model.LanDeviceItem
import com.example.domain.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
  val actionMessage: String? = null,
)

@HiltViewModel(assistedFactory = MyNetworkViewModel.Factory::class)
class MyNetworkViewModel
@AssistedInject
constructor(
  @Assisted private val userId: String,
  private val lanScanner: LanNetworkScanner,
  private val repository: GunzRadarRepository,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(userId: String): MyNetworkViewModel
  }

  private val rawScanState = MutableStateFlow(MyNetworkUiState())

  val knownDevicesState: StateFlow<UiState<List<KnownDeviceRecord>>> =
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

  val uiState: StateFlow<MyNetworkUiState> =
    combine(rawScanState, knownDevicesState) { scan, knownState ->
        val knownMap =
          (knownState as? UiState.Success)?.data?.associateBy { it.ipAddress }.orEmpty()
        val merged =
          scan.discoveredDevices.map { dev ->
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
      val snapshot = lanScanner.scanLocalNetwork()
      rawScanState.update {
        it.copy(
          scanning = false,
          connectedToWifi = snapshot.connectedToWifi,
          subnetLabel = snapshot.subnetLabel,
          gatewayIp = snapshot.gatewayIp.ifBlank { "-" },
          discoveredDevices = snapshot.devices,
        )
      }
    }
  }

  fun saveDeviceLabel(device: LanDeviceItem, label: String, trusted: Boolean) {
    viewModelScope.launch {
      repository
        .upsertKnownDevice(
          userId = userId,
          ipAddress = device.ipAddress,
          deviceName = device.deviceName,
          customLabel = label,
          trusted = trusted,
        )
        .onFailure { err ->
          rawScanState.update {
            it.copy(actionMessage = err.localizedMessage ?: "Failed to save label")
          }
        }
    }
  }

  fun deleteSavedDevice(ipAddress: String) {
    viewModelScope.launch {
      repository.deleteKnownDevice(userId, SubnetHelper.sanitizeDeviceId(ipAddress))
    }
  }

  private companion object {
    const val TAG = "MyNetworkVM"
  }
}

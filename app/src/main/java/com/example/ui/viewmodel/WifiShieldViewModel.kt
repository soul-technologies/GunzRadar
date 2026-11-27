package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.GunzRadarRepository
import com.example.data.preferences.GUEST_USER_ID
import com.example.data.scanner.DeviceAndNetworkAuditEngines
import com.example.data.scanner.PublicWifiShieldScanner
import com.example.data.security.GuardEventsStore
import com.example.data.security.GuestLocalArchiveStore
import com.example.data.security.ReportsArchiveRepository
import com.example.data.security.VpnStatsStore
import com.example.domain.model.CertMitmReport
import com.example.domain.model.MacRandomizationStatus
import com.example.domain.model.PdfReportEntry
import com.example.domain.model.RouterBaseline
import com.example.domain.model.RouterGuardReport
import com.example.domain.model.ShieldAuditResult
import com.example.domain.model.ShieldReportRecord
import com.example.domain.model.UiState
import com.example.domain.model.VpnTrafficSnapshot
import com.example.vpn.GunzRadarDnsVpnService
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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WifiShieldUiState(
  val auditing: Boolean = false,
  val lockdownActive: Boolean = false,
  val latestResult: ShieldAuditResult? = null,
  val routerReport: RouterGuardReport? = null,
  val mitmReport: CertMitmReport? = null,
  val macStatus: MacRandomizationStatus? = null,
  val latestPdfEntry: PdfReportEntry? = null,
  val exportingPdf: Boolean = false,
  val actionMessage: String? = null,
)

@HiltViewModel(assistedFactory = WifiShieldViewModel.Factory::class)
class WifiShieldViewModel
@AssistedInject
constructor(
  @Assisted private val userId: String,
  private val shieldScanner: PublicWifiShieldScanner,
  private val auditEngines: DeviceAndNetworkAuditEngines,
  private val repository: GunzRadarRepository,
  private val guestArchive: GuestLocalArchiveStore,
  private val reportsArchive: ReportsArchiveRepository,
  private val vpnStatsStore: VpnStatsStore,
  private val guardEventsStore: GuardEventsStore,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(userId: String): WifiShieldViewModel
  }

  private val isGuest = userId == GUEST_USER_ID
  private val _uiState = MutableStateFlow(WifiShieldUiState())
  val uiState: StateFlow<WifiShieldUiState> = _uiState.asStateFlow()

  val vpnStats: StateFlow<VpnTrafficSnapshot> = vpnStatsStore.snapshot
  val trustedSsids: StateFlow<Set<String>> = guardEventsStore.trustedSsids

  val reportHistory: StateFlow<UiState<List<ShieldReportRecord>>> =
    if (isGuest) {
      guestArchive.shieldReports
        .map<List<ShieldReportRecord>, UiState<List<ShieldReportRecord>>> { UiState.Success(it) }
        .stateIn(
          scope = viewModelScope,
          started = SharingStarted.WhileSubscribed(5000L),
          initialValue = UiState.Success(guestArchive.shieldReports.value),
        )
    } else {
      repository
        .observeShieldReports(userId)
        .map<List<ShieldReportRecord>, UiState<List<ShieldReportRecord>>> { UiState.Success(it) }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val rootError = firestoreError ?: error
          Log.w(TAG, "Error observing shield reports", rootError)
          emit(UiState.Error(rootError.localizedMessage ?: "Failed to load audit history"))
        }
        .stateIn(
          scope = viewModelScope,
          started = SharingStarted.WhileSubscribed(5000L),
          initialValue = UiState.Loading,
        )
    }

  fun runAudit(localizedContext: Context) {
    if (_uiState.value.auditing) return
    _uiState.update { it.copy(auditing = true, actionMessage = null) }
    viewModelScope.launch {
      val shieldDeferred = async { shieldScanner.runAudit(localizedContext) }
      val routerDeferred = async { auditEngines.runRouterGuard() }
      val mitmDeferred = async { auditEngines.runCertMitmCheck() }
      val mac = auditEngines.inspectMacRandomization()

      val shield = shieldDeferred.await()
      val router = routerDeferred.await()
      val mitm = mitmDeferred.await()

      _uiState.update {
        it.copy(
          auditing = false,
          latestResult = shield,
          routerReport = router,
          mitmReport = mitm,
          macStatus = mac,
        )
      }
    }
  }

  /**
   * Executes One-Tap Lockdown after explicit user approval:
   * starts the local-VPN DNS blocker and triggers a full network, router, and MITM audit.
   */
  fun executeOneTapLockdown(appContext: Context, localizedContext: Context) {
    GunzRadarDnsVpnService.start(appContext)
    _uiState.update { it.copy(lockdownActive = true, actionMessage = "LOCKDOWN_ACTIVE") }
    runAudit(localizedContext)
  }

  fun stopDnsBlocker(appContext: Context) {
    GunzRadarDnsVpnService.stop(appContext)
    _uiState.update { it.copy(lockdownActive = false, actionMessage = "VPN_STOPPED") }
  }

  fun exportPdfReport() {
    val audit = _uiState.value.latestResult ?: return
    if (!audit.connectedToWifi || _uiState.value.exportingPdf) return
    _uiState.update { it.copy(exportingPdf = true) }
    viewModelScope.launch {
      reportsArchive
        .generateAndArchivePdf(
          audit = audit,
          routerReport = _uiState.value.routerReport,
          mitmReport = _uiState.value.mitmReport,
          vpnStats = vpnStatsStore.snapshot.value,
        )
        .onSuccess { entry ->
          _uiState.update {
            it.copy(
              exportingPdf = false,
              latestPdfEntry = entry,
              actionMessage = "PDF_SAVED",
            )
          }
        }
        .onFailure { err ->
          _uiState.update {
            it.copy(
              exportingPdf = false,
              actionMessage = err.localizedMessage ?: "PDF export failed",
            )
          }
        }
    }
  }

  fun markCurrentNetworkTrusted(ssid: String, trusted: Boolean) {
    guardEventsStore.markSsidTrusted(ssid, trusted)
    if (trusted) {
      _uiState.value.routerReport?.let { r ->
        if (r.connectedToWifi && r.ssid == ssid) {
          guardEventsStore.saveRouterBaseline(
            RouterBaseline(
              ssid = ssid,
              gatewayIp = r.gatewayIp,
              gatewayMac = r.gatewayMac,
              dnsServers = r.dnsServers,
              savedAtMs = System.currentTimeMillis(),
            )
          )
        }
      }
    }
    _uiState.update { it.copy(actionMessage = "TRUST_UPDATED") }
  }

  fun saveLatestReport() {
    val result = _uiState.value.latestResult ?: return
    if (!result.connectedToWifi) return
    viewModelScope.launch {
      if (isGuest) {
        guestArchive.saveShieldReport(result)
        _uiState.update { it.copy(actionMessage = "SAVED") }
      } else {
        repository
          .saveShieldReport(userId, result)
          .onSuccess { _uiState.update { it.copy(actionMessage = "SAVED") } }
          .onFailure { err ->
            _uiState.update { it.copy(actionMessage = err.localizedMessage ?: "Failed to save") }
          }
      }
    }
  }

  fun deleteReport(reportId: String) {
    viewModelScope.launch {
      if (isGuest) {
        guestArchive.deleteShieldReport(reportId)
      } else {
        repository.deleteShieldReport(userId, reportId)
      }
      _uiState.update { it.copy(actionMessage = "DELETED") }
    }
  }

  fun clearMessage() {
    _uiState.update { it.copy(actionMessage = null) }
  }

  private companion object {
    const val TAG = "WifiShieldVM"
  }
}

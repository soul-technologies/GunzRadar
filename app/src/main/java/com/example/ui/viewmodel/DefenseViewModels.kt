package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.preferences.LocalPreferencesState
import com.example.data.preferences.LocalSettingsRepository
import com.example.data.scanner.DeviceAndNetworkAuditEngines
import com.example.data.scanner.LinkAndFileInspectors
import com.example.data.security.BlocklistRepository
import com.example.data.security.GuardEventsStore
import com.example.data.security.ReportsArchiveRepository
import com.example.data.security.VpnStatsStore
import com.example.domain.model.AccessibilityAuditItem
import com.example.domain.model.ApkAnalysisResult
import com.example.domain.model.AppPrivacyAuditItem
import com.example.domain.model.BlocklistStatus
import com.example.domain.model.CellTowerSnapshot
import com.example.domain.model.CertMitmReport
import com.example.domain.model.FileHashInspectionResult
import com.example.domain.model.LinkCheckResult
import com.example.domain.model.MacRandomizationStatus
import com.example.domain.model.PdfReportEntry
import com.example.domain.model.RouterBaseline
import com.example.domain.model.RouterGuardReport
import com.example.domain.model.TheftSirenStatus
import com.example.domain.model.UsbAlertEvent
import com.example.domain.model.VpnTrafficSnapshot
import com.example.service.NetworkGuardService
import com.example.service.TheftSirenService
import com.example.util.PinSecurityHelper
import com.example.vpn.GunzRadarDnsVpnService
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class DefenseHubViewModel
@Inject
constructor(
  vpnStatsStore: VpnStatsStore,
  guardEventsStore: GuardEventsStore,
  reportsArchiveRepository: ReportsArchiveRepository,
  blocklistRepository: BlocklistRepository,
) : ViewModel() {
  val vpnStats: StateFlow<VpnTrafficSnapshot> = vpnStatsStore.snapshot
  val guardServiceRunning: StateFlow<Boolean> = guardEventsStore.guardServiceRunning
  val sirenStatus: StateFlow<TheftSirenStatus> = guardEventsStore.sirenStatus
  val reports: StateFlow<List<PdfReportEntry>> = reportsArchiveRepository.reports
  val blocklistStatus: StateFlow<BlocklistStatus> = blocklistRepository.status
  val usbAlerts: StateFlow<List<UsbAlertEvent>> = guardEventsStore.usbAlerts
}

@HiltViewModel
class DnsShieldViewModel
@Inject
constructor(
  private val vpnStatsStore: VpnStatsStore,
  private val blocklistRepository: BlocklistRepository,
) : ViewModel() {
  val vpnStats: StateFlow<VpnTrafficSnapshot> = vpnStatsStore.snapshot
  val blocklistStatus: StateFlow<BlocklistStatus> = blocklistRepository.status
  val customBlocked: StateFlow<List<String>> = blocklistRepository.customBlockedList
  val customAllowed: StateFlow<List<String>> = blocklistRepository.customAllowedList

  private val _updatingFeed = MutableStateFlow(false)
  val updatingFeed: StateFlow<Boolean> = _updatingFeed.asStateFlow()

  private val _message = MutableStateFlow<String?>(null)
  val message: StateFlow<String?> = _message.asStateFlow()

  fun startVpn(context: Context) {
    GunzRadarDnsVpnService.start(context)
  }

  fun stopVpn(context: Context) {
    GunzRadarDnsVpnService.stop(context)
  }

  fun refreshFeed() {
    if (_updatingFeed.value) return
    _updatingFeed.value = true
    viewModelScope.launch {
      blocklistRepository
        .refreshFeedFromNetwork()
        .onSuccess { st -> _message.value = st.lastUpdateStatus }
        .onFailure { _message.value = blocklistRepository.status.value.lastUpdateStatus }
      _updatingFeed.value = false
    }
  }

  fun addCustomBlock(domain: String) {
    viewModelScope.launch { blocklistRepository.addCustomBlockedDomain(domain) }
  }

  fun removeCustomBlock(domain: String) {
    viewModelScope.launch { blocklistRepository.removeCustomBlockedDomain(domain) }
  }

  fun addCustomAllow(domain: String) {
    viewModelScope.launch { blocklistRepository.addCustomAllowedDomain(domain) }
  }

  fun removeCustomAllow(domain: String) {
    viewModelScope.launch { blocklistRepository.removeCustomAllowedDomain(domain) }
  }

  fun resetStats() {
    vpnStatsStore.resetStats()
  }

  fun clearMessage() {
    _message.value = null
  }
}

data class InspectorUiState(
  val checkingLink: Boolean = false,
  val linkResult: LinkCheckResult? = null,
  val analyzingApk: Boolean = false,
  val apkResult: ApkAnalysisResult? = null,
  val apkError: String? = null,
  val hashingFile: Boolean = false,
  val fileResult: FileHashInspectionResult? = null,
  val lookingUpVt: Boolean = false,
  val fileError: String? = null,
)

@HiltViewModel
class InspectorViewModel
@Inject
constructor(
  private val inspectors: LinkAndFileInspectors,
  localSettingsRepository: LocalSettingsRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(InspectorUiState())
  val uiState: StateFlow<InspectorUiState> = _uiState.asStateFlow()

  val preferences: StateFlow<LocalPreferencesState> =
    localSettingsRepository.preferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = LocalPreferencesState(),
    )

  fun checkLink(url: String) {
    if (url.isBlank() || _uiState.value.checkingLink) return
    _uiState.update { it.copy(checkingLink = true) }
    viewModelScope.launch {
      val sbKey = preferences.value.safeBrowsingApiKey
      val res = inspectors.checkLink(url, sbKey)
      _uiState.update { it.copy(checkingLink = false, linkResult = res) }
    }
  }

  fun analyzeApk(uri: Uri) {
    _uiState.update { it.copy(analyzingApk = true, apkError = null) }
    viewModelScope.launch {
      inspectors
        .analyzeApkUri(uri)
        .onSuccess { res -> _uiState.update { it.copy(analyzingApk = false, apkResult = res) } }
        .onFailure { err ->
          _uiState.update {
            it.copy(analyzingApk = false, apkError = err.localizedMessage ?: "APK inspection failed")
          }
        }
    }
  }

  fun hashFile(uri: Uri) {
    _uiState.update { it.copy(hashingFile = true, fileError = null) }
    viewModelScope.launch {
      inspectors
        .hashFileUri(uri)
        .onSuccess { res -> _uiState.update { it.copy(hashingFile = false, fileResult = res) } }
        .onFailure { err ->
          _uiState.update {
            it.copy(hashingFile = false, fileError = err.localizedMessage ?: "File hashing failed")
          }
        }
    }
  }

  fun checkVirusTotal() {
    val current = _uiState.value.fileResult ?: return
    if (_uiState.value.lookingUpVt) return
    _uiState.update { it.copy(lookingUpVt = true) }
    viewModelScope.launch {
      val vtKey = preferences.value.virusTotalApiKey
      val vt = inspectors.lookupVirusTotalByHash(current.sha256, vtKey)
      _uiState.update {
        it.copy(lookingUpVt = false, fileResult = current.copy(vtReport = vt))
      }
    }
  }
}

data class DeviceGuardUiState(
  val loadingAccessibility: Boolean = false,
  val accessibilityServices: List<AccessibilityAuditItem> = emptyList(),
  val loadingPrivacy: Boolean = false,
  val privacyApps: List<AppPrivacyAuditItem> = emptyList(),
  val includeSystemApps: Boolean = false,
  val samplingCell: Boolean = false,
  val cellError: String? = null,
)

@HiltViewModel
class DeviceGuardViewModel
@Inject
constructor(
  private val engines: DeviceAndNetworkAuditEngines,
  private val guardEventsStore: GuardEventsStore,
  private val localSettingsRepository: LocalSettingsRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(DeviceGuardUiState())
  val uiState: StateFlow<DeviceGuardUiState> = _uiState.asStateFlow()

  val sirenStatus: StateFlow<TheftSirenStatus> = guardEventsStore.sirenStatus
  val sirenReason: StateFlow<String> = guardEventsStore.sirenReason
  val usbAlerts: StateFlow<List<UsbAlertEvent>> = guardEventsStore.usbAlerts
  val cellHistory: StateFlow<List<CellTowerSnapshot>> = guardEventsStore.cellHistory
  val guardServiceRunning: StateFlow<Boolean> = guardEventsStore.guardServiceRunning

  val preferences: StateFlow<LocalPreferencesState> =
    localSettingsRepository.preferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = LocalPreferencesState(),
    )

  fun refreshAccessibility() {
    _uiState.update { it.copy(loadingAccessibility = true) }
    viewModelScope.launch {
      val items = engines.auditAccessibilityServices()
      _uiState.update { it.copy(loadingAccessibility = false, accessibilityServices = items) }
    }
  }

  fun refreshPrivacyApps(includeSystem: Boolean = _uiState.value.includeSystemApps) {
    _uiState.update { it.copy(loadingPrivacy = true, includeSystemApps = includeSystem) }
    viewModelScope.launch {
      val apps = engines.auditInstalledAppsPrivacy(includeSystem)
      _uiState.update { it.copy(loadingPrivacy = false, privacyApps = apps) }
    }
  }

  fun sampleCellTower() {
    _uiState.update { it.copy(samplingCell = true, cellError = null) }
    viewModelScope.launch {
      engines
        .sampleCellTower()
        .onFailure { err ->
          _uiState.update { it.copy(cellError = err.localizedMessage ?: "Cell info unavailable") }
        }
      _uiState.update { it.copy(samplingCell = false) }
    }
  }

  fun toggleGuardService(context: Context, enable: Boolean) {
    viewModelScope.launch {
      localSettingsRepository.setAutoPromptPublicWifi(enable)
      if (enable) NetworkGuardService.start(context) else NetworkGuardService.stop(context)
    }
  }

  fun setAndArmTheftSiren(context: Context, newPin: String? = null) {
    viewModelScope.launch {
      if (!newPin.isNullOrBlank()) {
        localSettingsRepository.setTheftPin(newPin)
      }
      TheftSirenService.arm(context)
    }
  }

  fun tryDisarmWithPin(context: Context, candidatePin: String): Boolean {
    val prefs = preferences.value
    val ok = PinSecurityHelper.verifyPin(candidatePin, prefs.theftPinSalt, prefs.theftPinHash)
    if (ok) {
      TheftSirenService.disarm(context)
    }
    return ok
  }
}

data class NetworkToolsUiState(
  val runningRouter: Boolean = false,
  val routerReport: RouterGuardReport? = null,
  val runningMitm: Boolean = false,
  val mitmReport: CertMitmReport? = null,
  val macStatus: MacRandomizationStatus? = null,
  val statusMessage: String? = null,
)

@HiltViewModel
class NetworkToolsAndAcademyViewModel
@Inject
constructor(
  private val engines: DeviceAndNetworkAuditEngines,
  private val guardEventsStore: GuardEventsStore,
  private val reportsArchive: ReportsArchiveRepository,
  private val localSettingsRepository: LocalSettingsRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(NetworkToolsUiState())
  val uiState: StateFlow<NetworkToolsUiState> = _uiState.asStateFlow()

  val reports: StateFlow<List<PdfReportEntry>> = reportsArchive.reports
  val preferences: StateFlow<LocalPreferencesState> =
    localSettingsRepository.preferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = LocalPreferencesState(),
    )

  fun runAllNetworkChecks() {
    viewModelScope.launch {
      _uiState.update { it.copy(runningRouter = true, runningMitm = true) }
      val router = engines.runRouterGuard()
      val mac = engines.inspectMacRandomization()
      _uiState.update { it.copy(runningRouter = false, routerReport = router, macStatus = mac) }
      val mitm = engines.runCertMitmCheck()
      _uiState.update { it.copy(runningMitm = false, mitmReport = mitm) }
    }
  }

  fun saveRouterBaseline() {
    val r = _uiState.value.routerReport ?: return
    if (!r.connectedToWifi || r.ssid.isBlank()) return
    guardEventsStore.saveRouterBaseline(
      RouterBaseline(
        ssid = r.ssid,
        gatewayIp = r.gatewayIp,
        gatewayMac = r.gatewayMac,
        dnsServers = r.dnsServers,
        savedAtMs = System.currentTimeMillis(),
      )
    )
    guardEventsStore.markSsidTrusted(r.ssid, true)
    runAllNetworkChecks()
    _uiState.update { it.copy(statusMessage = "BASELINE_SAVED") }
  }

  fun getShareUri(entry: PdfReportEntry): Uri? = reportsArchive.getShareUri(entry)

  fun deleteReport(entry: PdfReportEntry) {
    reportsArchive.deleteReport(entry)
  }

  fun toggleIotStep(stepId: String) {
    viewModelScope.launch { localSettingsRepository.toggleIotStep(stepId) }
  }

  fun toggleTrainerStep(stepId: String) {
    viewModelScope.launch { localSettingsRepository.toggleTrainerStep(stepId) }
  }

  fun clearMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }
}

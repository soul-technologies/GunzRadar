package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.lab.LocalPracticeServer
import com.example.data.lab.NetworkScanLabEngine
import com.example.data.lab.WebReconLabEngine
import com.example.data.preferences.LocalPreferencesState
import com.example.data.preferences.LocalSettingsRepository
import com.example.domain.analyzer.LabTargetValidator
import com.example.domain.model.DefaultCredCheckResult
import com.example.domain.model.HttpHeadersAuditResult
import com.example.domain.model.LanTargetValidation
import com.example.domain.model.LocalPracticeServerState
import com.example.domain.model.PassiveReconResult
import com.example.domain.model.PortScanRangeMode
import com.example.domain.model.PortScanResult
import com.example.domain.model.TlsAuditResult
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
class SecurityLabHubViewModel
@Inject
constructor(
  private val practiceServer: LocalPracticeServer,
  private val networkScanLabEngine: NetworkScanLabEngine,
  private val localSettingsRepository: LocalSettingsRepository,
) : ViewModel() {

  val practiceServerState: StateFlow<LocalPracticeServerState> = practiceServer.state

  val preferences: StateFlow<LocalPreferencesState> =
    localSettingsRepository.preferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = LocalPreferencesState(),
    )

  fun startPracticeServer(): LocalPracticeServerState = practiceServer.start()

  fun stopPracticeServer(): LocalPracticeServerState = practiceServer.stop()

  fun activeWifiSubnetAndGateway(): Pair<String?, String?> =
    networkScanLabEngine.getActiveWifiContext()

  fun resolvePrefillTarget(template: String): String {
    val srv =
      if (template.startsWith("__LOCAL_")) {
        if (practiceServerState.value.running) practiceServerState.value else practiceServer.start()
      } else {
        practiceServerState.value
      }
    return when (template) {
      "__GATEWAY__" -> activeWifiSubnetAndGateway().second ?: "127.0.0.1"
      "__LOCAL_ADMIN__" -> "${srv.baseUrl}/admin"
      "__LOCAL_MISSING_HEADERS__" -> "${srv.baseUrl}/missing-headers"
      else -> template
    }
  }

  fun completeExercise(exerciseId: String, xpReward: Int, quizPassed: Boolean) {
    viewModelScope.launch {
      localSettingsRepository.recordLabExerciseCompletion(exerciseId, xpReward, quizPassed)
    }
  }

  fun resetLabProgress() {
    viewModelScope.launch {
      localSettingsRepository.resetLabProgress()
    }
  }
}

data class NetLabToolsUiState(
  // Tool 1: Port Scanner
  val portTargetIp: String = "127.0.0.1",
  val portRangeMode: PortScanRangeMode = PortScanRangeMode.TOP_100,
  val customPortsSpec: String = "22,80,443,8080,18080",
  val portScanning: Boolean = false,
  val portResult: PortScanResult? = null,
  val portErrorCode: String? = null,
  // Tool 2: Default Credential Checker
  val credTargetUrl: String = "",
  val credChecking: Boolean = false,
  val credResult: DefaultCredCheckResult? = null,
  val credErrorCode: String? = null,
  val remainingCredAttempts: Int = 3,
  // Tool 3: TLS Checker
  val tlsHost: String = "example.com",
  val tlsPortText: String = "443",
  val tlsChecking: Boolean = false,
  val tlsResult: TlsAuditResult? = null,
  val tlsError: String? = null,
  // Tool 4: HTTP Security Headers
  val headersUrl: String = "https://example.com",
  val headersChecking: Boolean = false,
  val headersResult: HttpHeadersAuditResult? = null,
  val headersError: String? = null,
  // Tool 5: Passive Recon
  val reconDomain: String = "example.com",
  val reconRunning: Boolean = false,
  val reconResult: PassiveReconResult? = null,
  val reconError: String? = null,
)

@HiltViewModel
class NetworkLabToolsViewModel
@Inject
constructor(
  private val networkEngine: NetworkScanLabEngine,
  private val webReconEngine: WebReconLabEngine,
  private val practiceServer: LocalPracticeServer,
) : ViewModel() {

  private val _uiState = MutableStateFlow(NetLabToolsUiState())
  val uiState: StateFlow<NetLabToolsUiState> = _uiState.asStateFlow()

  val practiceServerState: StateFlow<LocalPracticeServerState> = practiceServer.state

  fun activeWifiContext(): Pair<String?, String?> = networkEngine.getActiveWifiContext()

  // --- Tool 1: Port Scanner ---
  fun setPortTarget(ip: String) {
    _uiState.update { it.copy(portTargetIp = ip, portErrorCode = null) }
  }

  fun setPortRangeMode(mode: PortScanRangeMode) {
    _uiState.update { it.copy(portRangeMode = mode, portErrorCode = null) }
  }

  fun setCustomPorts(spec: String) {
    _uiState.update { it.copy(customPortsSpec = spec, portErrorCode = null) }
  }

  fun validatePortTargetBeforeConfirm(): LanTargetValidation =
    networkEngine.validateOwnLanHost(_uiState.value.portTargetIp)

  fun runPortScan() {
    val s = _uiState.value
    if (s.portScanning) return
    _uiState.update { it.copy(portScanning = true, portErrorCode = null) }
    viewModelScope.launch {
      val res = networkEngine.scanPorts(s.portTargetIp, s.portRangeMode, s.customPortsSpec)
      res
        .onSuccess { report ->
          _uiState.update { it.copy(portScanning = false, portResult = report, portErrorCode = null) }
        }
        .onFailure { err ->
          _uiState.update {
            it.copy(portScanning = false, portErrorCode = err.message ?: "SCAN_FAILED")
          }
        }
    }
  }

  // --- Tool 2: Default Cred Checker ---
  fun setCredTargetUrl(url: String) {
    _uiState.update {
      it.copy(
        credTargetUrl = url,
        credErrorCode = null,
        remainingCredAttempts = networkEngine.remainingCredentialAttempts(url),
      )
    }
  }

  fun validateCredTargetBeforeConfirm(): LanTargetValidation {
    val norm = LabTargetValidator.normalizeHttpUrl(_uiState.value.credTargetUrl) ?: ""
    val host = runCatching { java.net.URI(norm).host.orEmpty() }.getOrDefault("")
    return networkEngine.validateOwnLanHost(host)
  }

  fun runDefaultCredCheck() {
    val s = _uiState.value
    if (s.credChecking) return
    _uiState.update { it.copy(credChecking = true, credErrorCode = null) }
    viewModelScope.launch {
      val res = networkEngine.checkDefaultCredentials(s.credTargetUrl)
      res
        .onSuccess { report ->
          _uiState.update {
            it.copy(
              credChecking = false,
              credResult = report,
              credErrorCode = null,
              remainingCredAttempts = networkEngine.remainingCredentialAttempts(s.credTargetUrl),
            )
          }
        }
        .onFailure { err ->
          _uiState.update {
            it.copy(
              credChecking = false,
              credErrorCode = err.message ?: "CRED_CHECK_FAILED",
              remainingCredAttempts = networkEngine.remainingCredentialAttempts(s.credTargetUrl),
            )
          }
        }
    }
  }

  // --- Tool 3: TLS Checker ---
  fun setTlsInput(host: String, portText: String) {
    _uiState.update { it.copy(tlsHost = host, tlsPortText = portText, tlsError = null) }
  }

  fun runTlsCheck() {
    val s = _uiState.value
    if (s.tlsChecking) return
    val port = s.tlsPortText.toIntOrNull()?.takeIf { it in 1..65535 } ?: 443
    _uiState.update { it.copy(tlsChecking = true, tlsError = null) }
    viewModelScope.launch {
      networkEngine.inspectTlsHost(s.tlsHost, port)
        .onSuccess { r -> _uiState.update { it.copy(tlsChecking = false, tlsResult = r) } }
        .onFailure { e -> _uiState.update { it.copy(tlsChecking = false, tlsError = e.localizedMessage) } }
    }
  }

  // --- Tool 4: HTTP Security Headers ---
  fun setHeadersUrl(url: String) {
    _uiState.update { it.copy(headersUrl = url, headersError = null) }
  }

  fun runHeadersAudit() {
    val s = _uiState.value
    if (s.headersChecking) return
    _uiState.update { it.copy(headersChecking = true, headersError = null) }
    viewModelScope.launch {
      webReconEngine.auditHttpHeaders(s.headersUrl)
        .onSuccess { r -> _uiState.update { it.copy(headersChecking = false, headersResult = r) } }
        .onFailure { e -> _uiState.update { it.copy(headersChecking = false, headersError = e.localizedMessage) } }
    }
  }

  // --- Tool 5: Passive Recon ---
  fun setReconDomain(domain: String) {
    _uiState.update { it.copy(reconDomain = domain, reconError = null) }
  }

  fun runPassiveRecon() {
    val s = _uiState.value
    if (s.reconRunning) return
    _uiState.update { it.copy(reconRunning = true, reconError = null) }
    viewModelScope.launch {
      webReconEngine.runPassiveRecon(s.reconDomain)
        .onSuccess { r -> _uiState.update { it.copy(reconRunning = false, reconResult = r) } }
        .onFailure { e -> _uiState.update { it.copy(reconRunning = false, reconError = e.localizedMessage) } }
    }
  }
}

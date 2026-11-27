package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.lab.DeviceApkRouteLabEngine
import com.example.data.security.VpnStatsStore
import com.example.domain.analyzer.CryptoAndEncodingLabEngine
import com.example.domain.model.DeepApkReport
import com.example.domain.model.InstalledAppSummary
import com.example.domain.model.JwtDecodeResult
import com.example.domain.model.LabWifiScanResult
import com.example.domain.model.NetRouteToolResult
import com.example.domain.model.PasswordStrengthResult
import com.example.domain.model.RogueDhcpArpReport
import com.example.domain.model.VpnTrafficSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DeviceCryptoLabUiState(
  // Tool 6: Hash / Encoding / JWT / Password
  val cryptoInputText: String = "Hello GunzRadar",
  val hashesMap: Map<String, String> = CryptoAndEncodingLabEngine.computeAllHashes("Hello GunzRadar"),
  val hashIdentifyInput: String = "",
  val hashIdentifyResult: String = "",
  val encodeInput: String = "Hello GunzRadar",
  val encodeOutput: String = "",
  val encodeError: String? = null,
  val jwtInput: String =
    "eyJhbGciOiJub25lIiwidHlwIjoiSldUIn0.eyJzdWIiOiJsYWItc3R1ZGVudCIsInJvbGUiOiJndWVzdCIsImV4cCI6MTYwMDAwMDAwMH0.",
  val jwtResult: JwtDecodeResult? = null,
  val passwordInput: String = "",
  val passwordStrength: PasswordStrengthResult = CryptoAndEncodingLabEngine.evaluatePasswordStrength(""),
  // Tool 7: Deep Static APK Analyzer
  val installedApps: List<InstalledAppSummary> = emptyList(),
  val loadingApps: Boolean = false,
  val apkAnalyzing: Boolean = false,
  val apkReport: DeepApkReport? = null,
  val apkError: String? = null,
  // Tool 8: Wi-Fi Analyzer
  val wifiResult: LabWifiScanResult? = null,
  // Tool 9: Ping / Traceroute / Own-Device Connections
  val routeTargetHost: String = "1.1.1.1",
  val routeRunning: Boolean = false,
  val routeResult: NetRouteToolResult? = null,
  val routeError: String? = null,
  // Tool 10: Rogue DHCP / ARP Check
  val dhcpChecking: Boolean = false,
  val dhcpReport: RogueDhcpArpReport? = null,
)

@HiltViewModel
class DeviceCryptoLabViewModel
@Inject
constructor(
  private val deviceEngine: DeviceApkRouteLabEngine,
  vpnStatsStore: VpnStatsStore,
) : ViewModel() {

  private val _uiState = MutableStateFlow(DeviceCryptoLabUiState())
  val uiState: StateFlow<DeviceCryptoLabUiState> = _uiState.asStateFlow()

  val vpnSnapshot: StateFlow<VpnTrafficSnapshot> = vpnStatsStore.snapshot

  init {
    refreshOwnDeviceConnections()
  }

  // --- Tool 6: Crypto & Encoding ---
  fun applyPrefillCryptoOrJwt(value: String) {
    if (value.count { it == '.' } in 1..2 && value.length > 24) {
      updateJwtInput(value)
    } else {
      updateCryptoHashInput(value)
      updateEncodeInput(value)
    }
  }

  fun updateCryptoHashInput(text: String) {
    _uiState.update {
      it.copy(
        cryptoInputText = text,
        hashesMap = CryptoAndEncodingLabEngine.computeAllHashes(text),
      )
    }
  }

  fun updateHashIdentifyInput(text: String) {
    _uiState.update {
      it.copy(
        hashIdentifyInput = text,
        hashIdentifyResult = CryptoAndEncodingLabEngine.identifyHashFormat(text),
      )
    }
  }

  fun updateEncodeInput(text: String) {
    _uiState.update { it.copy(encodeInput = text, encodeError = null) }
  }

  fun runBase64Encode() {
    val out = CryptoAndEncodingLabEngine.encodeBase64(_uiState.value.encodeInput)
    _uiState.update { it.copy(encodeOutput = out, encodeError = null) }
  }

  fun runBase64Decode() {
    CryptoAndEncodingLabEngine.decodeBase64(_uiState.value.encodeInput)
      .onSuccess { out -> _uiState.update { it.copy(encodeOutput = out, encodeError = null) } }
      .onFailure { e -> _uiState.update { it.copy(encodeError = e.localizedMessage) } }
  }

  fun runUrlEncode() {
    val out = CryptoAndEncodingLabEngine.encodeUrl(_uiState.value.encodeInput)
    _uiState.update { it.copy(encodeOutput = out, encodeError = null) }
  }

  fun runUrlDecode() {
    CryptoAndEncodingLabEngine.decodeUrl(_uiState.value.encodeInput)
      .onSuccess { out -> _uiState.update { it.copy(encodeOutput = out, encodeError = null) } }
      .onFailure { e -> _uiState.update { it.copy(encodeError = e.localizedMessage) } }
  }

  fun runHexEncode() {
    val out = CryptoAndEncodingLabEngine.encodeHex(_uiState.value.encodeInput)
    _uiState.update { it.copy(encodeOutput = out, encodeError = null) }
  }

  fun runHexDecode() {
    CryptoAndEncodingLabEngine.decodeHex(_uiState.value.encodeInput)
      .onSuccess { out -> _uiState.update { it.copy(encodeOutput = out, encodeError = null) } }
      .onFailure { e -> _uiState.update { it.copy(encodeError = e.localizedMessage) } }
  }

  fun updateJwtInput(token: String) {
    _uiState.update {
      it.copy(
        jwtInput = token,
        jwtResult = CryptoAndEncodingLabEngine.decodeJwt(token),
      )
    }
  }

  fun decodeCurrentJwt() {
    _uiState.update {
      it.copy(jwtResult = CryptoAndEncodingLabEngine.decodeJwt(it.jwtInput))
    }
  }

  fun updatePasswordInput(pass: String) {
    _uiState.update {
      it.copy(
        passwordInput = pass,
        passwordStrength = CryptoAndEncodingLabEngine.evaluatePasswordStrength(pass),
      )
    }
  }

  fun generatePassword(length: Int = 16, includeSymbols: Boolean = true) {
    val pw = CryptoAndEncodingLabEngine.generateSecurePassword(length, includeSymbols)
    updatePasswordInput(pw)
  }

  // --- Tool 7: Deep Static APK Analyzer ---
  fun loadInstalledAppsIfNeeded() {
    if (_uiState.value.installedApps.isNotEmpty() || _uiState.value.loadingApps) return
    _uiState.update { it.copy(loadingApps = true) }
    viewModelScope.launch {
      val list = deviceEngine.listInstalledApps()
      _uiState.update { it.copy(loadingApps = false, installedApps = list) }
    }
  }

  fun analyzeInstalledPackage(packageName: String) {
    if (_uiState.value.apkAnalyzing) return
    _uiState.update { it.copy(apkAnalyzing = true, apkError = null) }
    viewModelScope.launch {
      deviceEngine.analyzeInstalledPackage(packageName)
        .onSuccess { r -> _uiState.update { it.copy(apkAnalyzing = false, apkReport = r) } }
        .onFailure { e -> _uiState.update { it.copy(apkAnalyzing = false, apkError = e.localizedMessage) } }
    }
  }

  fun analyzePickedApk(uri: Uri) {
    if (_uiState.value.apkAnalyzing) return
    _uiState.update { it.copy(apkAnalyzing = true, apkError = null) }
    viewModelScope.launch {
      deviceEngine.analyzePickedApkUri(uri)
        .onSuccess { r -> _uiState.update { it.copy(apkAnalyzing = false, apkReport = r) } }
        .onFailure { e -> _uiState.update { it.copy(apkAnalyzing = false, apkError = e.localizedMessage) } }
    }
  }

  // --- Tool 8: Wi-Fi Analyzer ---
  fun scanWifiEnvironment() {
    val result = deviceEngine.scanWifiEnvironment()
    _uiState.update { it.copy(wifiResult = result) }
  }

  // --- Tool 9: Ping / Traceroute / Own-Device Connections ---
  fun setRouteTargetHost(host: String) {
    _uiState.update { it.copy(routeTargetHost = host, routeError = null) }
  }

  fun refreshOwnDeviceConnections() {
    val snap = deviceEngine.loadOwnDeviceConnectionsSnapshot()
    _uiState.update { current ->
      current.copy(
        routeResult =
          current.routeResult?.copy(
            activeInterfaceSummary = snap.activeInterfaceSummary,
            ownSockets = snap.ownSockets,
            ownSocketsNote = snap.ownSocketsNote,
          ) ?: snap
      )
    }
  }

  fun runPingAndTraceroute(includeTraceroute: Boolean) {
    val s = _uiState.value
    if (s.routeRunning) return
    _uiState.update { it.copy(routeRunning = true, routeError = null) }
    viewModelScope.launch {
      deviceEngine.runPingAndTraceroute(s.routeTargetHost, includeTraceroute)
        .onSuccess { r -> _uiState.update { it.copy(routeRunning = false, routeResult = r) } }
        .onFailure { e -> _uiState.update { it.copy(routeRunning = false, routeError = e.localizedMessage) } }
    }
  }

  // --- Tool 10: Rogue DHCP / ARP Check ---
  fun runRogueDhcpAndArpCheck() {
    if (_uiState.value.dhcpChecking) return
    _uiState.update { it.copy(dhcpChecking = true) }
    viewModelScope.launch {
      val report = deviceEngine.runRogueDhcpAndArpCheck()
      _uiState.update { it.copy(dhcpChecking = false, dhcpReport = report) }
    }
  }
}

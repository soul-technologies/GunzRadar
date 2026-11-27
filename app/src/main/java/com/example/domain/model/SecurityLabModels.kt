package com.example.domain.model

import androidx.annotation.StringRes

/**
 * Identifiers for the 10 defensive tools in GunzRadar Security Lab.
 */
enum class LabToolId {
  PORT_SCANNER,
  DEFAULT_CRED_CHECKER,
  TLS_CHECKER,
  HTTP_HEADERS,
  PASSIVE_RECON,
  CRYPTO_UTILS,
  APK_ANALYZER,
  WIFI_ANALYZER,
  PING_TRACE_CONNS,
  ROGUE_DHCP_ARP,
}

enum class PortScanRangeMode {
  TOP_100,
  TOP_1000,
  CUSTOM,
}

data class PossibleCveMatch(
  val cveId: String,
  val product: String,
  val affectedVersionNote: String,
  val severity: RiskLevel,
  val summary: String,
  val confidenceLabel: String = "Possible (verify version manually)",
)

data class PortFinding(
  val port: Int,
  val serviceName: String,
  val banner: String,
  val tlsDetected: Boolean,
  val httpServerHeader: String = "",
  val latencyMs: Long,
  val possibleCves: List<PossibleCveMatch> = emptyList(),
)

data class PortScanResult(
  val targetIp: String,
  val isLoopbackPractice: Boolean,
  val scannedPortsCount: Int,
  val durationMs: Long,
  val openPorts: List<PortFinding>,
  val warningNote: String? = null,
)

data class CredCheckAttempt(
  val vendorProfile: String,
  val username: String,
  val passwordMasked: String,
  val httpStatusCode: Int,
  val accepted: Boolean,
  val detail: String,
)

data class DefaultCredCheckResult(
  val targetUrl: String,
  val attemptsExecuted: Int,
  val maxAllowedPerDevice: Int = 3,
  val weakDefaultFound: Boolean,
  val authSupported: Boolean,
  val realm: String = "",
  val attempts: List<CredCheckAttempt>,
  val note: String = "",
)

data class TlsProtocolSupport(
  val protocolName: String,
  val supported: Boolean,
  val legacyWarning: Boolean,
)

data class TlsCertDetail(
  val subject: String,
  val issuer: String,
  val notBefore: String,
  val notAfter: String,
  val expiredOrNotYetValid: Boolean,
  val sans: List<String>,
  val sha256Fingerprint: String,
  val keyAlgorithm: String,
)

data class TlsAuditResult(
  val host: String,
  val port: Int,
  val reachable: Boolean,
  val negotiatedProtocol: String,
  val negotiatedCipher: String,
  val hostnameVerified: Boolean,
  val protocolMatrix: List<TlsProtocolSupport>,
  val certificates: List<TlsCertDetail>,
  val riskLevel: RiskLevel,
  val honestAndroid10Note: String,
  val errorNote: String? = null,
)

data class HttpHeaderFinding(
  val headerName: String,
  val present: Boolean,
  val value: String,
  val passed: Boolean,
  val weightPoints: Int,
  val adviceKey: String,
)

data class HttpHeadersAuditResult(
  val url: String,
  val statusCode: Int,
  val finalUrl: String,
  val score: Int,
  val riskLevel: RiskLevel,
  val findings: List<HttpHeaderFinding>,
  val serverBanner: String = "",
  val errorNote: String? = null,
)

data class DnsRecordEntry(
  val recordType: String,
  val name: String,
  val ttlSeconds: Int,
  val data: String,
)

data class PassiveReconResult(
  val domain: String,
  val rdapRegistrar: String,
  val rdapStatus: List<String>,
  val rdapEvents: List<String>,
  val rdapNameservers: List<String>,
  val dnsRecords: List<DnsRecordEntry>,
  val dnssecValidatedAd: Boolean,
  val spfRecord: String,
  val dmarcRecord: String,
  val crtShSubdomains: List<String>,
  val crtShTotalHits: Int,
  val errors: List<String> = emptyList(),
)

data class JwtDecodeResult(
  val validFormat: Boolean,
  val headerJson: String,
  val payloadJson: String,
  val algorithm: String,
  val algNoneFlagged: Boolean,
  val expiredFlagged: Boolean,
  val expirySummary: String,
  val issuer: String = "",
  val subject: String = "",
  val errorNote: String? = null,
)

data class PasswordStrengthResult(
  val length: Int,
  val entropyBits: Double,
  val labelKey: String,
  val riskLevel: RiskLevel,
)

data class ExportedComponentItem(
  val componentType: String,
  val className: String,
  val permissionRequired: String,
  val unprotectedExport: Boolean,
)

data class InstalledAppSummary(
  val packageName: String,
  val appName: String,
  val versionName: String,
  val sourceDir: String,
  val isSystemApp: Boolean,
)

data class DeepApkReport(
  val sourceLabel: String,
  val packageName: String,
  val appName: String,
  val versionName: String,
  val minSdk: Int,
  val targetSdk: Int,
  val debuggable: Boolean,
  val allowBackup: Boolean,
  val cleartextTraffic: Boolean,
  val sha256: String,
  val signerSubject: String,
  val signerSha256: List<String>,
  val permissions: List<PermissionRiskItem>,
  val riskyCombinations: List<String>,
  val exportedComponents: List<ExportedComponentItem>,
  val detectedTrackers: List<String>,
  val extractedUrls: List<String>,
  val riskLevel: RiskLevel,
  val dexScanNote: String = "",
)

data class LabWifiApItem(
  val ssid: String,
  val bssid: String,
  val frequencyMhz: Int,
  val channel: Int,
  val bandLabel: String,
  val rssiDbm: Int,
  val signalPercent: Int,
  val encryption: EncryptionType,
  val hasWps: Boolean,
  val capabilitiesRaw: String,
  val weakFlags: List<String>,
  val riskLevel: RiskLevel,
)

data class LabWifiScanResult(
  val wifiEnabled: Boolean,
  val scanRequestedAccepted: Boolean,
  val throttledByOs: Boolean,
  val remainingThrottleSec: Int,
  val accessPoints: List<LabWifiApItem>,
  val scannedAtMs: Long,
)

data class PingHostResult(
  val host: String,
  val resolvedIp: String,
  val packetsSent: Int,
  val packetsReceived: Int,
  val avgRttMs: Double?,
  val rawOutput: String,
  val reachable: Boolean,
)

data class TracerouteHop(
  val hopNumber: Int,
  val hopIp: String,
  val rttMs: String,
  val timedOut: Boolean,
)

data class OwnDeviceSocketEntry(
  val protocol: String,
  val localEndpoint: String,
  val remoteEndpoint: String,
  val stateLabel: String,
  val uid: Int,
  val appLabel: String,
)

data class NetRouteToolResult(
  val pingResult: PingHostResult? = null,
  val tracerouteHops: List<TracerouteHop> = emptyList(),
  val activeInterfaceSummary: String = "",
  val ownSockets: List<OwnDeviceSocketEntry> = emptyList(),
  val ownSocketsNote: String = "",
)

data class LabArpEntry(
  val ip: String,
  val mac: String,
  val iface: String,
)

data class RogueDhcpArpReport(
  val connectedToWifi: Boolean,
  val ssid: String,
  val localIp: String,
  val gatewayIp: String,
  val dhcpServerIp: String,
  val dnsServers: List<String>,
  val leaseDurationSec: Int,
  val gatewayMac: String,
  val arpEntries: List<LabArpEntry>,
  val duplicateMacWarnings: List<String>,
  val baselineWarnings: List<String>,
  val riskLevel: RiskLevel,
  val honestAndroid10Note: String,
)

sealed class LanTargetValidation {
  data class Allowed(val ip: String, val isLoopback: Boolean) : LanTargetValidation()
  data class Rejected(val reasonCode: LanRejectionReason) : LanTargetValidation()
}

enum class LanRejectionReason {
  EMPTY_OR_INVALID,
  NOT_CONNECTED_TO_WIFI,
  OUTSIDE_RFC1918,
  OUTSIDE_ACTIVE_SUBNET,
}

data class LocalPracticeServerState(
  val running: Boolean = false,
  val port: Int = 0,
  val baseUrl: String = "",
)

data class LabExerciseDefinition(
  val orderIndex: Int,
  val id: String,
  @StringRes val titleRes: Int,
  @StringRes val goalRes: Int,
  @StringRes val lessonRes: Int,
  @StringRes val stepsRes: Int,
  val targetTool: LabToolId?,
  val prefillTarget: String,
  val requiresPracticeServer: Boolean,
  @StringRes val quizQuestionRes: Int,
  val quizOptionResIds: List<Int>,
  val correctOptionIndex: Int,
  @StringRes val quizExplanationRes: Int,
  val xpReward: Int,
  val badgeCode: String,
)

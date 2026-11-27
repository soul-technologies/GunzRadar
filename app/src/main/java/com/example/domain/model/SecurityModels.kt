package com.example.domain.model

import kotlinx.serialization.Serializable

/**
 * Risk severity shared across defensive analyzers.
 */
enum class RiskLevel {
  LOW,
  MEDIUM,
  HIGH,
}

/**
 * Tracker/blocklist domain categories for daily counter & DNS blocker telemetry.
 */
enum class TrackerCategory {
  ADS,
  ANALYTICS,
  SOCIAL,
  PHISHING_MALWARE,
  TELEMETRY,
  OTHER,
}

/**
 * Saved PDF audit report entry in the local Reports Archive.
 */
@Serializable
data class PdfReportEntry(
  val id: String,
  val fileName: String,
  val networkName: String,
  val safetyScore: Int,
  val createdAtMs: Long,
  val fileSizeBytes: Long,
  val summaryLine: String,
)

/**
 * Aggregated VPN DNS blocker telemetry persisted per day and per app.
 */
@Serializable
data class AppTrafficStat(
  val packageName: String,
  val appName: String,
  val totalQueries: Long = 0L,
  val blockedQueries: Long = 0L,
  val lastDomain: String = "",
  val lastSeenMs: Long = 0L,
)

@Serializable
data class DnsLogEntry(
  val id: String,
  val domain: String,
  val packageName: String,
  val appName: String,
  val blocked: Boolean,
  val category: TrackerCategory,
  val timestampMs: Long,
)

@Serializable
data class VpnTrafficSnapshot(
  val vpnActive: Boolean = false,
  val dayKey: String = "",
  val blockedTodayTotal: Long = 0L,
  val queriesTodayTotal: Long = 0L,
  val blockedByCategory: Map<String, Long> = emptyMap(),
  val appStats: List<AppTrafficStat> = emptyList(),
  val recentLogs: List<DnsLogEntry> = emptyList(),
)

/**
 * Auto-updating phishing/malware + custom blocklist status.
 */
data class BlocklistStatus(
  val builtInCount: Int,
  val downloadedFeedCount: Int,
  val customBlockedCount: Int,
  val customAllowedCount: Int,
  val lastUpdatedMs: Long,
  val usingOfflineFallback: Boolean,
  val lastUpdateStatus: String,
)

/**
 * Link checker result including blocklist match, heuristics, redirect chain, and optional Safe Browsing.
 */
data class RedirectHop(
  val url: String,
  val statusCode: Int,
)

data class LinkCheckResult(
  val inputUrl: String,
  val normalizedUrl: String,
  val finalUrl: String,
  val riskLevel: RiskLevel,
  val matchedBlocklist: Boolean,
  val blocklistCategory: TrackerCategory?,
  val heuristicFindings: List<String>,
  val redirectChain: List<RedirectHop>,
  val safeBrowsingChecked: Boolean,
  val safeBrowsingThreats: List<String>,
  val errorNote: String? = null,
)

/**
 * Accessibility services audit entry.
 */
data class AccessibilityAuditItem(
  val serviceId: String,
  val packageName: String,
  val label: String,
  val canRetrieveWindowContent: Boolean,
  val canPerformGestures: Boolean,
  val canFilterKeyEvents: Boolean,
  val isSystemApp: Boolean,
  val riskLevel: RiskLevel,
  val reasonSummary: String,
)

/**
 * Requested permission with risk level for APK pre-install & Privacy audits.
 */
data class PermissionRiskItem(
  val permission: String,
  val shortName: String,
  val riskLevel: RiskLevel,
  val granted: Boolean,
  val explanationKey: String,
)

/**
 * Pre-install APK inspection report.
 */
data class ApkAnalysisResult(
  val fileName: String,
  val fileSizeBytes: Long,
  val apkSha256: String,
  val packageName: String,
  val versionName: String,
  val versionCode: Long,
  val minSdk: Int,
  val targetSdk: Int,
  val signerSha256List: List<String>,
  val signerSubject: String,
  val permissions: List<PermissionRiskItem>,
  val highRiskCount: Int,
  val mediumRiskCount: Int,
)

/**
 * File hash + optional VirusTotal v3 lookup result.
 */
data class VirusTotalReport(
  val foundInDatabase: Boolean,
  val malicious: Int = 0,
  val suspicious: Int = 0,
  val harmless: Int = 0,
  val undetected: Int = 0,
  val meaningfulName: String = "",
  val typeDescription: String = "",
  val errorMessage: String? = null,
)

data class FileHashInspectionResult(
  val fileName: String,
  val fileSizeBytes: Long,
  val mimeType: String,
  val sha256: String,
  val vtReport: VirusTotalReport? = null,
)

/**
 * USB attachment defensive warning log entry.
 */
@Serializable
data class UsbAlertEvent(
  val id: String,
  val summary: String,
  val modeFlags: String,
  val timestampMs: Long,
)

/**
 * Router Guard ARP / Gateway / DNS consistency report.
 */
@Serializable
data class RouterBaseline(
  val ssid: String,
  val gatewayIp: String,
  val gatewayMac: String,
  val dnsServers: List<String>,
  val savedAtMs: Long,
)

data class RouterGuardReport(
  val connectedToWifi: Boolean,
  val ssid: String,
  val gatewayIp: String,
  val gatewayMac: String,
  val dnsServers: List<String>,
  val arpEntriesCount: Int,
  val duplicateMacDetected: Boolean,
  val duplicateMacDetail: String,
  val dnsHijackSuspected: Boolean,
  val dnsHijackDetail: String,
  val baselineExists: Boolean,
  val changedFromBaseline: Boolean,
  val changeWarnings: List<String>,
  val riskLevel: RiskLevel,
)

/**
 * Cell tower indicative monitoring snapshot.
 */
@Serializable
data class CellTowerSnapshot(
  val id: String,
  val radioType: String,
  val mcc: String,
  val mnc: String,
  val lacOrTac: String,
  val cellId: String,
  val dbm: Int,
  val timestampMs: Long,
  val suspiciousChange: Boolean = false,
  val warningDetail: String = "",
)

/**
 * HTTPS certificate / MITM & user-CA checker.
 */
data class HostCertCheck(
  val host: String,
  val reachable: Boolean,
  val tlsProtocol: String,
  val issuerName: String,
  val spkiSha256: String,
  val expectedOrgMatched: Boolean,
  val validNow: Boolean,
  val note: String,
)

data class CertMitmReport(
  val userInstalledCas: List<String>,
  val hostChecks: List<HostCertCheck>,
  val mitmWarning: Boolean,
  val checkedAtMs: Long = System.currentTimeMillis(),
)

/**
 * MAC randomization inspection result for the current Wi-Fi network.
 */
data class MacRandomizationStatus(
  val connectedToWifi: Boolean,
  val ssid: String,
  val observedMac: String,
  val state: MacPrivacyState,
)

enum class MacPrivacyState {
  RANDOMIZED_ACTIVE,
  OS_PROTECTED_MASKED,
  HARDWARE_MAC_EXPOSED,
  NOT_CONNECTED,
}

/**
 * Per-app sensitive permissions audit entry (Camera, Mic, Location, Contacts).
 */
data class AppPrivacyAuditItem(
  val packageName: String,
  val appName: String,
  val isSystemApp: Boolean,
  val hasCamera: Boolean,
  val cameraGranted: Boolean,
  val hasMic: Boolean,
  val micGranted: Boolean,
  val hasLocation: Boolean,
  val locationGranted: Boolean,
  val hasContacts: Boolean,
  val contactsGranted: Boolean,
  val riskLevel: RiskLevel,
)

/**
 * Anti-theft siren state shared between TheftSirenService and UI.
 */
enum class TheftSirenStatus {
  DISARMED,
  ARMING_GRACE,
  ARMED,
  ALARMING,
}

package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Encryption classification for nearby and connected Wi-Fi access points.
 */
enum class EncryptionType(val label: String) {
  WPA3("WPA3"),
  WPA2("WPA2"),
  WPA("WPA"),
  WEP("WEP"),
  OPEN("Open"),
  UNKNOWN("Unknown"),
}

/**
 * Signal quality classification derived from RSSI dBm measurements.
 */
enum class SignalTier {
  EXCELLENT,
  GOOD,
  FAIR,
  WEAK,
}

/**
 * BLE proximity classification derived from estimated distance in meters.
 */
enum class ProximityTier {
  IMMEDIATE,
  NEAR,
  FAR,
}

/**
 * Status of an individual Public Wi-Fi Shield check.
 */
enum class ShieldCheckStatus {
  PASS,
  WARN,
  RISK,
}

/**
 * DNS server classification for Public Wi-Fi Shield inspection.
 */
enum class DnsClassification {
  PRIVATE_ENCRYPTED,
  KNOWN_PUBLIC_TRUSTED,
  LOCAL_ROUTER_OR_ISP,
  MISSING,
}

/**
 * Supported UI language options (system default, English LTR, Arabic RTL).
 */
enum class AppLanguage(val code: String) {
  SYSTEM("system"),
  ENGLISH("en"),
  ARABIC("ar");

  companion object {
    fun fromCode(code: String?): AppLanguage =
      entries.firstOrNull { it.code == code } ?: SYSTEM
  }
}

/**
 * Supported theme preferences.
 */
enum class AppThemeMode(val code: String) {
  DARK("dark"),
  LIGHT("light"),
  SYSTEM("system");

  companion object {
    fun fromCode(code: String?): AppThemeMode =
      entries.firstOrNull { it.code == code } ?: DARK
  }
}

/**
 * Live Wi-Fi access point reading produced by [com.example.data.scanner.WifiRadarScanner].
 */
data class WifiNetworkItem(
  val ssid: String,
  val bssid: String,
  val signalDbm: Int,
  val channel: Int,
  val frequencyMhz: Int,
  val encryption: EncryptionType,
  val signalTier: SignalTier,
  val signalPercent: Int,
  val hiddenSsid: Boolean = false,
  val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Live BLE peripheral reading produced by [com.example.data.scanner.BleRadarScanner].
 */
data class BleDeviceItem(
  val name: String,
  val address: String,
  val rssiDbm: Int,
  val txPowerDbm: Int,
  val estimatedDistanceMeters: Double,
  val proximityTier: ProximityTier,
  val signalPercent: Int,
  val unknownName: Boolean = false,
  val lastSeenMs: Long = System.currentTimeMillis(),
)

/**
 * One diagnostic check row inside a [ShieldAuditResult].
 */
data class ShieldCheckItem(
  val id: String,
  val titleKey: ShieldCheckKind,
  val status: ShieldCheckStatus,
  val valueBadge: String,
  val detailText: String,
)

enum class ShieldCheckKind {
  ENCRYPTION,
  CAPTIVE_PORTAL,
  DNS,
  HTTPS_CERT,
}

/**
 * Complete result of a Public Wi-Fi Shield defensive inspection.
 */
data class ShieldAuditResult(
  val connectedToWifi: Boolean,
  val networkName: String,
  val safetyScore: Int,
  val encryptionType: EncryptionType,
  val captivePortalDetected: Boolean,
  val dnsSummary: String,
  val privateDnsActive: Boolean,
  val httpsHealthy: Boolean,
  val tlsProtocol: String,
  val certificateIssuer: String,
  val checks: List<ShieldCheckItem>,
  val summaryText: String,
  val auditedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Device discovered on the user's own local Wi-Fi subnet.
 */
data class LanDeviceItem(
  val ipAddress: String,
  val deviceName: String,
  val customLabel: String = "",
  val gateway: Boolean = false,
  val currentDevice: Boolean = false,
  val trusted: Boolean = false,
  val reachabilityMs: Long? = null,
)

/**
 * Generic sealed UI state for asynchronous Firestore and scanner streams.
 */
sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

// ---------------------------------------------------------------------------
// Firestore Persistent Models (matched 1:1 with firestore.rules)
// ---------------------------------------------------------------------------

@Keep
@IgnoreExtraProperties
data class UserProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val displayName: String? = null,
  val preferredLanguage: String = "system",
  val dailyRemindersEnabled: Boolean = true,
  val reminderHour: Long = 20L,
  val lastShieldScore: Long? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WifiSnapshotRecord(
  @DocumentId val id: String = "",
  val userId: String = "",
  val ssid: String = "",
  val bssid: String = "",
  val signalDbm: Long = -70L,
  val channel: Long = 1L,
  val frequencyMhz: Long = 2412L,
  val encryption: String = "Unknown",
  val note: String? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ShieldReportRecord(
  @DocumentId val id: String = "",
  val userId: String = "",
  val networkName: String = "",
  val safetyScore: Long = 0L,
  val encryptionType: String = "Unknown",
  val captivePortalDetected: Boolean = false,
  val dnsSummary: String = "",
  val httpsHealthy: Boolean = false,
  val summaryText: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class KnownDeviceRecord(
  @DocumentId val id: String = "",
  val userId: String = "",
  val ipAddress: String = "",
  val deviceName: String = "",
  val customLabel: String = "",
  val trusted: Boolean = true,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

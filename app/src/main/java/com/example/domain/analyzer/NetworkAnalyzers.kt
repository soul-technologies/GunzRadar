package com.example.domain.analyzer

import com.example.domain.model.DnsClassification
import com.example.domain.model.EncryptionType
import com.example.domain.model.ProximityTier
import com.example.domain.model.SignalTier
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure, deterministic signal and channel analysis utilities for Wi-Fi telemetry.
 */
object WifiSignalAnalyzer {

  /**
   * Converts a Wi-Fi center frequency in MHz (2.4 GHz, 5 GHz, or 6 GHz bands)
   * into the standard IEEE 802.11 channel number.
   */
  fun frequencyToChannel(frequencyMhz: Int): Int {
    return when {
      frequencyMhz == 2484 -> 14
      frequencyMhz in 2412..2472 -> (frequencyMhz - 2412) / 5 + 1
      frequencyMhz in 5170..5885 -> (frequencyMhz - 5000) / 5
      frequencyMhz in 5955..7115 -> (frequencyMhz - 5950) / 5
      else -> 1
    }
  }

  /**
   * Parses Android [android.net.wifi.ScanResult.capabilities] and optional API 33+
   * security type integers into a normalized [EncryptionType].
   */
  fun parseEncryption(
    capabilities: String,
    securityTypes: List<Int> = emptyList(),
  ): EncryptionType {
    val upper = capabilities.uppercase()
    // Android WifiInfo.SECURITY_TYPE_SAE = 4, EAP_WPA3_ENTERPRISE_192_BIT = 5, OWE = 6,
    // SECURITY_TYPE_PSK = 2, EAP = 3, WEP = 1, OPEN = 0
    if (securityTypes.contains(4) || securityTypes.contains(5) || upper.contains("SAE")) {
      return EncryptionType.WPA3
    }
    if (upper.contains("WPA3")) return EncryptionType.WPA3
    if (upper.contains("WPA2") || upper.contains("RSN") || securityTypes.contains(2)) {
      return EncryptionType.WPA2
    }
    if (upper.contains("WPA") || securityTypes.contains(3)) {
      return EncryptionType.WPA
    }
    if (upper.contains("WEP") || securityTypes.contains(1)) {
      return EncryptionType.WEP
    }
    if (securityTypes.contains(6)) {
      // OWE (Enhanced Open) is still unauthenticated open access for users
      return EncryptionType.OPEN
    }
    return if (upper.contains("ESS") || upper.isBlank() || securityTypes.contains(0)) {
      EncryptionType.OPEN
    } else {
      EncryptionType.UNKNOWN
    }
  }

  /**
   * Maps RSSI dBm (-100 dBm worst to -35 dBm best) to a 0..100 percentage for live meters.
   */
  fun signalQualityPercent(rssiDbm: Int): Int {
    val clamped = rssiDbm.coerceIn(-100, -35)
    return (((clamped + 100).toFloat() / 65f) * 100f).roundToInt().coerceIn(0, 100)
  }

  /**
   * Classifies RSSI dBm into [SignalTier].
   */
  fun classifySignal(rssiDbm: Int): SignalTier {
    return when {
      rssiDbm >= -55 -> SignalTier.EXCELLENT
      rssiDbm >= -67 -> SignalTier.GOOD
      rssiDbm >= -80 -> SignalTier.FAIR
      else -> SignalTier.WEAK
    }
  }
}

/**
 * Estimates approximate BLE distance in meters from RSSI and TX power
 * using the standard log-distance path-loss model.
 */
object BleDistanceEstimator {

  private const val DEFAULT_TX_POWER_DBM = -59
  private const val DEFAULT_PATH_LOSS_EXPONENT = 2.2

  /**
   * Calculates approximate distance in meters.
   *
   * Formula: `d = 10 ^ ((txPower - rssi) / (10 * n))`
   */
  fun estimateDistanceMeters(
    rssiDbm: Int,
    txPowerDbm: Int = DEFAULT_TX_POWER_DBM,
    pathLossExponent: Double = DEFAULT_PATH_LOSS_EXPONENT,
  ): Double {
    val effectiveTx = if (txPowerDbm in -100..20) txPowerDbm else DEFAULT_TX_POWER_DBM
    val clampedRssi = rssiDbm.coerceIn(-110, 0)
    val exponent = (effectiveTx - clampedRssi).toDouble() / (10.0 * pathLossExponent)
    val raw = 10.0.pow(exponent)
    return (raw * 10.0).roundToInt() / 10.0
  }

  /**
   * Classifies estimated distance into human-readable proximity buckets.
   */
  fun classifyProximity(distanceMeters: Double): ProximityTier {
    return when {
      distanceMeters < 1.5 -> ProximityTier.IMMEDIATE
      distanceMeters < 5.0 -> ProximityTier.NEAR
      else -> ProximityTier.FAR
    }
  }
}

/**
 * Deterministic scoring engine for the Public Wi-Fi Shield (0–100).
 *
 * Weights:
 * - Wireless encryption: up to 40 pts
 * - Captive portal / full validation: up to 20 pts
 * - DNS & Private DNS (DoT): up to 20 pts
 * - HTTPS TLS certificate sanity: up to 20 pts
 */
object PublicWifiShieldScorer {

  fun computeScore(
    encryption: EncryptionType,
    captivePortalDetected: Boolean,
    networkValidated: Boolean,
    dnsClassification: DnsClassification,
    httpsHealthy: Boolean,
  ): Int {
    val encryptionPts =
      when (encryption) {
        EncryptionType.WPA3 -> 40
        EncryptionType.WPA2 -> 35
        EncryptionType.WPA -> 18
        EncryptionType.WEP -> 8
        EncryptionType.OPEN -> 0
        EncryptionType.UNKNOWN -> 20
      }

    val captivePts =
      when {
        captivePortalDetected -> 0
        networkValidated -> 20
        else -> 10
      }

    val dnsPts =
      when (dnsClassification) {
        DnsClassification.PRIVATE_ENCRYPTED -> 20
        DnsClassification.KNOWN_PUBLIC_TRUSTED -> 16
        DnsClassification.LOCAL_ROUTER_OR_ISP -> 12
        DnsClassification.MISSING -> 0
      }

    val httpsPts = if (httpsHealthy) 20 else 0

    return (encryptionPts + captivePts + dnsPts + httpsPts).coerceIn(0, 100)
  }

  /**
   * Classifies a list of active DNS IP strings and Android's Private DNS status.
   */
  fun classifyDns(
    dnsServers: List<String>,
    privateDnsActive: Boolean,
  ): DnsClassification {
    if (privateDnsActive) return DnsClassification.PRIVATE_ENCRYPTED
    if (dnsServers.isEmpty()) return DnsClassification.MISSING
    val knownTrusted =
      setOf(
        "1.1.1.1",
        "1.0.0.1",
        "8.8.8.8",
        "8.8.4.4",
        "9.9.9.9",
        "149.112.112.112",
        "2606:4700:4700::1111",
        "2001:4860:4860::8888",
      )
    return if (dnsServers.any { it in knownTrusted }) {
      DnsClassification.KNOWN_PUBLIC_TRUSTED
    } else {
      DnsClassification.LOCAL_ROUTER_OR_ISP
    }
  }
}

/**
 * Pure IPv4 subnet and Firestore document ID helpers for LAN device discovery.
 */
object SubnetHelper {

  /**
   * Converts a little-endian Android DhcpInfo integer IPv4 address into dotted-quad notation.
   */
  fun intIpToString(ip: Int): String {
    if (ip == 0) return ""
    return "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"
  }

  /**
   * Extracts the `/24` prefix (e.g., `"192.168.1"`) from a valid IPv4 address.
   */
  fun subnetPrefixFromIp(ip: String): String? {
    val parts = ip.trim().split('.')
    if (parts.size != 4) return null
    val valid = parts.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
    if (!valid) return null
    return "${parts[0]}.${parts[1]}.${parts[2]}"
  }

  /**
   * Converts an IP address into a safe Firestore document ID matching `^[a-zA-Z0-9_\\-]+$`.
   */
  fun sanitizeDeviceId(ipAddress: String): String {
    val sanitized = ipAddress.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
    return "dev_${sanitized.take(100)}"
  }
}

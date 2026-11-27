package com.example.data.scanner

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.R
import com.example.domain.analyzer.PublicWifiShieldScorer
import com.example.domain.analyzer.WifiSignalAnalyzer
import com.example.domain.model.DnsClassification
import com.example.domain.model.EncryptionType
import com.example.domain.model.ShieldAuditResult
import com.example.domain.model.ShieldCheckItem
import com.example.domain.model.ShieldCheckKind
import com.example.domain.model.ShieldCheckStatus
import com.example.util.BidiUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URL
import java.security.cert.X509Certificate
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Inspects the device's active Wi-Fi connection for wireless encryption, captive portal
 * interception, DNS & Private DNS status, and live HTTPS TLS certificate sanity.
 */
@Singleton
class PublicWifiShieldScanner
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val connectivityManager: ConnectivityManager,
  private val wifiManager: WifiManager,
) {

  /**
   * Performs a defensive safety audit of the current Wi-Fi network on [Dispatchers.IO].
   */
  @SuppressLint("MissingPermission")
  suspend fun runAudit(localizedContext: Context = context): ShieldAuditResult =
    withContext(Dispatchers.IO) {
      val activeNetwork = connectivityManager.activeNetwork
      val capabilities = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
      val linkProperties = activeNetwork?.let { connectivityManager.getLinkProperties(it) }
      val onWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

      if (!onWifi) {
        return@withContext ShieldAuditResult(
          connectedToWifi = false,
          networkName = localizedContext.getString(R.string.shield_not_on_wifi),
          safetyScore = 0,
          encryptionType = EncryptionType.UNKNOWN,
          captivePortalDetected = false,
          dnsSummary = "-",
          privateDnsActive = false,
          httpsHealthy = false,
          tlsProtocol = "-",
          certificateIssuer = "-",
          checks = emptyList(),
          summaryText = localizedContext.getString(R.string.shield_not_on_wifi),
        )
      }

      val wifiInfo: WifiInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          (capabilities.transportInfo as? WifiInfo) ?: runCatching {
            @Suppress("DEPRECATION")
            wifiManager.connectionInfo
          }.getOrNull()
        } else {
          @Suppress("DEPRECATION")
          runCatching { wifiManager.connectionInfo }.getOrNull()
        }

      val rawSsid = wifiInfo?.ssid?.removeSurrounding("\"")?.takeUnless {
        it.isBlank() || it == "<unknown ssid>"
      } ?: localizedContext.getString(R.string.wifi_hidden_ssid)

      val encryption = detectCurrentEncryption(wifiInfo)
      val captivePortal =
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
      val validated =
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

      val dnsServers =
        linkProperties?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
      val privateDnsActive = linkProperties?.isPrivateDnsActive == true
      val privateDnsHost = linkProperties?.privateDnsServerName
      val dnsClassification =
        PublicWifiShieldScorer.classifyDns(dnsServers, privateDnsActive)

      val tlsCheck = verifyHttpsCertificate()

      val score =
        PublicWifiShieldScorer.computeScore(
          encryption = encryption,
          captivePortalDetected = captivePortal,
          networkValidated = validated,
          dnsClassification = dnsClassification,
          httpsHealthy = tlsCheck.healthy,
        )

      val encStatus =
        when (encryption) {
          EncryptionType.WPA3, EncryptionType.WPA2 -> ShieldCheckStatus.PASS
          EncryptionType.WPA, EncryptionType.UNKNOWN -> ShieldCheckStatus.WARN
          EncryptionType.WEP, EncryptionType.OPEN -> ShieldCheckStatus.RISK
        }
      val encDesc =
        when (encryption) {
          EncryptionType.WPA3 -> localizedContext.getString(R.string.shield_enc_wpa3_desc)
          EncryptionType.WPA2 -> localizedContext.getString(R.string.shield_enc_wpa2_desc)
          EncryptionType.WPA, EncryptionType.WEP ->
            localizedContext.getString(R.string.shield_enc_legacy_desc)
          EncryptionType.OPEN -> localizedContext.getString(R.string.shield_enc_open_desc)
          EncryptionType.UNKNOWN -> localizedContext.getString(R.string.shield_enc_unknown_desc)
        }

      val captiveStatus =
        when {
          captivePortal -> ShieldCheckStatus.RISK
          validated -> ShieldCheckStatus.PASS
          else -> ShieldCheckStatus.WARN
        }
      val captiveDesc =
        when {
          captivePortal -> localizedContext.getString(R.string.shield_captive_detected_desc)
          validated -> localizedContext.getString(R.string.shield_captive_clean_desc)
          else -> localizedContext.getString(R.string.shield_captive_unvalidated_desc)
        }

      val dnsSummaryText =
        when {
          privateDnsActive -> privateDnsHost ?: "Private DNS (DoT)"
          dnsServers.isNotEmpty() -> dnsServers.take(2).joinToString(", ")
          else -> localizedContext.getString(R.string.shield_badge_none)
        }
      val isolatedDns = BidiUtils.ltrIsolate(dnsSummaryText)
      val dnsStatus =
        when (dnsClassification) {
          DnsClassification.PRIVATE_ENCRYPTED,
          DnsClassification.KNOWN_PUBLIC_TRUSTED -> ShieldCheckStatus.PASS
          DnsClassification.LOCAL_ROUTER_OR_ISP -> ShieldCheckStatus.WARN
          DnsClassification.MISSING -> ShieldCheckStatus.RISK
        }
      val dnsDesc =
        when (dnsClassification) {
          DnsClassification.PRIVATE_ENCRYPTED ->
            localizedContext.getString(R.string.shield_dns_private_desc, isolatedDns)
          DnsClassification.KNOWN_PUBLIC_TRUSTED ->
            localizedContext.getString(R.string.shield_dns_trusted_desc, isolatedDns)
          DnsClassification.LOCAL_ROUTER_OR_ISP ->
            localizedContext.getString(R.string.shield_dns_router_desc, isolatedDns)
          DnsClassification.MISSING -> localizedContext.getString(R.string.shield_dns_none_desc)
        }

      val httpsStatus = if (tlsCheck.healthy) ShieldCheckStatus.PASS else ShieldCheckStatus.RISK
      val httpsDesc =
        if (tlsCheck.healthy) {
          localizedContext.getString(
            R.string.shield_https_ok_desc,
            BidiUtils.ltrIsolate(tlsCheck.protocol),
            BidiUtils.ltrIsolate(tlsCheck.issuer),
          )
        } else {
          localizedContext.getString(
            R.string.shield_https_fail_desc,
            BidiUtils.ltrIsolate(tlsCheck.errorDetail),
          )
        }

      val verdictText =
        when {
          score >= 80 -> localizedContext.getString(R.string.shield_verdict_strong)
          score >= 50 -> localizedContext.getString(R.string.shield_verdict_caution)
          else -> localizedContext.getString(R.string.shield_verdict_risk)
        }

      val checks =
        listOf(
          ShieldCheckItem(
            id = "encryption",
            titleKey = ShieldCheckKind.ENCRYPTION,
            status = encStatus,
            valueBadge = encryption.label,
            detailText = encDesc,
          ),
          ShieldCheckItem(
            id = "captive",
            titleKey = ShieldCheckKind.CAPTIVE_PORTAL,
            status = captiveStatus,
            valueBadge =
              when {
                captivePortal -> localizedContext.getString(R.string.shield_badge_portal)
                validated -> localizedContext.getString(R.string.shield_badge_clean)
                else -> localizedContext.getString(R.string.shield_badge_pending)
              },
            detailText = captiveDesc,
          ),
          ShieldCheckItem(
            id = "dns",
            titleKey = ShieldCheckKind.DNS,
            status = dnsStatus,
            valueBadge =
              if (privateDnsActive) localizedContext.getString(R.string.shield_badge_dot)
              else dnsSummaryText.take(18),
            detailText = dnsDesc,
          ),
          ShieldCheckItem(
            id = "https",
            titleKey = ShieldCheckKind.HTTPS_CERT,
            status = httpsStatus,
            valueBadge =
              if (tlsCheck.healthy) tlsCheck.protocol
              else localizedContext.getString(R.string.shield_badge_alert),
            detailText = httpsDesc,
          ),
        )

      ShieldAuditResult(
        connectedToWifi = true,
        networkName = rawSsid,
        safetyScore = score,
        encryptionType = encryption,
        captivePortalDetected = captivePortal,
        dnsSummary = dnsSummaryText,
        privateDnsActive = privateDnsActive,
        httpsHealthy = tlsCheck.healthy,
        tlsProtocol = tlsCheck.protocol,
        certificateIssuer = tlsCheck.issuer,
        checks = checks,
        summaryText =
          "$verdictText ${BidiUtils.formatScoreRatio(score, 100)} — ${BidiUtils.ltrIsolate(encryption.label)} • ${BidiUtils.ltrIsolate("DNS: $dnsSummaryText")}",
      )
    }

  @SuppressLint("MissingPermission")
  private fun detectCurrentEncryption(wifiInfo: WifiInfo?): EncryptionType {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wifiInfo != null) {
      val secType = wifiInfo.currentSecurityType
      val mapped = WifiSignalAnalyzer.parseEncryption("", listOf(secType))
      if (mapped != EncryptionType.UNKNOWN) return mapped
    }
    val currentBssid = wifiInfo?.bssid
    val scanResults = runCatching { wifiManager.scanResults }.getOrNull().orEmpty()
    val match =
      if (!currentBssid.isNullOrBlank()) {
        scanResults.firstOrNull { it.BSSID.equals(currentBssid, ignoreCase = true) }
      } else {
        null
      }
    return if (match != null) {
      val securityTypes =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) match.securityTypes.toList()
        else emptyList()
      WifiSignalAnalyzer.parseEncryption(match.capabilities ?: "", securityTypes)
    } else {
      EncryptionType.UNKNOWN
    }
  }

  private data class TlsProbeResult(
    val healthy: Boolean,
    val protocol: String,
    val issuer: String,
    val errorDetail: String,
  )

  private fun verifyHttpsCertificate(): TlsProbeResult {
    return try {
      val url = URL("https://www.google.com/generate_204")
      val connection =
        (url.openConnection() as HttpsURLConnection).apply {
          connectTimeout = 4500
          readTimeout = 4500
          instanceFollowRedirects = false
          requestMethod = "HEAD"
        }
      try {
        connection.connect()
        val certs = connection.serverCertificates
        val leaf = certs.firstOrNull() as? X509Certificate
        leaf?.checkValidity()
        val issuerCn =
          leaf?.issuerX500Principal?.name
            ?.split(",")
            ?.firstOrNull { it.trim().startsWith("O=") || it.trim().startsWith("CN=") }
            ?.substringAfter("=")
            ?.trim()
            ?: "Trusted CA"
        val cipher = connection.cipherSuite.orEmpty()
        val protocol =
          when {
            cipher.startsWith("TLS_AES_") || cipher.startsWith("TLS_CHACHA20_") -> "TLS 1.3"
            cipher.isNotBlank() -> "TLS 1.2+"
            else -> "TLS"
          }
        TlsProbeResult(
          healthy = leaf != null && connection.responseCode in 200..399,
          protocol = protocol,
          issuer = issuerCn.take(40),
          errorDetail = "",
        )
      } finally {
        connection.disconnect()
      }
    } catch (e: Exception) {
      TlsProbeResult(
        healthy = false,
        protocol = "TLS Error",
        issuer = "Unverified",
        errorDetail = e.localizedMessage?.take(80) ?: "Handshake failed",
      )
    }
  }
}

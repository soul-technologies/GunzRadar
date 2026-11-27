package com.example.domain.analyzer

import android.Manifest
import com.example.domain.model.CellTowerSnapshot
import com.example.domain.model.PermissionRiskItem
import com.example.domain.model.RiskLevel
import com.example.domain.model.RouterBaseline
import com.example.domain.model.TrackerCategory
import java.net.InetAddress
import java.net.URI
import java.nio.ByteBuffer
import java.util.Locale

/**
 * Curated offline fallback blocklist and category matcher for DNS blocking and link checks.
 */
object DomainBlocklistMatcher {

  val builtInCategorizedDomains: Map<String, TrackerCategory> =
    mapOf(
      // Ads & Ad Networks
      "doubleclick.net" to TrackerCategory.ADS,
      "googlesyndication.com" to TrackerCategory.ADS,
      "googleadservices.com" to TrackerCategory.ADS,
      "adservice.google.com" to TrackerCategory.ADS,
      "ads.facebook.com" to TrackerCategory.ADS,
      "ads.tiktok.com" to TrackerCategory.ADS,
      "adnxs.com" to TrackerCategory.ADS,
      "applovin.com" to TrackerCategory.ADS,
      "unityads.unity3d.com" to TrackerCategory.ADS,
      "vungle.com" to TrackerCategory.ADS,
      "ironsrc.com" to TrackerCategory.ADS,
      "mopub.com" to TrackerCategory.ADS,
      "taboola.com" to TrackerCategory.ADS,
      "outbrain.com" to TrackerCategory.ADS,
      "criteo.com" to TrackerCategory.ADS,
      "pubmatic.com" to TrackerCategory.ADS,
      // Analytics & Trackers
      "google-analytics.com" to TrackerCategory.ANALYTICS,
      "app-measurement.com" to TrackerCategory.ANALYTICS,
      "analytics.twitter.com" to TrackerCategory.ANALYTICS,
      "scorecardresearch.com" to TrackerCategory.ANALYTICS,
      "mixpanel.com" to TrackerCategory.ANALYTICS,
      "amplitude.com" to TrackerCategory.ANALYTICS,
      "segment.io" to TrackerCategory.ANALYTICS,
      "adjust.com" to TrackerCategory.ANALYTICS,
      "appsflyer.com" to TrackerCategory.ANALYTICS,
      "branch.io" to TrackerCategory.ANALYTICS,
      "hotjar.com" to TrackerCategory.ANALYTICS,
      "flurry.com" to TrackerCategory.ANALYTICS,
      "bugsnag.com" to TrackerCategory.ANALYTICS,
      // Social Tracking Pixels
      "pixel.facebook.com" to TrackerCategory.SOCIAL,
      "graph.instagram.com" to TrackerCategory.SOCIAL,
      "analytics.tiktok.com" to TrackerCategory.SOCIAL,
      "tr.snapchat.com" to TrackerCategory.SOCIAL,
      "ads-api.twitter.com" to TrackerCategory.SOCIAL,
      // Device / OEM Telemetry
      "tracking.miui.com" to TrackerCategory.TELEMETRY,
      "data.mistat.xiaomi.com" to TrackerCategory.TELEMETRY,
      "sdkconfig.ad.xiaomi.com" to TrackerCategory.TELEMETRY,
      "logx.optimizely.com" to TrackerCategory.TELEMETRY,
      "metrics.icloud.com" to TrackerCategory.TELEMETRY,
      "vortex.data.microsoft.com" to TrackerCategory.TELEMETRY,
      // Known Phishing / Malware Example Indicators
      "testsafebrowsing.appspot.com" to TrackerCategory.PHISHING_MALWARE,
      "malware.testing.google.test" to TrackerCategory.PHISHING_MALWARE,
      "phishing.testing.google.test" to TrackerCategory.PHISHING_MALWARE,
    )

  /**
   * Matches [domain] or any parent suffix against allowlist, custom blocklist,
   * downloaded phishing feed, and built-in fallback list.
   */
  fun matchDomain(
    domain: String,
    downloadedPhishDomains: Set<String>,
    customBlockedDomains: Set<String>,
    customAllowedDomains: Set<String>,
  ): TrackerCategory? {
    val clean = normalizeDomain(domain) ?: return null

    if (matchesAnySuffix(clean, customAllowedDomains)) {
      return null
    }
    if (matchesAnySuffix(clean, customBlockedDomains)) {
      return categorizeDomain(clean, defaultCategory = TrackerCategory.OTHER)
    }
    if (matchesAnySuffix(clean, downloadedPhishDomains)) {
      return TrackerCategory.PHISHING_MALWARE
    }
    var probe: String? = clean
    while (!probe.isNullOrEmpty()) {
      builtInCategorizedDomains[probe]?.let { return it }
      val dot = probe.indexOf('.')
      probe = if (dot >= 0 && dot + 1 < probe.length) probe.substring(dot + 1) else null
    }
    return null
  }

  fun categorizeDomain(
    domain: String,
    defaultCategory: TrackerCategory = TrackerCategory.OTHER,
  ): TrackerCategory {
    val lower = domain.lowercase(Locale.US)
    builtInCategorizedDomains.entries.firstOrNull { lower == it.key || lower.endsWith(".${it.key}") }
      ?.let { return it.value }
    return when {
      lower.contains("ad") || lower.contains("doubleclick") || lower.contains("banner") ->
        TrackerCategory.ADS
      lower.contains("analytics") ||
        lower.contains("track") ||
        lower.contains("metric") ||
        lower.contains("pixel") -> TrackerCategory.ANALYTICS
      lower.contains("telemetry") || lower.contains("mistat") || lower.contains("stat") ->
        TrackerCategory.TELEMETRY
      lower.contains("phish") || lower.contains("malware") || lower.contains("login-verify") ->
        TrackerCategory.PHISHING_MALWARE
      else -> defaultCategory
    }
  }

  fun classifyAppCategory(packageName: String): String {
    val lower = packageName.lowercase(Locale.US)
    return when {
      lower.contains("chrome") ||
        lower.contains("browser") ||
        lower.contains("firefox") ||
        lower.contains("opera") ||
        lower.contains("brave") -> "Browsers"
      lower.contains("whatsapp") ||
        lower.contains("instagram") ||
        lower.contains("facebook") ||
        lower.contains("tiktok") ||
        lower.contains("snapchat") ||
        lower.contains("twitter") ||
        lower.contains("telegram") -> "Social"
      lower.contains("youtube") ||
        lower.contains("spotify") ||
        lower.contains("netflix") ||
        lower.contains("twitch") -> "Media"
      lower.contains("amazon") || lower.contains("noon") || lower.contains("ebay") -> "Shopping"
      lower == "android" || lower.startsWith("com.android.") || lower.startsWith("com.google.android.gms") ->
        "System"
      else -> "Other Apps"
    }
  }

  fun normalizeDomain(raw: String): String? {
    val trimmed = raw.trim().trimEnd('.').lowercase(Locale.US)
    if (trimmed.isEmpty() || trimmed.length > 253 || !trimmed.contains('.')) return null
    if (trimmed.any { it.isWhitespace() || it == '/' || it == ':' }) return null
    return trimmed
  }

  private fun matchesAnySuffix(domain: String, set: Set<String>): Boolean {
    if (set.isEmpty()) return false
    var probe: String? = domain
    while (!probe.isNullOrEmpty()) {
      if (probe in set) return true
      val dot = probe.indexOf('.')
      probe = if (dot >= 0 && dot + 1 < probe.length) probe.substring(dot + 1) else null
    }
    return false
  }
}

/**
 * Pure heuristic URL analyzer for suspicious phishing/malware patterns.
 */
object LinkHeuristicAnalyzer {
  private val suspiciousTlds = setOf("tk", "ml", "ga", "cf", "gq", "zip", "mov", "top", "xyz", "icu", "click", "cam")
  private val highValueBrands = listOf("paypal", "google", "apple", "microsoft", "amazon", "whatsapp", "instagram", "binance", "chase", "bank")
  private val riskyExtensions = listOf(".apk", ".exe", ".scr", ".bat", ".vbs", ".ps1", ".msi")

  data class HeuristicAnalysis(
    val normalizedUrl: String,
    val host: String,
    val findings: List<String>,
    val riskLevel: RiskLevel,
  )

  fun analyze(rawUrl: String): HeuristicAnalysis {
    val trimmed = rawUrl.trim()
    val withScheme =
      if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed
      } else {
        "https://$trimmed"
      }

    val findings = mutableListOf<String>()
    var score = 0

    val uri = runCatching { URI(withScheme) }.getOrNull()
    val host = uri?.host?.lowercase(Locale.US).orEmpty()

    if (withScheme.startsWith("http://", ignoreCase = true)) {
      findings.add("Unencrypted HTTP scheme (no TLS)")
      score += 2
    }
    if (uri?.userInfo != null) {
      findings.add("Contains '@' userinfo credential obfuscation")
      score += 3
    }
    if (host.isEmpty()) {
      findings.add("Malformed or missing host name")
      score += 3
    } else {
      if (host.startsWith("xn--") || host.contains(".xn--")) {
        findings.add("Internationalized Punycode domain (lookalike risk)")
        score += 3
      }
      if (Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$").matches(host)) {
        findings.add("Raw IPv4 host instead of domain name")
        score += 3
      }
      val tld = host.substringAfterLast('.', "")
      if (tld in suspiciousTlds) {
        findings.add("High-abuse top-level domain (.$tld)")
        score += 2
      }
      val parts = host.split('.')
      if (parts.size >= 5) {
        findings.add("Deeply nested subdomains (${parts.size} labels)")
        score += 2
      }
      val hyphenCount = host.count { it == '-' }
      if (hyphenCount >= 3) {
        findings.add("Excessive hyphens in domain ($hyphenCount)")
        score += 1
      }
      val pathLower = (uri?.path ?: "").lowercase(Locale.US)
      val matchedBrand = highValueBrands.firstOrNull { brand ->
        (host.contains(brand) && !isOfficialBrandHost(host, brand)) ||
          (pathLower.contains(brand) && !isOfficialBrandHost(host, brand))
      }
      if (matchedBrand != null && (host.contains("login") || host.contains("verify") || host.contains("secure") || host.contains("-"))) {
        findings.add("Possible brand impersonation ($matchedBrand)")
        score += 3
      }
    }

    val fullLower = withScheme.lowercase(Locale.US)
    val riskyExt = riskyExtensions.firstOrNull { fullLower.substringBefore('?').endsWith(it) }
    if (riskyExt != null) {
      findings.add("Direct executable/installer download ($riskyExt)")
      score += 3
    }

    val port = uri?.port ?: -1
    if (port != -1 && port != 80 && port != 443) {
      findings.add("Non-standard network port ($port)")
      score += 2
    }

    val risk =
      when {
        score >= 4 -> RiskLevel.HIGH
        score >= 2 -> RiskLevel.MEDIUM
        else -> RiskLevel.LOW
      }

    return HeuristicAnalysis(
      normalizedUrl = withScheme,
      host = host,
      findings = findings,
      riskLevel = risk,
    )
  }

  private fun isOfficialBrandHost(host: String, brand: String): Boolean {
    return host == "$brand.com" || host.endsWith(".$brand.com")
  }
}

/**
 * Classifies Android permissions for APK pre-install inspection and App Privacy audit.
 */
object PermissionRiskClassifier {

  private val highRiskPermissions =
    mapOf(
      "android.permission.BIND_ACCESSIBILITY_SERVICE" to "Can read screen text & automate taps",
      "android.permission.REQUEST_INSTALL_PACKAGES" to "Can prompt installation of other APKs",
      "android.permission.SYSTEM_ALERT_WINDOW" to "Can draw overlays above other apps",
      Manifest.permission.READ_SMS to "Reads SMS messages and OTP codes",
      Manifest.permission.RECEIVE_SMS to "Intercepts incoming SMS messages",
      Manifest.permission.SEND_SMS to "Sends SMS messages (carrier charges/spam risk)",
      Manifest.permission.READ_CALL_LOG to "Reads phone call history",
      Manifest.permission.RECORD_AUDIO to "Records microphone audio",
      Manifest.permission.CAMERA to "Accesses device cameras",
      "android.permission.ACCESS_BACKGROUND_LOCATION" to "Tracks GPS location continuously in background",
      "android.permission.BIND_DEVICE_ADMIN" to "Requests device administrator control",
      "android.permission.MANAGE_EXTERNAL_STORAGE" to "Broad access to all shared device files",
    )

  private val mediumRiskPermissions =
    mapOf(
      Manifest.permission.ACCESS_FINE_LOCATION to "Precise GPS & Wi-Fi location",
      Manifest.permission.ACCESS_COARSE_LOCATION to "Approximate network location",
      Manifest.permission.READ_CONTACTS to "Reads address book contacts",
      Manifest.permission.WRITE_CONTACTS to "Modifies contacts",
      Manifest.permission.READ_EXTERNAL_STORAGE to "Reads shared storage files",
      Manifest.permission.WRITE_EXTERNAL_STORAGE to "Writes shared storage files",
      Manifest.permission.READ_PHONE_STATE to "Reads phone state & carrier identifiers",
      Manifest.permission.CALL_PHONE to "Initiates phone calls",
      Manifest.permission.BLUETOOTH_CONNECT to "Connects to paired Bluetooth devices",
      Manifest.permission.BLUETOOTH_SCAN to "Scans nearby Bluetooth devices",
    )

  fun classify(permission: String, granted: Boolean = false): PermissionRiskItem {
    val short = permission.substringAfterLast('.')
    val highDesc = highRiskPermissions[permission]
    if (highDesc != null) {
      return PermissionRiskItem(
        permission = permission,
        shortName = short,
        riskLevel = RiskLevel.HIGH,
        granted = granted,
        explanationKey = highDesc,
      )
    }
    val medDesc = mediumRiskPermissions[permission]
    if (medDesc != null) {
      return PermissionRiskItem(
        permission = permission,
        shortName = short,
        riskLevel = RiskLevel.MEDIUM,
        granted = granted,
        explanationKey = medDesc,
      )
    }
    return PermissionRiskItem(
      permission = permission,
      shortName = short,
      riskLevel = RiskLevel.LOW,
      granted = granted,
      explanationKey = "Standard functional capability",
    )
  }
}

/**
 * Pure IPv4 + UDP + DNS packet codec for the rootless local VpnService DNS blocker.
 */
object DnsPacketCodec {

  data class ParsedUdpDnsQuery(
    val version: Int,
    val ihlBytes: Int,
    val srcIp: ByteArray,
    val dstIp: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val dnsPayload: ByteArray,
    val queriedDomain: String,
    val dnsTransactionId: Int,
  )

  fun parseIpv4UdpDnsPacket(packet: ByteArray, length: Int): ParsedUdpDnsQuery? {
    if (length < 28) return null
    val version = (packet[0].toInt() ushr 4) and 0x0F
    if (version != 4) return null
    val ihlBytes = (packet[0].toInt() and 0x0F) * 4
    if (ihlBytes < 20 || length < ihlBytes + 8) return null
    val protocol = packet[9].toInt() and 0xFF
    if (protocol != 17) return null // UDP only

    val srcIp = packet.copyOfRange(12, 16)
    val dstIp = packet.copyOfRange(16, 20)
    val srcPort = ((packet[ihlBytes].toInt() and 0xFF) shl 8) or (packet[ihlBytes + 1].toInt() and 0xFF)
    val dstPort = ((packet[ihlBytes + 2].toInt() and 0xFF) shl 8) or (packet[ihlBytes + 3].toInt() and 0xFF)
    if (dstPort != 53) return null

    val udpPayloadOffset = ihlBytes + 8
    val udpLength = ((packet[ihlBytes + 4].toInt() and 0xFF) shl 8) or (packet[ihlBytes + 5].toInt() and 0xFF)
    val dnsLen = minOf(length - udpPayloadOffset, udpLength - 8)
    if (dnsLen < 12) return null

    val dnsPayload = packet.copyOfRange(udpPayloadOffset, udpPayloadOffset + dnsLen)
    val txId = ((dnsPayload[0].toInt() and 0xFF) shl 8) or (dnsPayload[1].toInt() and 0xFF)
    val domain = extractDnsQName(dnsPayload) ?: return null

    return ParsedUdpDnsQuery(
      version = version,
      ihlBytes = ihlBytes,
      srcIp = srcIp,
      dstIp = dstIp,
      srcPort = srcPort,
      dstPort = dstPort,
      dnsPayload = dnsPayload,
      queriedDomain = domain,
      dnsTransactionId = txId,
    )
  }

  /**
   * Parses the first DNS Question QNAME (labels starting at offset 12).
   */
  fun extractDnsQName(dnsPayload: ByteArray): String? {
    if (dnsPayload.size < 13) return null
    val labels = mutableListOf<String>()
    var idx = 12
    var safety = 0
    while (idx < dnsPayload.size && safety++ < 64) {
      val len = dnsPayload[idx].toInt() and 0xFF
      if (len == 0) break
      if ((len and 0xC0) != 0) break // pointer not expected in standard QNAME
      idx++
      if (idx + len > dnsPayload.size) return null
      labels.add(String(dnsPayload, idx, len, Charsets.US_ASCII))
      idx += len
    }
    if (labels.isEmpty()) return null
    return labels.joinToString(".").lowercase(Locale.US)
  }

  /**
   * Builds an NXDOMAIN (RCODE=3) DNS response payload for a blocked domain query.
   */
  fun buildBlockedDnsResponse(queryPayload: ByteArray): ByteArray {
    if (queryPayload.size < 12) return queryPayload
    // Find end of Question section
    var idx = 12
    while (idx < queryPayload.size) {
      val len = queryPayload[idx].toInt() and 0xFF
      idx++
      if (len == 0) break
      idx += len
    }
    val questionEnd = minOf(idx + 4, queryPayload.size)
    val out = queryPayload.copyOfRange(0, questionEnd)
    // Flags: QR=1 (0x80), RD preserved, RA=1 (0x80), RCODE=3 (NXDOMAIN)
    val rdBit = queryPayload[2].toInt() and 0x01
    out[2] = (0x81 or rdBit).toByte()
    out[3] = 0x83.toByte()
    // ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
    out[6] = 0; out[7] = 0
    out[8] = 0; out[9] = 0
    out[10] = 0; out[11] = 0
    return out
  }

  /**
   * Wraps a DNS response payload inside a valid IPv4 + UDP packet with swapped
   * source/destination addresses and ports and recalculated checksums.
   */
  fun buildIpv4UdpResponsePacket(
    query: ParsedUdpDnsQuery,
    dnsResponsePayload: ByteArray,
  ): ByteArray {
    val ipHeaderLen = 20
    val udpHeaderLen = 8
    val totalLen = ipHeaderLen + udpHeaderLen + dnsResponsePayload.size
    val buf = ByteBuffer.allocate(totalLen)

    // IPv4 Header
    buf.put(0x45.toByte()) // Version 4, IHL 5
    buf.put(0x00.toByte())
    buf.putShort(totalLen.toShort())
    buf.putShort((query.dnsTransactionId and 0xFFFF).toShort())
    buf.putShort(0x4000.toShort()) // Don't fragment
    buf.put(64.toByte()) // TTL
    buf.put(17.toByte()) // Protocol UDP
    buf.putShort(0) // Checksum placeholder
    buf.put(query.dstIp) // Swap src/dst
    buf.put(query.srcIp)

    // UDP Header
    val udpLen = udpHeaderLen + dnsResponsePayload.size
    buf.putShort(query.dstPort.toShort())
    buf.putShort(query.srcPort.toShort())
    buf.putShort(udpLen.toShort())
    buf.putShort(0) // UDP checksum placeholder
    buf.put(dnsResponsePayload)

    val raw = buf.array()
    val ipChecksum = computeChecksum(raw, 0, ipHeaderLen)
    raw[10] = (ipChecksum ushr 8).toByte()
    raw[11] = (ipChecksum and 0xFF).toByte()

    val udpChecksum = computeUdpChecksum(raw, query.dstIp, query.srcIp, ipHeaderLen, udpLen)
    raw[ipHeaderLen + 6] = (udpChecksum ushr 8).toByte()
    raw[ipHeaderLen + 7] = (udpChecksum and 0xFF).toByte()

    return raw
  }

  private fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
    var sum = 0L
    var i = offset
    val end = offset + length
    while (i + 1 < end) {
      val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
      sum += word
      i += 2
    }
    if (i < end) {
      sum += (data[i].toInt() and 0xFF) shl 8
    }
    while ((sum ushr 16) != 0L) {
      sum = (sum and 0xFFFF) + (sum ushr 16)
    }
    return sum.inv().toInt() and 0xFFFF
  }

  private fun computeUdpChecksum(
    packet: ByteArray,
    srcIp: ByteArray,
    dstIp: ByteArray,
    udpOffset: Int,
    udpLen: Int,
  ): Int {
    var sum = 0L
    for (i in 0 until 4 step 2) {
      sum += ((srcIp[i].toInt() and 0xFF) shl 8) or (srcIp[i + 1].toInt() and 0xFF)
      sum += ((dstIp[i].toInt() and 0xFF) shl 8) or (dstIp[i + 1].toInt() and 0xFF)
    }
    sum += 17L // UDP protocol
    sum += udpLen.toLong()
    var i = udpOffset
    val end = udpOffset + udpLen
    while (i + 1 < end) {
      val word = ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
      sum += word
      i += 2
    }
    if (i < end) {
      sum += (packet[i].toInt() and 0xFF) shl 8
    }
    while ((sum ushr 16) != 0L) {
      sum = (sum and 0xFFFF) + (sum ushr 16)
    }
    val res = sum.inv().toInt() and 0xFFFF
    return if (res == 0) 0xFFFF else res
  }

  fun bytesToInetAddress(bytes: ByteArray): InetAddress = InetAddress.getByAddress(bytes)
}

/**
 * Pure ARP table and Cell Tower anomaly analyzers.
 */
object ArpAndCellAnalyzer {

  data class ArpRow(val ip: String, val mac: String)

  fun parseArpLines(lines: List<String>): List<ArpRow> {
    return lines.drop(1).mapNotNull { line ->
      val cols = line.trim().split(Regex("\\s+"))
      if (cols.size >= 4 && cols[2] != "0x0" && cols[3] != "00:00:00:00:00:00") {
        ArpRow(ip = cols[0], mac = cols[3].lowercase(Locale.US))
      } else {
        null
      }
    }
  }

  /**
   * Detects multiple IP addresses claiming the exact same MAC address (ARP spoofing indicator).
   */
  fun findDuplicateMacs(rows: List<ArpRow>): Pair<Boolean, String> {
    val grouped = rows.groupBy { it.mac }.filterValues { it.size > 1 }
    if (grouped.isEmpty()) return false to ""
    val detail =
      grouped.entries.joinToString("; ") { (mac, list) ->
        "$mac -> ${list.joinToString(",") { it.ip }}"
      }
    return true to detail
  }

  /**
   * Compares current router snapshot against the user's saved [RouterBaseline].
   */
  fun compareWithBaseline(
    baseline: RouterBaseline?,
    gatewayIp: String,
    gatewayMac: String,
    dnsServers: List<String>,
  ): List<String> {
    if (baseline == null) return emptyList()
    val warnings = mutableListOf<String>()
    if (baseline.gatewayIp.isNotBlank() && gatewayIp.isNotBlank() && baseline.gatewayIp != gatewayIp) {
      warnings.add("Gateway IP changed: ${baseline.gatewayIp} -> $gatewayIp")
    }
    if (baseline.gatewayMac.isNotBlank() &&
      gatewayMac.isNotBlank() &&
      !baseline.gatewayMac.equals(gatewayMac, ignoreCase = true)
    ) {
      warnings.add("Gateway MAC changed: ${baseline.gatewayMac} -> $gatewayMac")
    }
    if (baseline.dnsServers.isNotEmpty() && dnsServers.isNotEmpty() && baseline.dnsServers.toSet() != dnsServers.toSet()) {
      warnings.add("DNS changed: ${baseline.dnsServers.joinToString()} -> ${dnsServers.joinToString()}")
    }
    return warnings
  }

  /**
   * Heuristic check for suspicious sudden serving cell tower shifts (e.g. 4G->2G downgrade).
   */
  fun detectSuspiciousCellTransition(
    previous: CellTowerSnapshot?,
    current: CellTowerSnapshot,
  ): Pair<Boolean, String> {
    if (previous == null) return false to ""
    val elapsedMs = (current.timestampMs - previous.timestampMs).coerceAtLeast(0L)
    val prevHighGen = previous.radioType.contains("LTE") || previous.radioType.contains("NR") || previous.radioType.contains("4G") || previous.radioType.contains("5G")
    val cur2G = current.radioType.contains("GSM") || current.radioType.contains("2G")

    if (prevHighGen && cur2G) {
      return true to "Unexpected downgrade from ${previous.radioType} to ${current.radioType}"
    }
    if (previous.mcc.isNotBlank() && current.mcc.isNotBlank() &&
      (previous.mcc != current.mcc || previous.mnc != current.mnc)
    ) {
      return true to "PLMN operator changed (${previous.mcc}-${previous.mnc} -> ${current.mcc}-${current.mnc})"
    }
    if (elapsedMs in 1..60_000 && previous.lacOrTac != current.lacOrTac && previous.lacOrTac.isNotBlank() && current.lacOrTac.isNotBlank()) {
      return true to "Rapid LAC/TAC shift (${previous.lacOrTac} -> ${current.lacOrTac} in ${elapsedMs / 1000}s)"
    }
    return false to ""
  }
}

/**
 * Aggregates VPN blocked-domain telemetry stored as `"TRACKER_CATEGORY|AppCategory"` keys.
 */
object VpnCategoryAggregator {

  fun aggregateTrackerCategories(blockedByCategory: Map<String, Long>): Map<TrackerCategory, Long> {
    if (blockedByCategory.isEmpty()) return emptyMap()
    val totals = linkedMapOf<TrackerCategory, Long>()
    blockedByCategory.forEach { (rawKey, count) ->
      if (count <= 0L) return@forEach
      val trackerName = rawKey.substringBefore('|').trim().uppercase(Locale.US)
      val category =
        TrackerCategory.entries.firstOrNull { it.name == trackerName } ?: TrackerCategory.OTHER
      totals[category] = (totals[category] ?: 0L) + count
    }
    return totals.entries
      .sortedByDescending { it.value }
      .associate { it.key to it.value }
  }

  fun aggregateAppCategories(
    blockedByCategory: Map<String, Long>,
    recentLogs: List<com.example.domain.model.DnsLogEntry> = emptyList(),
  ): Map<String, Long> {
    val totals = linkedMapOf<String, Long>()
    blockedByCategory.forEach { (rawKey, count) ->
      if (count <= 0L) return@forEach
      if ('|' in rawKey) {
        val appCat = rawKey.substringAfter('|').trim().ifBlank { "Other Apps" }
        totals[appCat] = (totals[appCat] ?: 0L) + count
      }
    }
    if (totals.isEmpty() && recentLogs.isNotEmpty()) {
      recentLogs
        .asSequence()
        .filter { it.blocked }
        .forEach { log ->
          val appCat = DomainBlocklistMatcher.classifyAppCategory(log.packageName)
          totals[appCat] = (totals[appCat] ?: 0L) + 1L
        }
    }
    return totals.entries
      .sortedByDescending { it.value }
      .associate { it.key to it.value }
  }
}

package com.example.domain.analyzer

import com.example.domain.model.HttpHeaderFinding
import com.example.domain.model.JwtDecodeResult
import com.example.domain.model.LanRejectionReason
import com.example.domain.model.LanTargetValidation
import com.example.domain.model.PasswordStrengthResult
import com.example.domain.model.PortScanRangeMode
import com.example.domain.model.PossibleCveMatch
import com.example.domain.model.RiskLevel
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.log2
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Enforces strict defensive scope for LAN & Default-Credential tools:
 * - Only RFC1918 IPv4 addresses inside the phone's active Wi-Fi `/24` subnet, OR
 * - Explicit loopback `127.0.0.1` / `localhost` for the built-in Local Practice Server.
 */
object LabTargetValidator {

  fun isValidIpv4(input: String): Boolean {
    val parts = input.trim().split('.')
    if (parts.size != 4) return false
    return parts.all { part ->
      part.isNotEmpty() && part.all(Char::isDigit) && (part.toIntOrNull()?.let { it in 0..255 } == true)
    }
  }

  fun isRfc1918PrivateIpv4(ip: String): Boolean {
    if (!isValidIpv4(ip)) return false
    val octets = ip.trim().split('.').map { it.toInt() }
    val a = octets[0]
    val b = octets[1]
    return when {
      a == 10 -> true
      a == 172 && b in 16..31 -> true
      a == 192 && b == 168 -> true
      else -> false
    }
  }

  fun isStrictLoopbackHost(host: String): Boolean {
    val clean = host.trim().lowercase(Locale.US)
    return clean == "127.0.0.1" || clean == "localhost"
  }

  fun validateLanOwnTarget(
    rawHost: String,
    activeWifiPrefix: String?,
  ): LanTargetValidation {
    val host = rawHost.trim().removePrefix("http://").removePrefix("https://").substringBefore("/").substringBefore(":")
    if (host.isBlank()) {
      return LanTargetValidation.Rejected(LanRejectionReason.EMPTY_OR_INVALID)
    }
    if (isStrictLoopbackHost(host)) {
      return LanTargetValidation.Allowed(ip = "127.0.0.1", isLoopback = true)
    }
    if (!isValidIpv4(host)) {
      return LanTargetValidation.Rejected(LanRejectionReason.EMPTY_OR_INVALID)
    }
    if (!isRfc1918PrivateIpv4(host)) {
      return LanTargetValidation.Rejected(LanRejectionReason.OUTSIDE_RFC1918)
    }
    if (activeWifiPrefix.isNullOrBlank()) {
      return LanTargetValidation.Rejected(LanRejectionReason.NOT_CONNECTED_TO_WIFI)
    }
    if (!host.startsWith("$activeWifiPrefix.")) {
      return LanTargetValidation.Rejected(LanRejectionReason.OUTSIDE_ACTIVE_SUBNET)
    }
    return LanTargetValidation.Allowed(ip = host, isLoopback = false)
  }

  fun normalizeHttpUrl(rawInput: String): String? {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) return null
    val withScheme =
      if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed
      } else {
        val hostPart = trimmed.substringBefore("/").substringBefore(":")
        if (isStrictLoopbackHost(hostPart) || isRfc1918PrivateIpv4(hostPart)) "http://$trimmed"
        else "https://$trimmed"
      }
    val parsed = runCatching { URI(withScheme) }.getOrNull() ?: return null
    if (parsed.host.isNullOrBlank()) return null
    return parsed.toString()
  }

  fun extractDomain(rawInput: String): String? {
    val cleaned =
      rawInput.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore("/")
        .substringBefore(":")
        .lowercase(Locale.US)
    if (cleaned.isBlank() || cleaned.length > 253) return null
    val domainRegex = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$")
    return if (domainRegex.matches(cleaned)) cleaned else null
  }
}

/**
 * Curated offline advisory table mapping common service banner strings to known CVEs.
 * Always marks matches as "Possible (verify version manually)" — never "confirmed".
 */
object OfflineBannerCveDatabase {

  private data class CveRule(
    val pattern: Regex,
    val cveId: String,
    val product: String,
    val affectedNote: String,
    val severity: RiskLevel,
    val summary: String,
  )

  private val rules =
    listOf(
      CveRule(
        pattern = Regex("""Apache/2\.4\.49\b""", RegexOption.IGNORE_CASE),
        cveId = "CVE-2021-41773",
        product = "Apache HTTP Server",
        affectedNote = "2.4.49",
        severity = RiskLevel.HIGH,
        summary = "Path traversal & potential file disclosure if misconfigured.",
      ),
      CveRule(
        pattern = Regex("""Apache/2\.4\.50\b""", RegexOption.IGNORE_CASE),
        cveId = "CVE-2021-42013",
        product = "Apache HTTP Server",
        affectedNote = "2.4.50",
        severity = RiskLevel.HIGH,
        summary = "Path traversal fix bypass in Apache 2.4.50.",
      ),
      CveRule(
        pattern = Regex("""OpenSSH[_/ ]7\.[0-7]\b""", RegexOption.IGNORE_CASE),
        cveId = "CVE-2018-15473",
        product = "OpenSSH",
        affectedNote = "7.0 – 7.7",
        severity = RiskLevel.MEDIUM,
        summary = "Legacy OpenSSH user enumeration weakness; update SSH daemon.",
      ),
      CveRule(
        pattern = Regex("""nginx/1\.(1[0-8]|20\.0)\b""", RegexOption.IGNORE_CASE),
        cveId = "CVE-2021-23017",
        product = "nginx",
        affectedNote = "0.6.18 – 1.20.0",
        severity = RiskLevel.HIGH,
        summary = "1-byte memory overwrite in DNS resolver when DNS resolver enabled.",
      ),
      CveRule(
        pattern = Regex("""dropbear[_/ ]201[4-8]\.\d+""", RegexOption.IGNORE_CASE),
        cveId = "CVE-2018-15599",
        product = "Dropbear SSH",
        affectedNote = "2014–2018.76",
        severity = RiskLevel.MEDIUM,
        summary = "Username validity timing/side-channel in older embedded router firmware.",
      ),
      CveRule(
        pattern = Regex("""MiniUPnPd/1\.[0-9]\b""", RegexOption.IGNORE_CASE),
        cveId = "CVE-2013-0230",
        product = "MiniUPnPd",
        affectedNote = "1.x legacy",
        severity = RiskLevel.HIGH,
        summary = "Legacy UPnP implementation issues; disable UPnP on router WAN/LAN if unused.",
      ),
      CveRule(
        pattern = Regex("""Boa/0\.9\d""", RegexOption.IGNORE_CASE),
        cveId = "CVE-2017-9833",
        product = "Boa Embedded Web Server",
        affectedNote = "0.94.x unmaintained",
        severity = RiskLevel.HIGH,
        summary = "Unmaintained embedded router/camera web UI server; isolate on VLAN.",
      ),
      CveRule(
        pattern = Regex("""GoAhead-Webs|GoAhead/\d""", RegexOption.IGNORE_CASE),
        cveId = "CVE-2017-17562",
        product = "Embedthis GoAhead",
        affectedNote = "< 3.6.5",
        severity = RiskLevel.HIGH,
        summary = "Legacy IoT web server; check vendor firmware updates immediately.",
      ),
      CveRule(
        pattern = Regex("""lighttpd/1\.4\.([0-4]\d|5[0-3])\b""", RegexOption.IGNORE_CASE),
        cveId = "CVE-2019-11072",
        product = "lighttpd",
        affectedNote = "< 1.4.54",
        severity = RiskLevel.MEDIUM,
        summary = "Older embedded lighttpd version; check router/NAS firmware version.",
      ),
    )

  fun matchBanner(bannerText: String): List<PossibleCveMatch> {
    if (bannerText.isBlank()) return emptyList()
    return rules
      .filter { it.pattern.containsMatchIn(bannerText) }
      .map { r ->
        PossibleCveMatch(
          cveId = r.cveId,
          product = r.product,
          affectedVersionNote = r.affectedNote,
          severity = r.severity,
          summary = r.summary,
          confidenceLabel = "Possible (verify version manually)",
        )
      }
  }
}

/**
 * Curated port lists & common service name lookup for the defensive Port Scanner.
 */
object PortListCatalog {

  val top100Ports: List<Int> =
    listOf(
      21, 22, 23, 25, 26, 53, 67, 68, 69, 80,
      81, 82, 88, 110, 111, 113, 119, 123, 135, 137,
      138, 139, 143, 161, 179, 199, 389, 443, 445, 465,
      500, 512, 513, 514, 515, 548, 554, 587, 631, 636,
      873, 902, 990, 993, 995, 1025, 1080, 1194, 1433, 1521,
      1723, 1883, 1900, 2000, 2049, 2082, 2083, 2121, 2222, 2323,
      3000, 3128, 3260, 3306, 3389, 3690, 4443, 4500, 5000, 5001,
      5060, 5353, 5432, 5555, 5672, 5800, 5900, 6000, 6379, 6667,
      7001, 7547, 8000, 8008, 8080, 8081, 8088, 8181, 8200, 8443,
      8883, 8888, 9000, 9090, 9100, 9200, 10000, 18080, 27017, 49152,
    )

  fun portsForMode(mode: PortScanRangeMode, customSpec: String): List<Int> {
    return when (mode) {
      PortScanRangeMode.TOP_100 -> top100Ports
      PortScanRangeMode.TOP_1000 -> ((1..990).toList() + listOf(1433, 1883, 1900, 3306, 3389, 5000, 5432, 5900, 8080, 8443)).distinct()
      PortScanRangeMode.CUSTOM -> parseCustomPorts(customSpec)
    }
  }

  fun parseCustomPorts(spec: String): List<Int> {
    if (spec.isBlank()) return emptyList()
    val result = linkedSetOf<Int>()
    spec.split(',', ' ', ';').forEach { token ->
      val clean = token.trim()
      if (clean.isEmpty()) return@forEach
      if ('-' in clean) {
        val parts = clean.split('-')
        if (parts.size == 2) {
          val start = parts[0].trim().toIntOrNull()
          val end = parts[1].trim().toIntOrNull()
          if (start != null && end != null && start in 1..65535 && end in start..65535) {
            val cappedEnd = minOf(end, start + 1500)
            for (p in start..cappedEnd) {
              result.add(p)
              if (result.size >= 1500) return result.toList().sorted()
            }
          }
        }
      } else {
        clean.toIntOrNull()?.takeIf { it in 1..65535 }?.let { result.add(it) }
      }
      if (result.size >= 1500) return result.toList().sorted()
    }
    return result.toList().sorted()
  }

  fun serviceName(port: Int): String =
    when (port) {
      21 -> "FTP"
      22 -> "SSH"
      23 -> "Telnet"
      25 -> "SMTP"
      53 -> "DNS"
      80, 81, 82, 8000, 8008, 8080, 8081, 8888, 18080 -> "HTTP"
      110 -> "POP3"
      123 -> "NTP"
      139, 445 -> "SMB"
      143 -> "IMAP"
      161 -> "SNMP"
      443, 4443, 8443 -> "HTTPS"
      548 -> "AFP"
      554 -> "RTSP (Camera)"
      631 -> "IPP (Printer)"
      993 -> "IMAPS"
      995 -> "POP3S"
      1883 -> "MQTT"
      1900 -> "UPnP / SSDP"
      3306 -> "MySQL"
      3389 -> "RDP"
      5000 -> "UPnP / Flask / Admin"
      5353 -> "mDNS"
      5432 -> "PostgreSQL"
      5555 -> "ADB over TCP"
      5900 -> "VNC"
      6379 -> "Redis"
      7547 -> "TR-069 (ISP CWMP)"
      8883 -> "MQTT-TLS"
      9100 -> "JetDirect Printer"
      else -> "TCP/$port"
    }
}

/**
 * Evaluates standard HTTP defensive security response headers.
 */
object HttpSecurityHeadersAnalyzer {

  fun evaluate(headersMap: Map<String, String>): Pair<Int, List<HttpHeaderFinding>> {
    val lower = headersMap.entries.associate { (k, v) -> k.lowercase(Locale.US) to v.trim() }

    val hsts = lower["strict-transport-security"].orEmpty()
    val csp = lower["content-security-policy"].orEmpty()
    val xfo = lower["x-frame-options"].orEmpty()
    val xcto = lower["x-content-type-options"].orEmpty()
    val refPolicy = lower["referrer-policy"].orEmpty()
    val permPolicy = lower["permissions-policy"].orEmpty()

    val findings =
      listOf(
        HttpHeaderFinding(
          headerName = "Strict-Transport-Security",
          present = hsts.isNotBlank(),
          value = hsts,
          passed = hsts.contains("max-age=", ignoreCase = true) && !hsts.contains("max-age=0"),
          weightPoints = 20,
          adviceKey = "Add Strict-Transport-Security: max-age=31536000; includeSubDomains",
        ),
        HttpHeaderFinding(
          headerName = "Content-Security-Policy",
          present = csp.isNotBlank(),
          value = csp,
          passed = csp.isNotBlank() && !csp.contains("unsafe-inline", ignoreCase = true),
          weightPoints = 25,
          adviceKey = "Define Content-Security-Policy (e.g. default-src 'self') without unsafe-inline",
        ),
        HttpHeaderFinding(
          headerName = "X-Frame-Options",
          present = xfo.isNotBlank(),
          value = xfo,
          passed = xfo.equals("DENY", true) || xfo.equals("SAMEORIGIN", true),
          weightPoints = 15,
          adviceKey = "Set X-Frame-Options: DENY or SAMEORIGIN to block clickjacking",
        ),
        HttpHeaderFinding(
          headerName = "X-Content-Type-Options",
          present = xcto.isNotBlank(),
          value = xcto,
          passed = xcto.equals("nosniff", ignoreCase = true),
          weightPoints = 15,
          adviceKey = "Set X-Content-Type-Options: nosniff to prevent MIME sniffing",
        ),
        HttpHeaderFinding(
          headerName = "Referrer-Policy",
          present = refPolicy.isNotBlank(),
          value = refPolicy,
          passed = refPolicy.isNotBlank() && !refPolicy.equals("unsafe-url", ignoreCase = true),
          weightPoints = 15,
          adviceKey = "Set Referrer-Policy: strict-origin-when-cross-origin or no-referrer",
        ),
        HttpHeaderFinding(
          headerName = "Permissions-Policy",
          present = permPolicy.isNotBlank(),
          value = permPolicy,
          passed = permPolicy.isNotBlank(),
          weightPoints = 10,
          adviceKey = "Set Permissions-Policy: camera=(), microphone=(), geolocation=()",
        ),
      )

    val score = findings.sumOf { if (it.passed) it.weightPoints else if (it.present) it.weightPoints / 2 else 0 }
    return score.coerceIn(0, 100) to findings
  }
}

/**
 * Real offline cryptographic hashing, encoding/decoding, JWT decoder (decode only),
 * hash identification, and SecureRandom password tools.
 */
object CryptoAndEncodingLabEngine {

  private val secureRandom = SecureRandom()

  fun digestHex(algorithm: String, data: ByteArray): String {
    val md = MessageDigest.getInstance(algorithm)
    return md.digest(data).joinToString("") { "%02x".format(Locale.US, it) }
  }

  fun computeAllHashes(text: String): Map<String, String> {
    val bytes = text.toByteArray(Charsets.UTF_8)
    return linkedMapOf(
      "MD5" to digestHex("MD5", bytes),
      "SHA-1" to digestHex("SHA-1", bytes),
      "SHA-256" to digestHex("SHA-256", bytes),
      "SHA-512" to digestHex("SHA-512", bytes),
    )
  }

  fun identifyHashFormat(raw: String): String {
    val s = raw.trim()
    if (s.isEmpty()) return "Empty input"
    return when {
      s.startsWith("\$2a\$") || s.startsWith("\$2b\$") || s.startsWith("\$2y\$") -> "bcrypt (adaptive salted password hash)"
      s.startsWith("\$argon2") -> "Argon2 (modern memory-hard password hash)"
      s.startsWith("\$6\$") -> "SHA-512 crypt (\$6\$)"
      s.startsWith("\$5\$") -> "SHA-256 crypt (\$5\$)"
      s.matches(Regex("^[a-fA-F0-9]{32}$")) -> "32-char hex: MD5 or NTLM (broken for security/passwords)"
      s.matches(Regex("^[a-fA-F0-9]{40}$")) -> "40-char hex: SHA-1 or RIPEMD-160 (deprecated for signatures)"
      s.matches(Regex("^[a-fA-F0-9]{56}$")) -> "56-char hex: SHA-224 or SHA3-224"
      s.matches(Regex("^[a-fA-F0-9]{64}$")) -> "64-char hex: SHA-256, SHA3-256, or BLAKE2s"
      s.matches(Regex("^[a-fA-F0-9]{96}$")) -> "96-char hex: SHA-384"
      s.matches(Regex("^[a-fA-F0-9]{128}$")) -> "128-char hex: SHA-512, SHA3-512, or Whirlpool"
      else -> "Unrecognized format (length ${s.length}) — not a standard fixed hex or modular crypt hash"
    }
  }

  fun encodeBase64(text: String): String =
    Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

  fun decodeBase64(b64: String): Result<String> = runCatching {
    val clean = b64.trim().replace('-', '+').replace('_', '/')
    val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
    String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
  }

  fun encodeUrl(text: String): String =
    URLEncoder.encode(text, Charsets.UTF_8.name())

  fun decodeUrl(text: String): Result<String> = runCatching {
    URLDecoder.decode(text, Charsets.UTF_8.name())
  }

  fun encodeHex(text: String): String =
    text.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(Locale.US, it) }

  fun decodeHex(hex: String): Result<String> = runCatching {
    val clean = hex.trim().replace(" ", "").replace(":", "")
    require(clean.isNotEmpty() && clean.length % 2 == 0) { "Hex length must be even" }
    val bytes = ByteArray(clean.length / 2) { idx ->
      clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
    }
    String(bytes, Charsets.UTF_8)
  }

  private val prettyJson = Json { prettyPrint = true }

  /**
   * Decodes JWT header + payload locally (NEVER verifies signature).
   * Explicitly flags `alg=none` and expired `exp` timestamps.
   */
  fun decodeJwt(token: String, nowEpochSec: Long = System.currentTimeMillis() / 1000L): JwtDecodeResult {
    val parts = token.trim().split('.')
    if (parts.size < 2 || parts.size > 3) {
      return JwtDecodeResult(
        validFormat = false,
        headerJson = "",
        payloadJson = "",
        algorithm = "",
        algNoneFlagged = false,
        expiredFlagged = false,
        expirySummary = "",
        errorNote = "JWT must contain 2 or 3 dot-separated segments (header.payload.signature)",
      )
    }

    return try {
      val headerBytes = decodeBase64UrlSegment(parts[0])
      val payloadBytes = decodeBase64UrlSegment(parts[1])
      val headerRaw = String(headerBytes, Charsets.UTF_8)
      val payloadRaw = String(payloadBytes, Charsets.UTF_8)

      val headerObj = prettyJson.parseToJsonElement(headerRaw).jsonObject
      val payloadObj = prettyJson.parseToJsonElement(payloadRaw).jsonObject
      val alg = headerObj["alg"]?.jsonPrimitive?.contentOrNull ?: "(missing)"
      val algNone = alg.equals("none", ignoreCase = true) || alg == "(missing)" || parts.getOrNull(2).isNullOrBlank()

      val expVal = payloadObj["exp"]?.jsonPrimitive?.longOrNull ?: -1L
      val expired = expVal in 1 until nowEpochSec
      val expiryText =
        if (expVal > 0L) {
          val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
          }
          val dateStr = fmt.format(Date(expVal * 1000L))
          if (expired) "EXPIRED at $dateStr" else "Valid until $dateStr (signature not verified)"
        } else {
          "No exp claim present"
        }

      JwtDecodeResult(
        validFormat = true,
        headerJson = prettyJson.encodeToString(JsonElement.serializer(), headerObj),
        payloadJson = prettyJson.encodeToString(JsonElement.serializer(), payloadObj),
        algorithm = alg,
        algNoneFlagged = algNone,
        expiredFlagged = expired,
        expirySummary = expiryText,
        issuer = payloadObj["iss"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        subject = payloadObj["sub"]?.jsonPrimitive?.contentOrNull.orEmpty(),
      )
    } catch (e: Exception) {
      JwtDecodeResult(
        validFormat = false,
        headerJson = "",
        payloadJson = "",
        algorithm = "",
        algNoneFlagged = false,
        expiredFlagged = false,
        expirySummary = "",
        errorNote = "Invalid JWT encoding/JSON: ${e.localizedMessage?.take(80)}",
      )
    }
  }

  private fun decodeBase64UrlSegment(segment: String): ByteArray {
    val clean = segment.trim().replace('-', '+').replace('_', '/')
    val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
    return Base64.getDecoder().decode(padded)
  }

  fun generateSecurePassword(length: Int = 16, includeSymbols: Boolean = true): String {
    val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    val lower = "abcdefghijkmnopqrstuvwxyz"
    val digits = "23456789"
    val symbols = "!@#$%^&*-_+="
    val pool = buildString {
      append(upper).append(lower).append(digits)
      if (includeSymbols) append(symbols)
    }
    val safeLen = length.coerceIn(8, 64)
    val chars = CharArray(safeLen) { pool[secureRandom.nextInt(pool.length)] }
    // Ensure character class coverage
    chars[0] = upper[secureRandom.nextInt(upper.length)]
    chars[1] = lower[secureRandom.nextInt(lower.length)]
    chars[2] = digits[secureRandom.nextInt(digits.length)]
    if (includeSymbols) chars[3] = symbols[secureRandom.nextInt(symbols.length)]
    // Fisher-Yates shuffle
    for (i in chars.indices.reversed()) {
      val j = secureRandom.nextInt(i + 1)
      val tmp = chars[i]
      chars[i] = chars[j]
      chars[j] = tmp
    }
    return String(chars)
  }

  fun evaluatePasswordStrength(password: String): PasswordStrengthResult {
    if (password.isEmpty()) {
      return PasswordStrengthResult(0, 0.0, "empty", RiskLevel.HIGH)
    }
    var poolSize = 0
    if (password.any { it in 'a'..'z' }) poolSize += 26
    if (password.any { it in 'A'..'Z' }) poolSize += 26
    if (password.any { it in '0'..'9' }) poolSize += 10
    if (password.any { !it.isLetterOrDigit() }) poolSize += 32
    val entropy = password.length * log2(poolSize.coerceAtLeast(1).toDouble())
    val (label, risk) =
      when {
        entropy < 36.0 -> "weak" to RiskLevel.HIGH
        entropy < 60.0 -> "fair" to RiskLevel.MEDIUM
        entropy < 80.0 -> "strong" to RiskLevel.LOW
        else -> "very_strong" to RiskLevel.LOW
      }
    return PasswordStrengthResult(
      length = password.length,
      entropyBits = (entropy * 10).toInt() / 10.0,
      labelKey = label,
      riskLevel = risk,
    )
  }
}

/**
 * Scans APK DEX / string tables for real tracker SDK signatures and embedded HTTP(S) URLs.
 */
object ApkStaticPatternScanner {

  private val knownTrackerSignatures: List<Pair<String, String>> =
    listOf(
      "com.google.android.gms.ads" to "Google AdMob",
      "com/google/android/gms/ads" to "Google AdMob",
      "com.google.firebase.analytics" to "Firebase Analytics",
      "com/google/firebase/analytics" to "Firebase Analytics",
      "com.facebook.ads" to "Meta Audience Network",
      "com/facebook/ads" to "Meta Audience Network",
      "com.facebook.appevents" to "Meta App Events SDK",
      "com/facebook/appevents" to "Meta App Events SDK",
      "com.appsflyer" to "AppsFlyer Attribution",
      "com/appsflyer" to "AppsFlyer Attribution",
      "com.adjust.sdk" to "Adjust Analytics",
      "com/adjust/sdk" to "Adjust Analytics",
      "io.branch.referral" to "Branch.io Attribution",
      "io/branch/referral" to "Branch.io Attribution",
      "com.mixpanel.android" to "Mixpanel Analytics",
      "com/mixpanel/android" to "Mixpanel Analytics",
      "com.amplitude" to "Amplitude Analytics",
      "com/amplitude" to "Amplitude Analytics",
      "com.onesignal" to "OneSignal Push/Analytics",
      "com/onesignal" to "OneSignal Push/Analytics",
      "com.unity3d.ads" to "Unity Ads",
      "com/unity3d/ads" to "Unity Ads",
      "com.applovin" to "AppLovin Ads",
      "com/applovin" to "AppLovin Ads",
      "io.sentry" to "Sentry Crash Telemetry",
      "io/sentry" to "Sentry Crash Telemetry",
    )

  private val urlRegex = Regex("""https?://[a-zA-Z0-9._~:/?#\[\]@!$&'()*+,;=%-]{6,140}""")

  fun scanTextChunk(
    text: String,
    trackersOut: MutableSet<String>,
    urlsOut: MutableSet<String>,
  ) {
    for ((needle, label) in knownTrackerSignatures) {
      if (text.contains(needle, ignoreCase = false)) {
        trackersOut.add(label)
      }
    }
    if (urlsOut.size < 60) {
      urlRegex.findAll(text).forEach { match ->
        val candidate = match.value.trimEnd('.', ',', ';', ')', '"', '\'')
        val lower = candidate.lowercase(Locale.US)
        if (!lower.startsWith("http://schemas.android.com") &&
          !lower.startsWith("http://www.w3.org") &&
          !lower.startsWith("http://ns.adobe.com") &&
          urlsOut.size < 60
        ) {
          urlsOut.add(candidate)
        }
      }
    }
  }

  fun detectDangerousPermissionCombos(permissions: List<String>): List<String> {
    val set = permissions.toSet()
    val hasInternet = "android.permission.INTERNET" in set
    val combos = mutableListOf<String>()
    if (hasInternet && ("android.permission.READ_SMS" in set || "android.permission.RECEIVE_SMS" in set)) {
      combos.add("SMS read/receive + INTERNET (potential OTP/message exfiltration risk)")
    }
    if (hasInternet && "android.permission.CAMERA" in set && "android.permission.RECORD_AUDIO" in set) {
      combos.add("CAMERA + RECORD_AUDIO + INTERNET (remote AV capture risk)")
    }
    if ("android.permission.BIND_ACCESSIBILITY_SERVICE" in set && "android.permission.SYSTEM_ALERT_WINDOW" in set) {
      combos.add("Accessibility Service + Overlay (screen-reading/tap-hijacking risk)")
    }
    if ("android.permission.ACCESS_FINE_LOCATION" in set && "android.permission.ACCESS_BACKGROUND_LOCATION" in set) {
      combos.add("Fine + Background Location (continuous movement tracking)")
    }
    if (hasInternet && "android.permission.READ_CONTACTS" in set) {
      combos.add("READ_CONTACTS + INTERNET (address book upload capability)")
    }
    if ("android.permission.REQUEST_INSTALL_PACKAGES" in set && hasInternet) {
      combos.add("REQUEST_INSTALL_PACKAGES + INTERNET (sideloading dropper capability)")
    }
    return combos
  }
}

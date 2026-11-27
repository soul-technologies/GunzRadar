package com.example.data.lab

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.example.domain.analyzer.LabTargetValidator
import com.example.domain.analyzer.OfflineBannerCveDatabase
import com.example.domain.analyzer.PortListCatalog
import com.example.domain.analyzer.SubnetHelper
import com.example.domain.model.CredCheckAttempt
import com.example.domain.model.DefaultCredCheckResult
import com.example.domain.model.LanTargetValidation
import com.example.domain.model.PortFinding
import com.example.domain.model.PortScanRangeMode
import com.example.domain.model.PortScanResult
import com.example.domain.model.RiskLevel
import com.example.domain.model.TlsAuditResult
import com.example.domain.model.TlsCertDetail
import com.example.domain.model.TlsProtocolSupport
import com.example.util.PinSecurityHelper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Engines for Security Lab Tools #1, #2, and #3:
 * 1. Port & Service Scanner (TCP connect + banner grab + HTTP/TLS fingerprint + offline possible CVE lookup)
 * 2. Default-Credential Checker (HTTP Basic Auth, strict max 3 attempts per device)
 * 3. TLS/SSL Checker (supported protocols, cipher, cert chain, expiry, SAN/hostname verification)
 */
@Singleton
class NetworkScanLabEngine
@Inject
constructor(
  private val connectivityManager: ConnectivityManager,
  private val wifiManager: WifiManager,
) {

  private val credAttemptHistory = ConcurrentHashMap<String, Int>()

  fun getActiveWifiContext(): Pair<String?, String?> {
    val active = connectivityManager.activeNetwork
    val caps = active?.let { connectivityManager.getNetworkCapabilities(it) }
    val linkProps = active?.let { connectivityManager.getLinkProperties(it) }
    if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true || linkProps == null) {
      return null to null
    }
    val localIp =
      linkProps.linkAddresses
        .map { it.address }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { !it.isLoopbackAddress }
        ?.hostAddress
        ?: run {
          @Suppress("DEPRECATION")
          SubnetHelper.intIpToString(wifiManager.dhcpInfo?.ipAddress ?: 0)
        }
    val gatewayIp =
      linkProps.routes
        .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
        ?.gateway
        ?.hostAddress
        ?: run {
          @Suppress("DEPRECATION")
          SubnetHelper.intIpToString(wifiManager.dhcpInfo?.gateway ?: 0)
        }
    val prefix = SubnetHelper.subnetPrefixFromIp(localIp)
    return prefix to gatewayIp.ifBlank { null }
  }

  fun validateOwnLanHost(rawHost: String): LanTargetValidation {
    val (prefix, _) = getActiveWifiContext()
    return LabTargetValidator.validateLanOwnTarget(rawHost, prefix)
  }

  // ---------------------------------------------------------------------------
  // Tool 1: Port & Service Scanner
  // ---------------------------------------------------------------------------
  suspend fun scanPorts(
    rawTargetIp: String,
    rangeMode: PortScanRangeMode,
    customSpec: String,
  ): Result<PortScanResult> =
    withContext(Dispatchers.IO) {
      val validation = validateOwnLanHost(rawTargetIp)
      if (validation is LanTargetValidation.Rejected) {
        return@withContext Result.failure(IllegalArgumentException(validation.reasonCode.name))
      }
      val allowed = validation as LanTargetValidation.Allowed
      val targetIp = allowed.ip
      val ports = PortListCatalog.portsForMode(rangeMode, customSpec)
      if (ports.isEmpty()) {
        return@withContext Result.failure(IllegalArgumentException("EMPTY_PORT_LIST"))
      }

      val startMs = System.currentTimeMillis()
      val timeoutMs = if (allowed.isLoopback) 160 else 280
      val semaphore = Semaphore(if (ports.size > 200) 48 else 24)
      val openFindings = mutableListOf<PortFinding>()

      coroutineScope {
        val deferred =
          ports.map { port ->
            async {
              semaphore.withPermit {
                probePortAndBanner(targetIp, port, timeoutMs)
              }
            }
          }
        openFindings.addAll(deferred.awaitAll().filterNotNull())
      }

      val sorted = openFindings.sortedBy { it.port }
      val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
      Result.success(
        PortScanResult(
          targetIp = targetIp,
          isLoopbackPractice = allowed.isLoopback,
          scannedPortsCount = ports.size,
          durationMs = elapsed,
          openPorts = sorted,
        )
      )
    }

  private fun probePortAndBanner(ip: String, port: Int, connectTimeoutMs: Int): PortFinding? {
    val t0 = System.currentTimeMillis()
    val connected =
      runCatching {
        Socket().use { socket ->
          socket.connect(InetSocketAddress(ip, port), connectTimeoutMs)
          socket.soTimeout = 700
          val latency = (System.currentTimeMillis() - t0).coerceAtLeast(1L)

          var banner = ""
          var serverHeader = ""
          var tlsDetected = false

          // 1. Try reading immediate banner (SSH, FTP, SMTP, Telnet)
          val initialBuf = ByteArray(512)
          val firstRead =
            runCatching {
              socket.getInputStream().read(initialBuf)
            }.getOrDefault(-1)

          if (firstRead > 0) {
            banner = String(initialBuf, 0, firstRead, Charsets.UTF_8)
              .replace(Regex("[\r\n]+"), " ")
              .trim()
              .take(180)
          } else if (port in setOf(443, 465, 636, 993, 995, 4443, 8443, 8883)) {
            tlsDetected = probeTlsOnPort(ip, port)
            banner = if (tlsDetected) "TLS/SSL listener active" else ""
          } else {
            // 2. Send safe HTTP HEAD probe for web/admin/IoT ports
            runCatching {
              val req = "HEAD / HTTP/1.0\r\nHost: $ip\r\nConnection: close\r\n\r\n"
              socket.getOutputStream().write(req.toByteArray(Charsets.US_ASCII))
              socket.getOutputStream().flush()
              val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
              val lines = mutableListOf<String>()
              while (lines.size < 8) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                lines.add(line)
                if (line.startsWith("Server:", ignoreCase = true)) {
                  serverHeader = line.substringAfter(':').trim()
                }
              }
              if (lines.isNotEmpty()) {
                banner = lines.take(3).joinToString(" | ").take(180)
              }
            }
            if (banner.isBlank() && probeTlsOnPort(ip, port)) {
              tlsDetected = true
              banner = "TLS/SSL listener active"
            }
          }

          val matchInput = listOf(banner, serverHeader).filter { it.isNotBlank() }.joinToString(" ")
          val possibleCves = OfflineBannerCveDatabase.matchBanner(matchInput)

          PortFinding(
            port = port,
            serviceName = PortListCatalog.serviceName(port),
            banner = banner.ifBlank { "Open TCP listener (no banner)" },
            tlsDetected = tlsDetected,
            httpServerHeader = serverHeader,
            latencyMs = latency,
            possibleCves = possibleCves,
          )
        }
      }.getOrNull()
    return connected
  }

  private fun probeTlsOnPort(ip: String, port: Int): Boolean {
    return runCatching {
      val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
      (factory.createSocket() as SSLSocket).use { ssl ->
        ssl.connect(InetSocketAddress(ip, port), 500)
        ssl.soTimeout = 700
        ssl.startHandshake()
        true
      }
    }.getOrDefault(false)
  }

  // ---------------------------------------------------------------------------
  // Tool 2: Default-Credential Checker (Strict 3-attempt cap, Basic Auth only)
  // ---------------------------------------------------------------------------
  suspend fun checkDefaultCredentials(rawTargetUrl: String): Result<DefaultCredCheckResult> =
    withContext(Dispatchers.IO) {
      val normalized = LabTargetValidator.normalizeHttpUrl(rawTargetUrl)
        ?: return@withContext Result.failure(IllegalArgumentException("INVALID_URL"))
      val uri = runCatching { URI(normalized) }.getOrNull()
        ?: return@withContext Result.failure(IllegalArgumentException("INVALID_URL"))
      val host = uri.host.orEmpty()

      val validation = validateOwnLanHost(host)
      if (validation is LanTargetValidation.Rejected) {
        return@withContext Result.failure(IllegalArgumentException(validation.reasonCode.name))
      }

      val deviceKey = "${uri.host}:${if (uri.port > 0) uri.port else 80}"
      val priorAttempts = credAttemptHistory[deviceKey] ?: 0
      if (priorAttempts >= 3) {
        return@withContext Result.failure(IllegalStateException("MAX_3_ATTEMPTS_REACHED"))
      }

      // First check whether the endpoint prompts HTTP Basic Auth (401 + WWW-Authenticate: Basic)
      var authSupported = false
      var realm = ""
      val preflightCode =
        runCatching {
          val conn =
            (URL(normalized).openConnection() as HttpURLConnection).apply {
              connectTimeout = 3500
              readTimeout = 3500
              requestMethod = "GET"
              instanceFollowRedirects = false
            }
          try {
            val code = conn.responseCode
            val wwwAuth = conn.getHeaderField("WWW-Authenticate").orEmpty()
            if (code == 401 && wwwAuth.contains("Basic", ignoreCase = true)) {
              authSupported = true
              realm = Regex("""realm="([^"]+)"""").find(wwwAuth)?.groupValues?.getOrNull(1).orEmpty()
            }
            code
          } finally {
            conn.disconnect()
          }
        }.getOrElse { err ->
          return@withContext Result.failure(err)
        }

      if (!authSupported) {
        return@withContext Result.success(
          DefaultCredCheckResult(
            targetUrl = normalized,
            attemptsExecuted = 0,
            weakDefaultFound = false,
            authSupported = false,
            realm = "",
            attempts = emptyList(),
            note = "Endpoint returned HTTP $preflightCode without HTTP Basic Auth (WWW-Authenticate: Basic). No login attempts sent.",
          )
        )
      }

      // Built-in 3-pair vendor baseline ONLY (no brute force, no custom wordlists)
      val builtInVendorDefaults =
        listOf(
          Triple("Generic Router / Lab", "admin", "admin"),
          Triple("Common DSL / Gateway", "admin", "1234"),
          Triple("Embedded Camera / AP", "admin", "password"),
        )

      val remainingBudget = (3 - priorAttempts).coerceIn(1, 3)
      val pairsToTest = builtInVendorDefaults.take(remainingBudget)
      val attempts = mutableListOf<CredCheckAttempt>()
      var foundWeak = false

      for ((vendor, user, pass) in pairsToTest) {
        credAttemptHistory[deviceKey] = (credAttemptHistory[deviceKey] ?: 0) + 1
        val token = Base64.getEncoder().encodeToString("$user:$pass".toByteArray(Charsets.UTF_8))
        val attemptResult =
          runCatching {
            val conn =
              (URL(normalized).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 3500
                requestMethod = "GET"
                instanceFollowRedirects = false
                setRequestProperty("Authorization", "Basic $token")
              }
            try {
              val code = conn.responseCode
              val ok = code in 200..299
              CredCheckAttempt(
                vendorProfile = vendor,
                username = user,
                passwordMasked = "•".repeat(pass.length),
                httpStatusCode = code,
                accepted = ok,
                detail = if (ok) "Accepted HTTP $code — CHANGE DEFAULT PASSWORD!" else "Rejected (HTTP $code)",
              )
            } finally {
              conn.disconnect()
            }
          }.getOrElse { err ->
            CredCheckAttempt(
              vendorProfile = vendor,
              username = user,
              passwordMasked = "•".repeat(pass.length),
              httpStatusCode = 0,
              accepted = false,
              detail = err.localizedMessage?.take(60) ?: "Connection failed",
            )
          }
        attempts.add(attemptResult)
        if (attemptResult.accepted) {
          foundWeak = true
          break
        }
      }

      Result.success(
        DefaultCredCheckResult(
          targetUrl = normalized,
          attemptsExecuted = attempts.size,
          weakDefaultFound = foundWeak,
          authSupported = true,
          realm = realm,
          attempts = attempts,
          note =
            if (foundWeak) "Weak default HTTP Basic credential matched within ${attempts.size} attempt(s)."
            else "None of the ${attempts.size} built-in defaults worked (session attempt cap reached/respected).",
        )
      )
    }

  fun remainingCredentialAttempts(rawUrl: String): Int {
    val norm = LabTargetValidator.normalizeHttpUrl(rawUrl) ?: return 3
    val uri = runCatching { URI(norm) }.getOrNull() ?: return 3
    val key = "${uri.host}:${if (uri.port > 0) uri.port else 80}"
    return (3 - (credAttemptHistory[key] ?: 0)).coerceIn(0, 3)
  }

  // ---------------------------------------------------------------------------
  // Tool 3: TLS / SSL Checker
  // ---------------------------------------------------------------------------
  suspend fun inspectTlsHost(rawHostInput: String, port: Int = 443): Result<TlsAuditResult> =
    withContext(Dispatchers.IO) {
      val host =
        rawHostInput.trim()
          .removePrefix("https://")
          .removePrefix("http://")
          .substringBefore("/")
          .substringBefore(":")
      if (host.isBlank()) {
        return@withContext Result.failure(IllegalArgumentException("EMPTY_HOST"))
      }

      var negotiatedProto = "-"
      var negotiatedCipher = "-"
      var hostnameOk = false
      val certDetails = mutableListOf<TlsCertDetail>()
      var errorNote: String? = null

      val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

      try {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        (factory.createSocket() as SSLSocket).use { socket ->
          val params: SSLParameters = socket.sslParameters
          params.endpointIdentificationAlgorithm = "HTTPS"
          socket.sslParameters = params
          socket.connect(InetSocketAddress(host, port), 5000)
          socket.soTimeout = 5000
          socket.startHandshake()

          val session = socket.session
          negotiatedProto = session.protocol ?: "-"
          negotiatedCipher = session.cipherSuite ?: "-"
          hostnameOk = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session)

          session.peerCertificates.filterIsInstance<X509Certificate>().forEach { cert ->
            val validNow = runCatching { cert.checkValidity(); true }.getOrDefault(false)
            val sans =
              runCatching {
                cert.subjectAlternativeNames?.mapNotNull { entry ->
                  entry.getOrNull(1)?.toString()
                }.orEmpty()
              }.getOrDefault(emptyList())
            certDetails.add(
              TlsCertDetail(
                subject = cert.subjectX500Principal.name.take(120),
                issuer = cert.issuerX500Principal.name.take(120),
                notBefore = dateFmt.format(cert.notBefore),
                notAfter = dateFmt.format(cert.notAfter),
                expiredOrNotYetValid = !validNow,
                sans = sans.take(12),
                sha256Fingerprint = PinSecurityHelper.sha256Hex(cert.encoded).chunked(2).take(16).joinToString(":") + "…",
                keyAlgorithm = cert.publicKey.algorithm,
              )
            )
          }
        }
      } catch (e: Exception) {
        errorNote = e.localizedMessage?.take(120) ?: "TLS handshake failed"
      }

      val protocolsToProbe = listOf("TLSv1.3", "TLSv1.2", "TLSv1.1", "TLSv1")
      val matrix =
        protocolsToProbe.map { proto ->
          val supported = probeSpecificTlsProtocol(host, port, proto)
          TlsProtocolSupport(
            protocolName = proto,
            supported = supported,
            legacyWarning = supported && (proto == "TLSv1.1" || proto == "TLSv1"),
          )
        }

      val anyExpired = certDetails.any { it.expiredOrNotYetValid }
      val legacyAccepted = matrix.any { it.legacyWarning }
      val reachable = certDetails.isNotEmpty() || matrix.any { it.supported }

      val risk =
        when {
          !reachable || !hostnameOk || anyExpired -> RiskLevel.HIGH
          legacyAccepted -> RiskLevel.MEDIUM
          else -> RiskLevel.LOW
        }

      Result.success(
        TlsAuditResult(
          host = host,
          port = port,
          reachable = reachable,
          negotiatedProtocol = negotiatedProto,
          negotiatedCipher = negotiatedCipher,
          hostnameVerified = hostnameOk,
          protocolMatrix = matrix,
          certificates = certDetails,
          riskLevel = risk,
          honestAndroid10Note =
            "Tested via Android 10 (API 29) Conscrypt TLS stack. Weak legacy protocols (SSLv3/export ciphers) disabled in OS cannot be negotiated here.",
          errorNote = errorNote,
        )
      )
    }

  private fun probeSpecificTlsProtocol(host: String, port: Int, protocol: String): Boolean {
    return runCatching {
      val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
      (factory.createSocket() as SSLSocket).use { ssl ->
        if (protocol !in ssl.supportedProtocols) return false
        ssl.enabledProtocols = arrayOf(protocol)
        val params = ssl.sslParameters
        params.endpointIdentificationAlgorithm = "HTTPS"
        ssl.sslParameters = params
        ssl.connect(InetSocketAddress(host, port), 3000)
        ssl.soTimeout = 3000
        ssl.startHandshake()
        true
      }
    }.getOrDefault(false)
  }
}

package com.example.data.lab

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.OpenableColumns
import com.example.data.security.GuardEventsStore
import com.example.domain.analyzer.ApkStaticPatternScanner
import com.example.domain.analyzer.ArpAndCellAnalyzer
import com.example.domain.analyzer.PermissionRiskClassifier
import com.example.domain.analyzer.SubnetHelper
import com.example.domain.analyzer.WifiSignalAnalyzer
import com.example.domain.model.DeepApkReport
import com.example.domain.model.EncryptionType
import com.example.domain.model.ExportedComponentItem
import com.example.domain.model.InstalledAppSummary
import com.example.domain.model.LabArpEntry
import com.example.domain.model.LabWifiApItem
import com.example.domain.model.LabWifiScanResult
import com.example.domain.model.NetRouteToolResult
import com.example.domain.model.OwnDeviceSocketEntry
import com.example.domain.model.PingHostResult
import com.example.domain.model.RiskLevel
import com.example.domain.model.RogueDhcpArpReport
import com.example.domain.model.TracerouteHop
import com.example.util.PinSecurityHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Engines for Security Lab Tools #7, #8, #9, and #10:
 * 7. Deep Static APK Analyzer (installed app OR picked .apk URI)
 * 8. Wi-Fi Analyzer (bands, channels, WPS detection, Android 10 scan throttle awareness)
 * 9. Ping, Traceroute (/system/bin/ping -t TTL), and Own-Device Connections
 * 10. Rogue DHCP / ARP Integrity Check
 */
@Singleton
class DeviceApkRouteLabEngine
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val connectivityManager: ConnectivityManager,
  private val wifiManager: WifiManager,
  private val guardEventsStore: GuardEventsStore,
) {

  private var recentScanTimestampsMs = mutableListOf<Long>()

  // ---------------------------------------------------------------------------
  // Tool 7: Deep Static APK Analyzer (Installed App OR Picked APK)
  // ---------------------------------------------------------------------------
  suspend fun listInstalledApps(): List<InstalledAppSummary> =
    withContext(Dispatchers.IO) {
      val pm = context.packageManager
      val packages =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.getInstalledPackages(0)
        }
      packages
        .mapNotNull { pkg ->
          val ai = pkg.applicationInfo ?: return@mapNotNull null
          val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
          val name = ai.loadLabel(pm).toString().ifBlank { pkg.packageName }
          InstalledAppSummary(
            packageName = pkg.packageName,
            appName = name,
            versionName = pkg.versionName ?: "-",
            sourceDir = ai.sourceDir.orEmpty(),
            isSystemApp = isSys,
          )
        }
        .sortedWith(compareBy<InstalledAppSummary> { it.isSystemApp }.thenBy { it.appName.lowercase() })
    }

  suspend fun analyzeInstalledPackage(packageName: String): Result<DeepApkReport> =
    withContext(Dispatchers.IO) {
      runCatching {
        val pm = context.packageManager
        val flags =
          PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.GET_SIGNING_CERTIFICATES
        val pkgInfo =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
          } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
          }
        val sourceFile = pkgInfo.applicationInfo?.sourceDir?.let { File(it) }?.takeIf { it.exists() && it.canRead() }
        buildDeepApkReport(
          sourceLabel = "Installed: $packageName",
          pkgInfo = pkgInfo,
          apkFile = sourceFile,
        )
      }
    }

  suspend fun analyzePickedApkUri(uri: Uri): Result<DeepApkReport> =
    withContext(Dispatchers.IO) {
      val tempFile = File(context.cacheDir, "lab_apk_${System.currentTimeMillis()}.apk")
      try {
        val displayName = queryDisplayName(uri)
        context.contentResolver.openInputStream(uri)?.use { input ->
          FileOutputStream(tempFile).use { out -> input.copyTo(out) }
        } ?: error("Cannot read selected APK URI")

        val pm = context.packageManager
        val flags =
          PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.GET_SIGNING_CERTIFICATES
        val pkgInfo =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(tempFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
          } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(tempFile.absolutePath, flags)
          } ?: error("Invalid Android APK archive")

        pkgInfo.applicationInfo?.apply {
          sourceDir = tempFile.absolutePath
          publicSourceDir = tempFile.absolutePath
        }

        Result.success(
          buildDeepApkReport(
            sourceLabel = displayName,
            pkgInfo = pkgInfo,
            apkFile = tempFile,
          )
        )
      } catch (e: Exception) {
        Result.failure(e)
      } finally {
        tempFile.delete()
      }
    }

  private fun buildDeepApkReport(
    sourceLabel: String,
    pkgInfo: PackageInfo,
    apkFile: File?,
  ): DeepApkReport {
    val pm = context.packageManager
    val appInfo = pkgInfo.applicationInfo
    val appName = appInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkgInfo.packageName
    val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo?.minSdkVersion ?: 0 else 0
    val targetSdk = appInfo?.targetSdkVersion ?: 0
    val debuggable = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val allowBackup = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
    val cleartext = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0

    val signerHashes = mutableListOf<String>()
    var signerSubject = "Unknown"
    val signingInfo = pkgInfo.signingInfo
    val certs = signingInfo?.apkContentsSigners ?: signingInfo?.signingCertificateHistory
    val cf = CertificateFactory.getInstance("X.509")
    certs?.forEach { sig ->
      val bytes = sig.toByteArray()
      signerHashes.add(PinSecurityHelper.sha256Hex(bytes))
      runCatching {
        val x509 = cf.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
        signerSubject = x509.subjectX500Principal.name.take(90)
      }
    }

    val permList = pkgInfo.requestedPermissions?.toList().orEmpty()
    val permFindings = permList.map { PermissionRiskClassifier.classify(it) }
      .sortedByDescending { it.riskLevel.ordinal }
    val combos = ApkStaticPatternScanner.detectDangerousPermissionCombos(permList)

    val exported = mutableListOf<ExportedComponentItem>()
    fun collectComponents(type: String, items: Array<out ComponentInfo>?) {
      items?.forEach { c ->
        val perm = when (c) {
          is android.content.pm.ActivityInfo -> c.permission.orEmpty()
          is android.content.pm.ServiceInfo -> c.permission.orEmpty()
          is android.content.pm.ProviderInfo -> (c.readPermission ?: c.writePermission).orEmpty()
          else -> ""
        }
        if (c.exported) {
          exported.add(
            ExportedComponentItem(
              componentType = type,
              className = c.name.removePrefix(pkgInfo.packageName),
              permissionRequired = perm,
              unprotectedExport = perm.isBlank(),
            )
          )
        }
      }
    }
    collectComponents("Activity", pkgInfo.activities)
    collectComponents("Service", pkgInfo.services)
    collectComponents("Receiver", pkgInfo.receivers)
    collectComponents("Provider", pkgInfo.providers)

    val trackers = linkedSetOf<String>()
    val urls = linkedSetOf<String>()
    var sha256 = "-"
    var dexNote = ""

    if (apkFile != null && apkFile.exists() && apkFile.canRead()) {
      sha256 = computeFileSha256(apkFile)
      runCatching {
        ZipFile(apkFile).use { zip ->
          val entries = zip.entries()
          var dexCount = 0
          while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.name.endsWith(".dex") && dexCount < 6) {
              dexCount++
              zip.getInputStream(entry).use { stream ->
                val buf = ByteArray(512 * 1024)
                var totalRead = 0L
                while (totalRead < 6L * 1024 * 1024) {
                  val read = stream.read(buf)
                  if (read <= 0) break
                  totalRead += read
                  val printable = extractPrintableAscii(buf, read)
                  ApkStaticPatternScanner.scanTextChunk(printable, trackers, urls)
                }
              }
            }
          }
          dexNote = "Scanned $dexCount DEX bytecode file(s) locally."
        }
      }.onFailure { err ->
        dexNote = "DEX scan limited: ${err.localizedMessage?.take(60)}"
      }
    } else {
      dexNote = "APK archive file not readable by sandbox; manifest/package metadata shown."
    }

    val highPerms = permFindings.count { it.riskLevel == RiskLevel.HIGH }
    val unprotectedExports = exported.count { it.unprotectedExport }
    val risk =
      when {
        debuggable || combos.isNotEmpty() || highPerms >= 3 -> RiskLevel.HIGH
        cleartext || allowBackup || unprotectedExports >= 3 || trackers.size >= 3 -> RiskLevel.MEDIUM
        else -> RiskLevel.LOW
      }

    return DeepApkReport(
      sourceLabel = sourceLabel,
      packageName = pkgInfo.packageName,
      appName = appName,
      versionName = pkgInfo.versionName ?: "-",
      minSdk = minSdk,
      targetSdk = targetSdk,
      debuggable = debuggable,
      allowBackup = allowBackup,
      cleartextTraffic = cleartext,
      sha256 = sha256,
      signerSubject = signerSubject,
      signerSha256 = signerHashes,
      permissions = permFindings,
      riskyCombinations = combos,
      exportedComponents = exported.take(40),
      detectedTrackers = trackers.toList(),
      extractedUrls = urls.toList(),
      riskLevel = risk,
      dexScanNote = dexNote,
    )
  }

  private fun extractPrintableAscii(buf: ByteArray, len: Int): String {
    val sb = StringBuilder(len)
    for (i in 0 until len) {
      val b = buf[i].toInt() and 0xFF
      sb.append(if (b in 32..126) b.toChar() else ' ')
    }
    return sb.toString()
  }

  private fun computeFileSha256(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buf = ByteArray(64 * 1024)
      while (true) {
        val r = input.read(buf)
        if (r <= 0) break
        md.update(buf, 0, r)
      }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
  }

  private fun queryDisplayName(uri: Uri): String {
    return runCatching {
      context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (c.moveToFirst() && idx >= 0) c.getString(idx) else null
      }
    }.getOrNull() ?: "selected.apk"
  }

  // ---------------------------------------------------------------------------
  // Tool 8: Wi-Fi Analyzer (Channels, Bands, WPS, Weak Encryption, Throttle Notice)
  // ---------------------------------------------------------------------------
  @SuppressLint("MissingPermission")
  fun scanWifiEnvironment(): LabWifiScanResult {
    val enabled = runCatching { wifiManager.isWifiEnabled }.getOrDefault(false)
    val now = System.currentTimeMillis()
    recentScanTimestampsMs.removeAll { now - it > 120_000L }

    @Suppress("DEPRECATION")
    val accepted = if (enabled) runCatching { wifiManager.startScan() }.getOrDefault(false) else false
    if (accepted) {
      recentScanTimestampsMs.add(now)
    }

    val throttled = enabled && (!accepted || recentScanTimestampsMs.size >= 4)
    val oldest = recentScanTimestampsMs.firstOrNull()
    val waitSec =
      if (throttled && oldest != null) ((120_000L - (now - oldest)) / 1000L).toInt().coerceIn(0, 120)
      else 0

    val results = runCatching { wifiManager.scanResults }.getOrNull().orEmpty()
    val aps =
      results
        .map { sr ->
          val ssid =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              sr.wifiSsid?.toString()?.removeSurrounding("\"") ?: ""
            } else {
              @Suppress("DEPRECATION")
              sr.SSID ?: ""
            }
          val caps = sr.capabilities.orEmpty()
          val secTypes =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) sr.securityTypes.toList()
            else emptyList()
          val enc = WifiSignalAnalyzer.parseEncryption(caps, secTypes)
          val hasWps = caps.contains("WPS", ignoreCase = true)
          val band =
            when {
              sr.frequency >= 5925 -> "6 GHz"
              sr.frequency >= 4900 -> "5 GHz"
              else -> "2.4 GHz"
            }
          val weakFlags =
            buildList {
              if (enc == EncryptionType.OPEN) add("OPEN_NO_ENCRYPTION")
              if (enc == EncryptionType.WEP) add("WEP_BROKEN")
              if (enc == EncryptionType.WPA) add("WPA_LEGACY")
              if (hasWps) add("WPS_ENABLED")
            }
          val risk =
            when {
              enc == EncryptionType.OPEN || enc == EncryptionType.WEP -> RiskLevel.HIGH
              enc == EncryptionType.WPA || hasWps -> RiskLevel.MEDIUM
              else -> RiskLevel.LOW
            }
          LabWifiApItem(
            ssid = ssid.ifBlank { "<Hidden SSID>" },
            bssid = sr.BSSID ?: "00:00:00:00:00:00",
            frequencyMhz = sr.frequency,
            channel = WifiSignalAnalyzer.frequencyToChannel(sr.frequency),
            bandLabel = band,
            rssiDbm = sr.level,
            signalPercent = WifiSignalAnalyzer.signalQualityPercent(sr.level),
            encryption = enc,
            hasWps = hasWps,
            capabilitiesRaw = caps,
            weakFlags = weakFlags,
            riskLevel = risk,
          )
        }
        .sortedByDescending { it.rssiDbm }

    return LabWifiScanResult(
      wifiEnabled = enabled,
      scanRequestedAccepted = accepted,
      throttledByOs = throttled,
      remainingThrottleSec = waitSec,
      accessPoints = aps,
      scannedAtMs = now,
    )
  }

  // ---------------------------------------------------------------------------
  // Tool 9: Ping, Traceroute & Own-Device Connections
  // ---------------------------------------------------------------------------
  suspend fun runPingAndTraceroute(
    rawHost: String,
    runTraceroute: Boolean,
  ): Result<NetRouteToolResult> =
    withContext(Dispatchers.IO) {
      val cleanHost =
        rawHost.trim()
          .removePrefix("https://")
          .removePrefix("http://")
          .substringBefore("/")
          .substringBefore(":")
      if (cleanHost.isBlank() || cleanHost.any { it.isWhitespace() || it in ";|&$`" }) {
        return@withContext Result.failure(IllegalArgumentException("INVALID_HOST"))
      }

      val resolvedIp = runCatching { InetAddress.getByName(cleanHost).hostAddress.orEmpty() }.getOrDefault("")
      val pingResult = executePing(cleanHost, resolvedIp)
      val hops = if (runTraceroute) executeTraceroute(cleanHost) else emptyList()
      val (ifaceSummary, sockets, socketsNote) = readOwnDeviceConnections()

      Result.success(
        NetRouteToolResult(
          pingResult = pingResult,
          tracerouteHops = hops,
          activeInterfaceSummary = ifaceSummary,
          ownSockets = sockets,
          ownSocketsNote = socketsNote,
        )
      )
    }

  fun loadOwnDeviceConnectionsSnapshot(): NetRouteToolResult {
    val (ifaceSummary, sockets, socketsNote) = readOwnDeviceConnections()
    return NetRouteToolResult(
      activeInterfaceSummary = ifaceSummary,
      ownSockets = sockets,
      ownSocketsNote = socketsNote,
    )
  }

  private fun executePing(host: String, resolvedIp: String): PingHostResult {
    val rawLines = mutableListOf<String>()
    var sent = 3
    var received = 0
    var avgMs: Double? = null
    runCatching {
      val proc = ProcessBuilder("/system/bin/ping", "-c", "3", "-W", "2", host)
        .redirectErrorStream(true)
        .start()
      proc.inputStream.bufferedReader().useLines { lines ->
        lines.forEach { rawLines.add(it) }
      }
      proc.waitFor()
      val full = rawLines.joinToString("\n")
      Regex("""(\d+)\s+packets transmitted,\s+(\d+)\s+received""").find(full)?.let { m ->
        sent = m.groupValues[1].toIntOrNull() ?: 3
        received = m.groupValues[2].toIntOrNull() ?: 0
      }
      Regex("""rtt\s+min/avg/max(?:/mdev)?\s*=\s*[\d.]+/([\d.]+)/""").find(full)?.let { m ->
        avgMs = m.groupValues[1].toDoubleOrNull()
      }
    }
    if (received == 0 && rawLines.isEmpty()) {
      val t0 = System.currentTimeMillis()
      val reachable = runCatching { InetAddress.getByName(host).isReachable(1500) }.getOrDefault(false)
      if (reachable) {
        received = 1
        sent = 1
        avgMs = (System.currentTimeMillis() - t0).toDouble()
      }
    }
    return PingHostResult(
      host = host,
      resolvedIp = resolvedIp,
      packetsSent = sent,
      packetsReceived = received,
      avgRttMs = avgMs,
      rawOutput = rawLines.take(12).joinToString("\n"),
      reachable = received > 0,
    )
  }

  private fun executeTraceroute(host: String): List<TracerouteHop> {
    val hops = mutableListOf<TracerouteHop>()
    var consecutiveTimeouts = 0
    for (ttl in 1..20) {
      var hopIp = "*"
      var rttText = "*"
      var reachedTarget = false
      runCatching {
        val proc = ProcessBuilder("/system/bin/ping", "-t", ttl.toString(), "-c", "1", "-W", "1", host)
          .redirectErrorStream(true)
          .start()
        val output = proc.inputStream.bufferedReader().readText()
        proc.waitFor()

        val fromMatch = Regex("""From\s+([^\s:()]+)(?:\s+\(([^)]+)\))?""").find(output)
        val bytesFromMatch = Regex("""bytes from\s+([^\s:()]+)(?:\s+\(([^)]+)\))?.*time=([\d.]+\s*ms)""").find(output)
        if (bytesFromMatch != null) {
          hopIp = bytesFromMatch.groupValues[2].ifBlank { bytesFromMatch.groupValues[1] }
          rttText = bytesFromMatch.groupValues[3]
          reachedTarget = true
        } else if (fromMatch != null) {
          hopIp = fromMatch.groupValues[2].ifBlank { fromMatch.groupValues[1] }
          rttText = Regex("""time=([\d.]+\s*ms)""").find(output)?.groupValues?.getOrNull(1) ?: "<2 ms"
        }
      }
      val timedOut = hopIp == "*"
      if (timedOut) consecutiveTimeouts++ else consecutiveTimeouts = 0
      hops.add(TracerouteHop(hopNumber = ttl, hopIp = hopIp, rttMs = rttText, timedOut = timedOut))
      if (reachedTarget || consecutiveTimeouts >= 4) break
    }
    return hops
  }

  private fun readOwnDeviceConnections(): Triple<String, List<OwnDeviceSocketEntry>, String> {
    val active = connectivityManager.activeNetwork
    val caps = active?.let { connectivityManager.getNetworkCapabilities(it) }
    val lp = active?.let { connectivityManager.getLinkProperties(it) }
    val transport =
      when {
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Cellular"
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true -> "VPN"
        else -> "Other / Offline"
      }
    val ifaceName = lp?.interfaceName ?: "-"
    val dns = lp?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString().orEmpty().ifBlank { "-" }
    val summary = "$transport • iface=$ifaceName • DNS=$dns"

    val entries = mutableListOf<OwnDeviceSocketEntry>()
    val pm = context.packageManager

    fun parseProcNet(path: String, proto: String) {
      val f = File(path)
      if (!f.exists() || !f.canRead()) return
      f.readLines().drop(1).take(60).forEach { line ->
        val cols = line.trim().split(Regex("\\s+"))
        if (cols.size >= 8) {
          val local = decodeHexIpPort(cols[1])
          val remote = decodeHexIpPort(cols[2])
          val state = tcpStateName(cols[3])
          val uid = cols[7].toIntOrNull() ?: -1
          val appLabel =
            if (uid > 0) {
              runCatching {
                val pkg = pm.getPackagesForUid(uid)?.firstOrNull() ?: "uid:$uid"
                val ai = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(ai).toString()
              }.getOrDefault("uid:$uid")
            } else "kernel"
          entries.add(OwnDeviceSocketEntry(proto, local, remote, state, uid, appLabel))
        }
      }
    }

    runCatching {
      parseProcNet("/proc/net/tcp", "TCP")
      parseProcNet("/proc/net/udp", "UDP")
    }

    val note =
      if (entries.isEmpty()) {
        "Android 10 SELinux hides /proc/net/tcp for non-root apps on this ROM. Start GunzRadar DNS Shield (VPN) to observe live per-app DNS queries on this phone."
      } else {
        "Showing ${entries.size} socket entries visible to this phone (no other LAN devices)."
      }
    return Triple(summary, entries, note)
  }

  private fun decodeHexIpPort(token: String): String {
    val parts = token.split(':')
    if (parts.size != 2 || parts[0].length != 8) return token
    return runCatching {
      val hex = parts[0]
      val b4 = hex.substring(0, 2).toInt(16)
      val b3 = hex.substring(2, 4).toInt(16)
      val b2 = hex.substring(4, 6).toInt(16)
      val b1 = hex.substring(6, 8).toInt(16)
      val port = parts[1].toInt(16)
      "$b1.$b2.$b3.$b4:$port"
    }.getOrDefault(token)
  }

  private fun tcpStateName(hex: String): String =
    when (hex.uppercase()) {
      "01" -> "ESTABLISHED"
      "02" -> "SYN_SENT"
      "03" -> "SYN_RECV"
      "06" -> "TIME_WAIT"
      "0A" -> "LISTEN"
      else -> hex
    }

  // ---------------------------------------------------------------------------
  // Tool 10: Rogue DHCP / ARP Integrity Check
  // ---------------------------------------------------------------------------
  @SuppressLint("MissingPermission")
  suspend fun runRogueDhcpAndArpCheck(): RogueDhcpArpReport =
    withContext(Dispatchers.IO) {
      val active = connectivityManager.activeNetwork
      val caps = active?.let { connectivityManager.getNetworkCapabilities(it) }
      val lp = active?.let { connectivityManager.getLinkProperties(it) }
      val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

      if (!onWifi || lp == null) {
        return@withContext RogueDhcpArpReport(
          connectedToWifi = false,
          ssid = "",
          localIp = "",
          gatewayIp = "",
          dhcpServerIp = "",
          dnsServers = emptyList(),
          leaseDurationSec = 0,
          gatewayMac = "",
          arpEntries = emptyList(),
          duplicateMacWarnings = emptyList(),
          baselineWarnings = emptyList(),
          riskLevel = RiskLevel.LOW,
          honestAndroid10Note =
            "Android 10 without root cannot sniff raw broadcast DHCP OFFER packets (UDP 67/68). Connect to Wi-Fi to compare DHCP lease, LinkProperties, and /proc/net/arp.",
        )
      }

      val info: WifiInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          (caps.transportInfo as? WifiInfo) ?: runCatching { @Suppress("DEPRECATION") wifiManager.connectionInfo }.getOrNull()
        } else {
          @Suppress("DEPRECATION")
          runCatching { wifiManager.connectionInfo }.getOrNull()
        }
      val ssid = info?.ssid?.removeSurrounding("\"")?.takeUnless { it.isBlank() || it == "<unknown ssid>" } ?: "Wi-Fi"

      @Suppress("DEPRECATION")
      val dhcp = wifiManager.dhcpInfo
      @Suppress("DEPRECATION")
      val dhcpServerIp = SubnetHelper.intIpToString(dhcp?.serverAddress ?: 0)
      @Suppress("DEPRECATION")
      val dhcpGateway = SubnetHelper.intIpToString(dhcp?.gateway ?: 0)
      @Suppress("DEPRECATION")
      val leaseSec = dhcp?.leaseDuration ?: 0

      val localIp =
        lp.linkAddresses.map { it.address }.filterIsInstance<Inet4Address>().firstOrNull { !it.isLoopbackAddress }?.hostAddress
          ?: SubnetHelper.intIpToString(dhcp?.ipAddress ?: 0)

      val routeGateway =
        lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress.orEmpty()
      val gatewayIp = routeGateway.ifBlank { dhcpGateway }
      val dnsServers = lp.dnsServers.mapNotNull { it.hostAddress }.distinct()

      val rawArp = runCatching {
        val f = File("/proc/net/arp")
        if (f.exists() && f.canRead()) f.readLines() else emptyList()
      }.getOrDefault(emptyList())
      val parsedArp = ArpAndCellAnalyzer.parseArpLines(rawArp)
      val arpIfaces =
        rawArp.drop(1).mapNotNull { line ->
          val cols = line.trim().split(Regex("\\s+"))
          val ip = cols.getOrNull(0) ?: return@mapNotNull null
          val iface = cols.getOrNull(5) ?: "wlan0"
          ip to iface
        }.toMap()
      val arpList = parsedArp.map { LabArpEntry(ip = it.ip, mac = it.mac, iface = arpIfaces[it.ip] ?: "wlan0") }
      val gwMac = parsedArp.firstOrNull { it.ip == gatewayIp }?.mac.orEmpty()

      val dupWarnings = mutableListOf<String>()
      val (dupFound, dupDetail) = ArpAndCellAnalyzer.findDuplicateMacs(parsedArp)
      if (dupFound) dupWarnings.add(dupDetail)
      if (dhcpServerIp.isNotBlank() && gatewayIp.isNotBlank() && dhcpServerIp != gatewayIp) {
        dupWarnings.add("DHCP Server ($dhcpServerIp) differs from Default Gateway ($gatewayIp) — verify if intentional relay/Pi-hole.")
      }

      val baseline = guardEventsStore.routerBaselines.value[ssid]
      val baseWarnings =
        ArpAndCellAnalyzer.compareWithBaseline(
          baseline = baseline,
          gatewayIp = gatewayIp,
          gatewayMac = gwMac,
          dnsServers = dnsServers,
        )

      val risk =
        when {
          dupFound || baseWarnings.isNotEmpty() -> RiskLevel.HIGH
          dupWarnings.isNotEmpty() || dnsServers.isEmpty() -> RiskLevel.MEDIUM
          else -> RiskLevel.LOW
        }

      RogueDhcpArpReport(
        connectedToWifi = true,
        ssid = ssid,
        localIp = localIp,
        gatewayIp = gatewayIp,
        dhcpServerIp = dhcpServerIp,
        dnsServers = dnsServers,
        leaseDurationSec = leaseSec,
        gatewayMac = gwMac,
        arpEntries = arpList,
        duplicateMacWarnings = dupWarnings,
        baselineWarnings = baseWarnings,
        riskLevel = risk,
        honestAndroid10Note =
          "Non-root Android 10 cannot capture raw UDP 67/68 DHCP broadcast packets from rogue servers. This check audits active DHCP lease info, LinkProperties routes/DNS, /proc/net/arp MAC consistency, and saved Router Guard baselines.",
      )
    }
}

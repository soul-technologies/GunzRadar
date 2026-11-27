package com.example.data.scanner

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityManager
import com.example.data.security.GuardEventsStore
import com.example.domain.analyzer.ArpAndCellAnalyzer
import com.example.domain.analyzer.SubnetHelper
import com.example.domain.model.AccessibilityAuditItem
import com.example.domain.model.AppPrivacyAuditItem
import com.example.domain.model.CellTowerSnapshot
import com.example.domain.model.CertMitmReport
import com.example.domain.model.HostCertCheck
import com.example.domain.model.MacPrivacyState
import com.example.domain.model.MacRandomizationStatus
import com.example.domain.model.RiskLevel
import com.example.domain.model.RouterGuardReport
import com.example.util.PinSecurityHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Provides device-level and network-level defensive audits for Android 10 (API 29)+ without root:
 * - Accessibility Services audit
 * - Per-app Privacy Permissions audit (Camera, Mic, Location, Contacts)
 * - Router Guard (Gateway, MAC/ARP consistency, DNS hijack probe, baseline diff)
 * - Cell Tower indicative monitoring
 * - HTTPS Certificate / MITM & User CA checker
 * - MAC Randomization helper
 */
@Singleton
class DeviceAndNetworkAuditEngines
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val connectivityManager: ConnectivityManager,
  private val wifiManager: WifiManager,
  private val telephonyManager: TelephonyManager?,
  private val accessibilityManager: AccessibilityManager?,
  private val guardEventsStore: GuardEventsStore,
) {

  // ---------------------------------------------------------------------------
  // 7. Accessibility Services Audit
  // ---------------------------------------------------------------------------
  suspend fun auditAccessibilityServices(): List<AccessibilityAuditItem> =
    withContext(Dispatchers.IO) {
      val pm = context.packageManager
      val enabled =
        accessibilityManager?.getEnabledAccessibilityServiceList(
          AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        ).orEmpty()

      enabled.map { info ->
        val resolveInfo = info.resolveInfo
        val svcInfo = resolveInfo?.serviceInfo
        val pkgName = svcInfo?.packageName ?: info.id.substringBefore('/')
        val appInfo = svcInfo?.applicationInfo
        val isSystem =
          appInfo != null && ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
        val label =
          resolveInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkgName

        val flags = info.capabilities
        val canWindow =
          (flags and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT) != 0
        val canGesture =
          (flags and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) != 0
        val canKeys =
          (flags and AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS) != 0

        val risk =
          when {
            !isSystem && (canWindow || canGesture || canKeys) -> RiskLevel.HIGH
            canWindow || canGesture -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
          }

        val capabilitiesText =
          buildList {
            if (canWindow) add("Screen content")
            if (canGesture) add("Touch gestures")
            if (canKeys) add("Key events")
            if (isEmpty()) add("Basic feedback")
          }.joinToString(", ")

        AccessibilityAuditItem(
          serviceId = info.id,
          packageName = pkgName,
          label = label,
          canRetrieveWindowContent = canWindow,
          canPerformGestures = canGesture,
          canFilterKeyEvents = canKeys,
          isSystemApp = isSystem,
          riskLevel = risk,
          reasonSummary =
            if (isSystem) "System service ($capabilitiesText)"
            else "Third-party service ($capabilitiesText)",
        )
      }
    }

  // ---------------------------------------------------------------------------
  // 20. Per-App Privacy Permissions Audit
  // ---------------------------------------------------------------------------
  suspend fun auditInstalledAppsPrivacy(includeSystemApps: Boolean = false): List<AppPrivacyAuditItem> =
    withContext(Dispatchers.IO) {
      val pm = context.packageManager
      val flags = PackageManager.GET_PERMISSIONS
      val packages: List<PackageInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
          @Suppress("DEPRECATION")
          pm.getInstalledPackages(flags)
        }

      packages
        .mapNotNull { pkg ->
          val appInfo = pkg.applicationInfo ?: return@mapNotNull null
          val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
          if (!includeSystemApps && isSystem) return@mapNotNull null

          val req = pkg.requestedPermissions ?: return@mapNotNull null
          val reqFlags = pkg.requestedPermissionsFlags ?: IntArray(req.size)

          fun permState(vararg names: String): Pair<Boolean, Boolean> {
            var requested = false
            var granted = false
            req.forEachIndexed { idx, p ->
              if (p in names) {
                requested = true
                if (idx < reqFlags.size &&
                  (reqFlags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                ) {
                  granted = true
                }
              }
            }
            return requested to granted
          }

          val (hasCam, camGranted) = permState(Manifest.permission.CAMERA)
          val (hasMic, micGranted) = permState(Manifest.permission.RECORD_AUDIO)
          val (hasLoc, locGranted) =
            permState(
              Manifest.permission.ACCESS_FINE_LOCATION,
              Manifest.permission.ACCESS_COARSE_LOCATION,
              "android.permission.ACCESS_BACKGROUND_LOCATION",
            )
          val (hasContacts, contactsGranted) =
            permState(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)

          if (!hasCam && !hasMic && !hasLoc && !hasContacts) return@mapNotNull null

          val grantedCount = listOf(camGranted, micGranted, locGranted, contactsGranted).count { it }
          val risk =
            when {
              grantedCount >= 3 || (camGranted && micGranted) -> RiskLevel.HIGH
              grantedCount >= 1 -> RiskLevel.MEDIUM
              else -> RiskLevel.LOW
            }

          val label = appInfo.loadLabel(pm).toString().ifBlank { pkg.packageName }
          AppPrivacyAuditItem(
            packageName = pkg.packageName,
            appName = label,
            isSystemApp = isSystem,
            hasCamera = hasCam,
            cameraGranted = camGranted,
            hasMic = hasMic,
            micGranted = micGranted,
            hasLocation = hasLoc,
            locationGranted = locGranted,
            hasContacts = hasContacts,
            contactsGranted = contactsGranted,
            riskLevel = risk,
          )
        }
        .sortedWith(compareByDescending<AppPrivacyAuditItem> { it.riskLevel.ordinal }.thenBy { it.appName })
    }

  // ---------------------------------------------------------------------------
  // 12. Router Guard (Gateway, MAC/ARP, DNS Hijack Probe, Baseline Diff)
  // ---------------------------------------------------------------------------
  @SuppressLint("MissingPermission")
  suspend fun runRouterGuard(): RouterGuardReport =
    withContext(Dispatchers.IO) {
      val activeNetwork = connectivityManager.activeNetwork
      val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
      val linkProps = activeNetwork?.let { connectivityManager.getLinkProperties(it) }
      val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

      if (!onWifi || linkProps == null) {
        return@withContext RouterGuardReport(
          connectedToWifi = false,
          ssid = "",
          gatewayIp = "",
          gatewayMac = "",
          dnsServers = emptyList(),
          arpEntriesCount = 0,
          duplicateMacDetected = false,
          duplicateMacDetail = "",
          dnsHijackSuspected = false,
          dnsHijackDetail = "",
          baselineExists = false,
          changedFromBaseline = false,
          changeWarnings = emptyList(),
          riskLevel = RiskLevel.LOW,
        )
      }

      val ssid = resolveCurrentSsid(caps)
      val gatewayIp =
        linkProps.routes
          .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
          ?.gateway
          ?.hostAddress
          ?: run {
            @Suppress("DEPRECATION")
            SubnetHelper.intIpToString(wifiManager.dhcpInfo?.gateway ?: 0)
          }

      val dnsServers = linkProps.dnsServers.mapNotNull { it.hostAddress }.distinct()
      val arpLines = runCatching {
        val f = File("/proc/net/arp")
        if (f.exists() && f.canRead()) f.readLines() else emptyList()
      }.getOrDefault(emptyList())
      val arpRows = ArpAndCellAnalyzer.parseArpLines(arpLines)
      val gatewayMac =
        arpRows.firstOrNull { it.ip == gatewayIp }?.mac.orEmpty()
      val (dupMac, dupDetail) = ArpAndCellAnalyzer.findDuplicateMacs(arpRows)

      // NXDOMAIN probe: a non-existent domain under .invalid must fail DNS resolution
      val (hijackSuspected, hijackDetail) = probeDnsNxdomainHijack()

      val baseline = guardEventsStore.routerBaselines.value[ssid]
      val changeWarnings =
        ArpAndCellAnalyzer.compareWithBaseline(
          baseline = baseline,
          gatewayIp = gatewayIp,
          gatewayMac = gatewayMac,
          dnsServers = dnsServers,
        )

      val risk =
        when {
          dupMac || hijackSuspected || changeWarnings.isNotEmpty() -> RiskLevel.HIGH
          dnsServers.isEmpty() -> RiskLevel.MEDIUM
          else -> RiskLevel.LOW
        }

      RouterGuardReport(
        connectedToWifi = true,
        ssid = ssid,
        gatewayIp = gatewayIp,
        gatewayMac = gatewayMac,
        dnsServers = dnsServers,
        arpEntriesCount = arpRows.size,
        duplicateMacDetected = dupMac,
        duplicateMacDetail = dupDetail,
        dnsHijackSuspected = hijackSuspected,
        dnsHijackDetail = hijackDetail,
        baselineExists = baseline != null,
        changedFromBaseline = changeWarnings.isNotEmpty(),
        changeWarnings = changeWarnings,
        riskLevel = risk,
      )
    }

  private fun probeDnsNxdomainHijack(): Pair<Boolean, String> {
    val probeHost = "gunzradar-nxcheck-${UUID.randomUUID().toString().take(8)}.invalid"
    return try {
      val addresses = InetAddress.getAllByName(probeHost)
      if (addresses.isNotEmpty()) {
        true to "Non-existent probe resolved to ${addresses.first().hostAddress} (wildcard/hijack DNS)"
      } else {
        false to "Clean NXDOMAIN handling"
      }
    } catch (_: Exception) {
      false to "Clean NXDOMAIN response (no wildcard DNS redirect)"
    }
  }

  // ---------------------------------------------------------------------------
  // 13. Cell Tower Indicative Monitor
  // ---------------------------------------------------------------------------
  @SuppressLint("MissingPermission")
  suspend fun sampleCellTower(): Result<CellTowerSnapshot> =
    withContext(Dispatchers.IO) {
      runCatching {
        val tm = telephonyManager ?: error("Telephony service unavailable on this device")
        val allCells: List<CellInfo> = tm.allCellInfo.orEmpty()
        val registered = allCells.firstOrNull { it.isRegistered } ?: allCells.firstOrNull()
          ?: error("No serving cell information exposed (check SIM & Location permission)")

        val parsed = extractCellSnapshot(registered)
        val previous = guardEventsStore.cellHistory.value.firstOrNull()
        val (suspicious, warning) =
          ArpAndCellAnalyzer.detectSuspiciousCellTransition(previous, parsed)
        val finalSnapshot =
          parsed.copy(
            suspiciousChange = suspicious,
            warningDetail = warning,
          )
        guardEventsStore.addCellSnapshot(finalSnapshot)
        finalSnapshot
      }
    }

  private fun extractCellSnapshot(cell: CellInfo): CellTowerSnapshot {
    val now = System.currentTimeMillis()
    return when (cell) {
      is CellInfoLte -> {
        val id = cell.cellIdentity
        val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mccString.orEmpty() else ""
        val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mncString.orEmpty() else ""
        CellTowerSnapshot(
          id = UUID.randomUUID().toString(),
          radioType = "4G LTE",
          mcc = mcc,
          mnc = mnc,
          lacOrTac = id.tac.takeIf { it != Int.MAX_VALUE }?.toString() ?: "-",
          cellId = id.ci.takeIf { it != Int.MAX_VALUE }?.toString() ?: "-",
          dbm = cell.cellSignalStrength.dbm,
          timestampMs = now,
        )
      }
      is CellInfoWcdma -> {
        val id = cell.cellIdentity
        val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mccString.orEmpty() else ""
        val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mncString.orEmpty() else ""
        CellTowerSnapshot(
          id = UUID.randomUUID().toString(),
          radioType = "3G WCDMA",
          mcc = mcc,
          mnc = mnc,
          lacOrTac = id.lac.takeIf { it != Int.MAX_VALUE }?.toString() ?: "-",
          cellId = id.cid.takeIf { it != Int.MAX_VALUE }?.toString() ?: "-",
          dbm = cell.cellSignalStrength.dbm,
          timestampMs = now,
        )
      }
      is CellInfoGsm -> {
        val id = cell.cellIdentity
        val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mccString.orEmpty() else ""
        val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) id.mncString.orEmpty() else ""
        CellTowerSnapshot(
          id = UUID.randomUUID().toString(),
          radioType = "2G GSM",
          mcc = mcc,
          mnc = mnc,
          lacOrTac = id.lac.takeIf { it != Int.MAX_VALUE }?.toString() ?: "-",
          cellId = id.cid.takeIf { it != Int.MAX_VALUE }?.toString() ?: "-",
          dbm = cell.cellSignalStrength.dbm,
          timestampMs = now,
        )
      }
      else -> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cell is CellInfoNr) {
          val id = cell.cellIdentity as? android.telephony.CellIdentityNr
          CellTowerSnapshot(
            id = UUID.randomUUID().toString(),
            radioType = "5G NR",
            mcc = id?.mccString.orEmpty(),
            mnc = id?.mncString.orEmpty(),
            lacOrTac = id?.tac?.takeIf { it != Int.MAX_VALUE }?.toString() ?: "-",
            cellId = id?.nci?.takeIf { it != Long.MAX_VALUE }?.toString() ?: "-",
            dbm = cell.cellSignalStrength.dbm,
            timestampMs = now,
          )
        } else {
          CellTowerSnapshot(
            id = UUID.randomUUID().toString(),
            radioType = "Cellular",
            mcc = "",
            mnc = "",
            lacOrTac = "-",
            cellId = "-",
            dbm = -99,
            timestampMs = now,
          )
        }
      }
    }
  }

  // ---------------------------------------------------------------------------
  // 16. HTTPS Certificate / MITM & User CA Checker
  // ---------------------------------------------------------------------------
  suspend fun runCertMitmCheck(): CertMitmReport =
    withContext(Dispatchers.IO) {
      val userCas = listUserInstalledRootCas()
      val pinnedTargets =
        listOf(
          "www.google.com" to listOf("google", "gts"),
          "cloudflare.com" to listOf("google", "digicert", "cloudflare", "sectigo", "let's encrypt", "ssl.com"),
          "github.com" to listOf("digicert", "sectigo", "let's encrypt", "global", "entrust"),
          "www.wikipedia.org" to listOf("let's encrypt", "digicert", "isrg", "globalsign"),
        )

      val hostResults =
        pinnedTargets.map { (host, expectedOrgs) ->
          inspectHostCert(host, expectedOrgs)
        }

      val mitmFlag = userCas.isNotEmpty() || hostResults.any { it.reachable && (!it.validNow || !it.expectedOrgMatched) }
      CertMitmReport(
        userInstalledCas = userCas,
        hostChecks = hostResults,
        mitmWarning = mitmFlag,
      )
    }

  private fun listUserInstalledRootCas(): List<String> {
    return runCatching {
      val ks = KeyStore.getInstance("AndroidCAStore")
      ks.load(null)
      val aliases = ks.aliases()
      val userCerts = mutableListOf<String>()
      while (aliases.hasMoreElements()) {
        val alias = aliases.nextElement()
        if (alias.startsWith("user:")) {
          val cert = ks.getCertificate(alias) as? X509Certificate
          val name = cert?.subjectX500Principal?.name?.take(80) ?: alias
          userCerts.add(name)
        }
      }
      userCerts
    }.getOrDefault(emptyList())
  }

  private fun inspectHostCert(host: String, expectedOrgs: List<String>): HostCertCheck {
    return try {
      val url = URL("https://$host/")
      val conn =
        (url.openConnection() as HttpsURLConnection).apply {
          connectTimeout = 5000
          readTimeout = 5000
          requestMethod = "HEAD"
          instanceFollowRedirects = false
        }
      try {
        conn.connect()
        val certs = conn.serverCertificates
        val leaf = certs.firstOrNull() as? X509Certificate
        val rootOrIntermediate = (certs.getOrNull(1) ?: leaf) as? X509Certificate
        val valid = runCatching { leaf?.checkValidity(); true }.getOrDefault(false)
        val issuerText =
          (rootOrIntermediate?.issuerX500Principal?.name ?: leaf?.issuerX500Principal?.name ?: "Unknown")
        val spkiHash =
          leaf?.publicKey?.encoded?.let { PinSecurityHelper.sha256Hex(it).take(24) } ?: "-"
        val lowerIssuer = issuerText.lowercase()
        val orgMatched = expectedOrgs.any { lowerIssuer.contains(it) }
        val cleanIssuer =
          issuerText.split(",")
            .firstOrNull { it.trim().startsWith("O=") || it.trim().startsWith("CN=") }
            ?.substringAfter("=")
            ?.trim()
            ?: issuerText.take(40)

        HostCertCheck(
          host = host,
          reachable = true,
          tlsProtocol = conn.cipherSuite?.take(24) ?: "TLS",
          issuerName = cleanIssuer,
          spkiSha256 = spkiHash,
          expectedOrgMatched = orgMatched,
          validNow = valid,
          note =
            if (!valid) "Certificate expired or not yet valid"
            else if (!orgMatched) "Unexpected CA issuer — verify no TLS proxy is active"
            else "Matches expected public CA chain",
        )
      } finally {
        conn.disconnect()
      }
    } catch (e: Exception) {
      HostCertCheck(
        host = host,
        reachable = false,
        tlsProtocol = "-",
        issuerName = "-",
        spkiSha256 = "-",
        expectedOrgMatched = true,
        validNow = false,
        note = e.localizedMessage?.take(70) ?: "Unreachable",
      )
    }
  }

  // ---------------------------------------------------------------------------
  // 17. MAC Randomization Inspector
  // ---------------------------------------------------------------------------
  @SuppressLint("MissingPermission")
  fun inspectMacRandomization(): MacRandomizationStatus {
    val activeNetwork = connectivityManager.activeNetwork
    val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
    val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    if (!onWifi) {
      return MacRandomizationStatus(
        connectedToWifi = false,
        ssid = "",
        observedMac = "",
        state = MacPrivacyState.NOT_CONNECTED,
      )
    }
    val ssid = resolveCurrentSsid(caps)
    val wlanBytes =
      runCatching { NetworkInterface.getByName("wlan0")?.hardwareAddress }.getOrNull()
    if (wlanBytes != null && wlanBytes.size == 6) {
      val macStr = wlanBytes.joinToString(":") { "%02X".format(it) }
      val locallyAdministered = (wlanBytes[0].toInt() and 0x02) != 0
      return if (macStr == "02:00:00:00:00:00") {
        MacRandomizationStatus(true, ssid, macStr, MacPrivacyState.OS_PROTECTED_MASKED)
      } else if (locallyAdministered) {
        MacRandomizationStatus(true, ssid, macStr, MacPrivacyState.RANDOMIZED_ACTIVE)
      } else {
        MacRandomizationStatus(true, ssid, macStr, MacPrivacyState.HARDWARE_MAC_EXPOSED)
      }
    }

    @Suppress("DEPRECATION")
    val wifiMac = runCatching { wifiManager.connectionInfo?.macAddress }.getOrNull().orEmpty()
    return MacRandomizationStatus(
      connectedToWifi = true,
      ssid = ssid,
      observedMac = wifiMac.ifBlank { "02:00:00:00:00:00" },
      state = MacPrivacyState.OS_PROTECTED_MASKED,
    )
  }

  @SuppressLint("MissingPermission")
  private fun resolveCurrentSsid(caps: NetworkCapabilities?): String {
    val info: WifiInfo? =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (caps?.transportInfo as? WifiInfo) ?: runCatching {
          @Suppress("DEPRECATION")
          wifiManager.connectionInfo
        }.getOrNull()
      } else {
        @Suppress("DEPRECATION")
        runCatching { wifiManager.connectionInfo }.getOrNull()
      }
    return info?.ssid?.removeSurrounding("\"")?.takeUnless {
      it.isBlank() || it == "<unknown ssid>"
    } ?: "Wi-Fi"
  }
}

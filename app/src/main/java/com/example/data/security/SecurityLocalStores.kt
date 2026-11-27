package com.example.data.security

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.analyzer.DomainBlocklistMatcher
import com.example.domain.model.AppTrafficStat
import com.example.domain.model.BlocklistStatus
import com.example.domain.model.CellTowerSnapshot
import com.example.domain.model.CertMitmReport
import com.example.domain.model.DnsLogEntry
import com.example.domain.model.PdfReportEntry
import com.example.domain.model.RouterBaseline
import com.example.domain.model.RouterGuardReport
import com.example.domain.model.ShieldAuditResult
import com.example.domain.model.TheftSirenStatus
import com.example.domain.model.TrackerCategory
import com.example.domain.model.UsbAlertEvent
import com.example.domain.model.VpnTrafficSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val storeJson = Json {
  ignoreUnknownKeys = true
  prettyPrint = false
}

/**
 * Manages the auto-updating daily phishing/malware feed (OpenPhish-style),
 * user custom block/allow lists, and seamless offline fallback to built-in domains.
 */
@Singleton
class BlocklistRepository
@Inject
constructor(
  @ApplicationContext private val context: Context,
) {
  private val mutex = Mutex()
  private val feedFile = File(context.filesDir, "openphish_feed.txt")
  private val customBlockFile = File(context.filesDir, "custom_blocklist.txt")
  private val customAllowFile = File(context.filesDir, "custom_allowlist.txt")
  private val metaFile = File(context.filesDir, "blocklist_meta.txt")

  @Volatile private var downloadedDomains: Set<String> = loadDomainSet(feedFile)
  @Volatile private var customBlocked: Set<String> = loadDomainSet(customBlockFile)
  @Volatile private var customAllowed: Set<String> = loadDomainSet(customAllowFile)
  @Volatile private var lastUpdatedMs: Long = loadMetaTimestamp()
  @Volatile private var lastUpdateStatus: String =
    if (downloadedDomains.isEmpty()) "Built-in offline list active" else "Feed cached locally"

  private val _status = MutableStateFlow(buildStatus())
  val status: StateFlow<BlocklistStatus> = _status.asStateFlow()

  private val _customBlockedFlow = MutableStateFlow(customBlocked.sorted())
  val customBlockedList: StateFlow<List<String>> = _customBlockedFlow.asStateFlow()

  private val _customAllowedFlow = MutableStateFlow(customAllowed.sorted())
  val customAllowedList: StateFlow<List<String>> = _customAllowedFlow.asStateFlow()

  fun matchDomain(domain: String): TrackerCategory? =
    DomainBlocklistMatcher.matchDomain(
      domain = domain,
      downloadedPhishDomains = downloadedDomains,
      customBlockedDomains = customBlocked,
      customAllowedDomains = customAllowed,
    )

  suspend fun refreshFeedFromNetwork(): Result<BlocklistStatus> =
    withContext(Dispatchers.IO) {
      val feedUrls =
        listOf(
          "https://openphish.com/feed.txt",
          "https://urlhaus.abuse.ch/downloads/text_online/",
        )
      var lastError: Exception? = null
      for (feedUrl in feedUrls) {
        try {
          val conn =
            (URL(feedUrl).openConnection() as HttpURLConnection).apply {
              connectTimeout = 7000
              readTimeout = 8000
              requestMethod = "GET"
              setRequestProperty("User-Agent", "GunzRadar-Android-Defensive-Shield/1.0")
            }
          try {
            if (conn.responseCode in 200..299) {
              val parsed =
                conn.inputStream.bufferedReader().useLines { lines ->
                  lines
                    .take(4000)
                    .mapNotNull { line -> parseHostFromFeedLine(line) }
                    .toSet()
                }
              if (parsed.isNotEmpty()) {
                mutex.withLock {
                  feedFile.writeText(parsed.joinToString("\n"))
                  val now = System.currentTimeMillis()
                  metaFile.writeText(now.toString())
                  downloadedDomains = parsed
                  lastUpdatedMs = now
                  lastUpdateStatus = "Updated (${parsed.size} threat hosts)"
                  _status.value = buildStatus()
                }
                return@withContext Result.success(_status.value)
              }
            }
          } finally {
            conn.disconnect()
          }
        } catch (e: Exception) {
          lastError = e
        }
      }

      mutex.withLock {
        lastUpdateStatus =
          if (downloadedDomains.isNotEmpty()) {
            "Offline: using cached feed + built-in list"
          } else {
            "Offline fallback: using built-in list"
          }
        _status.value = buildStatus()
      }
      Result.failure(lastError ?: IllegalStateException("Feed unreachable; offline fallback active"))
    }

  suspend fun addCustomBlockedDomain(rawDomain: String) {
    val clean = DomainBlocklistMatcher.normalizeDomain(rawDomain) ?: return
    mutex.withLock {
      val updated = (customBlocked + clean).toSortedSet()
      customBlockFile.writeText(updated.joinToString("\n"))
      customBlocked = updated
      _customBlockedFlow.value = updated.toList()
      _status.value = buildStatus()
    }
  }

  suspend fun removeCustomBlockedDomain(domain: String) {
    mutex.withLock {
      val updated = (customBlocked - domain).toSortedSet()
      customBlockFile.writeText(updated.joinToString("\n"))
      customBlocked = updated
      _customBlockedFlow.value = updated.toList()
      _status.value = buildStatus()
    }
  }

  suspend fun addCustomAllowedDomain(rawDomain: String) {
    val clean = DomainBlocklistMatcher.normalizeDomain(rawDomain) ?: return
    mutex.withLock {
      val updated = (customAllowed + clean).toSortedSet()
      customAllowFile.writeText(updated.joinToString("\n"))
      customAllowed = updated
      _customAllowedFlow.value = updated.toList()
      _status.value = buildStatus()
    }
  }

  suspend fun removeCustomAllowedDomain(domain: String) {
    mutex.withLock {
      val updated = (customAllowed - domain).toSortedSet()
      customAllowFile.writeText(updated.joinToString("\n"))
      customAllowed = updated
      _customAllowedFlow.value = updated.toList()
      _status.value = buildStatus()
    }
  }

  private fun parseHostFromFeedLine(line: String): String? {
    val trimmed = line.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("#")) return null
    val host =
      if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        runCatching { URI(trimmed).host }.getOrNull()
      } else {
        trimmed.substringBefore("/")
      }
    return host?.let { DomainBlocklistMatcher.normalizeDomain(it) }
  }

  private fun loadDomainSet(file: File): Set<String> =
    runCatching {
      if (!file.exists()) emptySet()
      else file.readLines().mapNotNull { DomainBlocklistMatcher.normalizeDomain(it) }.toSet()
    }.getOrDefault(emptySet())

  private fun loadMetaTimestamp(): Long =
    runCatching { if (metaFile.exists()) metaFile.readText().trim().toLongOrNull() ?: 0L else 0L }
      .getOrDefault(0L)

  private fun buildStatus(): BlocklistStatus =
    BlocklistStatus(
      builtInCount = DomainBlocklistMatcher.builtInCategorizedDomains.size,
      downloadedFeedCount = downloadedDomains.size,
      customBlockedCount = customBlocked.size,
      customAllowedCount = customAllowed.size,
      lastUpdatedMs = lastUpdatedMs,
      usingOfflineFallback = downloadedDomains.isEmpty(),
      lastUpdateStatus = lastUpdateStatus,
    )
}

/**
 * Tracks daily blocked tracker counts by category and per-app DNS query counts
 * observed via the rootless local VPN service.
 */
@Singleton
class VpnStatsStore
@Inject
constructor(
  @ApplicationContext private val context: Context,
) {
  private val statsFile = File(context.filesDir, "vpn_stats.json")
  private val lock = Any()
  private val _snapshot = MutableStateFlow(loadInitial())
  val snapshot: StateFlow<VpnTrafficSnapshot> = _snapshot.asStateFlow()

  fun setVpnActive(active: Boolean) {
    synchronized(lock) {
      val current = rollDayIfNeeded(_snapshot.value).copy(vpnActive = active)
      _snapshot.value = current
      persist(current)
    }
  }

  fun recordDnsEvent(
    domain: String,
    packageName: String,
    appName: String,
    blocked: Boolean,
    category: TrackerCategory,
  ) {
    synchronized(lock) {
      val base = rollDayIfNeeded(_snapshot.value)
      val appCategory = DomainBlocklistMatcher.classifyAppCategory(packageName)
      val updatedMap = base.blockedByCategory.toMutableMap()
      if (blocked) {
        val catKey = "${category.name}|$appCategory"
        updatedMap[catKey] = (updatedMap[catKey] ?: 0L) + 1L
      }

      val appMap = base.appStats.associateBy { it.packageName }.toMutableMap()
      val existingApp = appMap[packageName] ?: AppTrafficStat(packageName = packageName, appName = appName)
      appMap[packageName] =
        existingApp.copy(
          appName = appName,
          totalQueries = existingApp.totalQueries + 1L,
          blockedQueries = existingApp.blockedQueries + if (blocked) 1L else 0L,
          lastDomain = domain,
          lastSeenMs = System.currentTimeMillis(),
        )

      val logEntry =
        DnsLogEntry(
          id = UUID.randomUUID().toString(),
          domain = domain,
          packageName = packageName,
          appName = appName,
          blocked = blocked,
          category = category,
          timestampMs = System.currentTimeMillis(),
        )

      val next =
        base.copy(
          queriesTodayTotal = base.queriesTodayTotal + 1L,
          blockedTodayTotal = base.blockedTodayTotal + if (blocked) 1L else 0L,
          blockedByCategory = updatedMap,
          appStats = appMap.values.sortedByDescending { it.totalQueries }.take(60),
          recentLogs = (listOf(logEntry) + base.recentLogs).take(80),
        )
      _snapshot.value = next
      persist(next)
    }
  }

  fun resetStats() {
    synchronized(lock) {
      val fresh = VpnTrafficSnapshot(vpnActive = _snapshot.value.vpnActive, dayKey = todayKey())
      _snapshot.value = fresh
      persist(fresh)
    }
  }

  private fun rollDayIfNeeded(current: VpnTrafficSnapshot): VpnTrafficSnapshot {
    val today = todayKey()
    return if (current.dayKey == today) {
      current
    } else {
      VpnTrafficSnapshot(vpnActive = current.vpnActive, dayKey = today)
    }
  }

  private fun todayKey(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

  private fun loadInitial(): VpnTrafficSnapshot {
    return runCatching {
      if (!statsFile.exists()) VpnTrafficSnapshot(dayKey = todayKey())
      else rollDayIfNeeded(storeJson.decodeFromString<VpnTrafficSnapshot>(statsFile.readText()))
    }.getOrDefault(VpnTrafficSnapshot(dayKey = todayKey()))
  }

  private fun persist(state: VpnTrafficSnapshot) {
    runCatching { statsFile.writeText(storeJson.encodeToString(state)) }
  }
}

/**
 * Generates PDF reports with Android's [PdfDocument], archives them inside
 * `filesDir/pdf_reports/`, and provides FileProvider URIs for viewing and re-sharing.
 */
@Singleton
class ReportsArchiveRepository
@Inject
constructor(
  @ApplicationContext private val context: Context,
) {
  private val reportsDir = File(context.filesDir, "pdf_reports").apply { mkdirs() }
  private val indexFile = File(context.filesDir, "pdf_reports_index.json")
  private val lock = Any()

  private val _reports = MutableStateFlow(loadIndex())
  val reports: StateFlow<List<PdfReportEntry>> = _reports.asStateFlow()

  suspend fun generateAndArchivePdf(
    audit: ShieldAuditResult,
    routerReport: RouterGuardReport?,
    mitmReport: CertMitmReport?,
    vpnStats: VpnTrafficSnapshot?,
  ): Result<PdfReportEntry> =
    withContext(Dispatchers.IO) {
      runCatching {
        val now = System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
        val safeNet = audit.networkName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "wifi" }
        val fileName = "GunzRadar_${safeNet}_$stamp.pdf"
        val outFile = File(reportsDir, fileName)

        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint =
          Paint().apply {
            color = Color.rgb(0, 122, 140)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
          }
        val headerPaint =
          Paint().apply {
            color = Color.rgb(30, 41, 59)
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
          }
        val bodyPaint =
          Paint().apply {
            color = Color.rgb(51, 65, 85)
            textSize = 11f
          }
        val mutedPaint =
          Paint().apply {
            color = Color.rgb(100, 116, 139)
            textSize = 10f
          }

        var y = 48f
        val left = 40f

        canvas.drawText("GunzRadar Defensive Security Audit Report", left, y, titlePaint)
        y += 22f
        val dateText = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now))
        canvas.drawText("Generated: $dateText | Scope: Own device & own network", left, y, mutedPaint)
        y += 28f

        canvas.drawText("Network: ${audit.networkName}", left, y, headerPaint)
        y += 20f
        canvas.drawText("Safety Score: ${audit.safetyScore} / 100 | Encryption: ${audit.encryptionType.label}", left, y, bodyPaint)
        y += 18f
        canvas.drawText("DNS: ${audit.dnsSummary} | HTTPS Healthy: ${audit.httpsHealthy}", left, y, bodyPaint)
        y += 18f
        canvas.drawText("TLS: ${audit.tlsProtocol} | Issuer: ${audit.certificateIssuer}", left, y, bodyPaint)
        y += 26f

        canvas.drawText("Shield Diagnostic Checks", left, y, headerPaint)
        y += 18f
        audit.checks.forEach { check ->
          canvas.drawText("- ${check.titleKey.name}: [${check.status.name}] ${check.valueBadge}", left, y, bodyPaint)
          y += 15f
          val wrapped = check.detailText.chunked(78).take(2)
          wrapped.forEach { line ->
            canvas.drawText("   $line", left, y, mutedPaint)
            y += 13f
          }
          y += 4f
        }

        if (routerReport != null && routerReport.connectedToWifi) {
          y += 10f
          canvas.drawText("Router Guard Summary", left, y, headerPaint)
          y += 18f
          canvas.drawText("Gateway: ${routerReport.gatewayIp} (MAC: ${routerReport.gatewayMac.ifBlank { "Unavailable" }})", left, y, bodyPaint)
          y += 15f
          canvas.drawText("ARP Entries: ${routerReport.arpEntriesCount} | Duplicate MAC: ${routerReport.duplicateMacDetected} | DNS Hijack Suspect: ${routerReport.dnsHijackSuspected}", left, y, bodyPaint)
          y += 18f
        }

        if (mitmReport != null) {
          y += 8f
          canvas.drawText("HTTPS / MITM Inspection", left, y, headerPaint)
          y += 18f
          canvas.drawText("User-installed Root CAs: ${mitmReport.userInstalledCas.size} | MITM Warning: ${mitmReport.mitmWarning}", left, y, bodyPaint)
          y += 15f
          mitmReport.hostChecks.take(4).forEach { host ->
            canvas.drawText("  * ${host.host}: valid=${host.validNow}, issuer=${host.issuerName.take(32)}", left, y, mutedPaint)
            y += 13f
          }
        }

        if (vpnStats != null) {
          y += 10f
          canvas.drawText("Local DNS Blocker Telemetry (Today)", left, y, headerPaint)
          y += 18f
          canvas.drawText("VPN Active: ${vpnStats.vpnActive} | DNS Queries: ${vpnStats.queriesTodayTotal} | Trackers Blocked: ${vpnStats.blockedTodayTotal}", left, y, bodyPaint)
        }

        document.finishPage(page)
        FileOutputStream(outFile).use { fos -> document.writeTo(fos) }
        document.close()

        val entry =
          PdfReportEntry(
            id = UUID.randomUUID().toString(),
            fileName = fileName,
            networkName = audit.networkName,
            safetyScore = audit.safetyScore,
            createdAtMs = now,
            fileSizeBytes = outFile.length(),
            summaryLine = audit.summaryText.take(140),
          )
        synchronized(lock) {
          val updated = listOf(entry) + _reports.value
          _reports.value = updated
          persistIndex(updated)
        }
        entry
      }
    }

  fun getShareUri(entry: PdfReportEntry): Uri? {
    val file = File(reportsDir, entry.fileName)
    if (!file.exists()) return null
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
  }

  fun deleteReport(entry: PdfReportEntry) {
    synchronized(lock) {
      File(reportsDir, entry.fileName).delete()
      val updated = _reports.value.filterNot { it.id == entry.id }
      _reports.value = updated
      persistIndex(updated)
    }
  }

  private fun loadIndex(): List<PdfReportEntry> {
    return runCatching {
      if (!indexFile.exists()) emptyList()
      else {
        storeJson.decodeFromString<List<PdfReportEntry>>(indexFile.readText()).filter {
          File(reportsDir, it.fileName).exists()
        }
      }
    }.getOrDefault(emptyList())
  }

  private fun persistIndex(list: List<PdfReportEntry>) {
    runCatching { indexFile.writeText(storeJson.encodeToString(list)) }
  }
}

/**
 * Stores local defensive guard state: Router baselines, trusted home SSIDs,
 * USB attachment logs, Cell tower logs, Guard Service state, and Theft Siren status.
 */
@Singleton
class GuardEventsStore
@Inject
constructor(
  @ApplicationContext private val context: Context,
) {
  @Serializable
  private data class PersistedGuardData(
    val trustedSsids: Set<String> = emptySet(),
    val routerBaselines: Map<String, RouterBaseline> = emptyMap(),
    val usbAlerts: List<UsbAlertEvent> = emptyList(),
    val cellHistory: List<CellTowerSnapshot> = emptyList(),
  )

  private val stateFile = File(context.filesDir, "guard_state.json")
  private val lock = Any()
  private var persisted: PersistedGuardData = loadPersisted()

  private val _trustedSsids = MutableStateFlow(persisted.trustedSsids)
  val trustedSsids: StateFlow<Set<String>> = _trustedSsids.asStateFlow()

  private val _routerBaselines = MutableStateFlow(persisted.routerBaselines)
  val routerBaselines: StateFlow<Map<String, RouterBaseline>> = _routerBaselines.asStateFlow()

  private val _usbAlerts = MutableStateFlow(persisted.usbAlerts)
  val usbAlerts: StateFlow<List<UsbAlertEvent>> = _usbAlerts.asStateFlow()

  private val _cellHistory = MutableStateFlow(persisted.cellHistory)
  val cellHistory: StateFlow<List<CellTowerSnapshot>> = _cellHistory.asStateFlow()

  private val _guardServiceRunning = MutableStateFlow(false)
  val guardServiceRunning: StateFlow<Boolean> = _guardServiceRunning.asStateFlow()

  private val _sirenStatus = MutableStateFlow(TheftSirenStatus.DISARMED)
  val sirenStatus: StateFlow<TheftSirenStatus> = _sirenStatus.asStateFlow()

  private val _sirenReason = MutableStateFlow("")
  val sirenReason: StateFlow<String> = _sirenReason.asStateFlow()

  fun setGuardServiceRunning(running: Boolean) {
    _guardServiceRunning.value = running
  }

  fun setSirenState(status: TheftSirenStatus, reason: String = "") {
    _sirenStatus.value = status
    _sirenReason.value = reason
  }

  fun markSsidTrusted(ssid: String, trusted: Boolean) {
    if (ssid.isBlank()) return
    synchronized(lock) {
      val nextSet = if (trusted) persisted.trustedSsids + ssid else persisted.trustedSsids - ssid
      persisted = persisted.copy(trustedSsids = nextSet)
      _trustedSsids.value = nextSet
      savePersisted()
    }
  }

  fun saveRouterBaseline(baseline: RouterBaseline) {
    if (baseline.ssid.isBlank()) return
    synchronized(lock) {
      val nextMap = persisted.routerBaselines.toMutableMap().apply { put(baseline.ssid, baseline) }
      persisted = persisted.copy(routerBaselines = nextMap)
      _routerBaselines.value = nextMap
      savePersisted()
    }
  }

  fun addUsbAlert(summary: String, modeFlags: String) {
    synchronized(lock) {
      val entry =
        UsbAlertEvent(
          id = UUID.randomUUID().toString(),
          summary = summary,
          modeFlags = modeFlags,
          timestampMs = System.currentTimeMillis(),
        )
      val next = (listOf(entry) + persisted.usbAlerts).take(30)
      persisted = persisted.copy(usbAlerts = next)
      _usbAlerts.value = next
      savePersisted()
    }
  }

  fun addCellSnapshot(snapshot: CellTowerSnapshot) {
    synchronized(lock) {
      val next = (listOf(snapshot) + persisted.cellHistory).take(40)
      persisted = persisted.copy(cellHistory = next)
      _cellHistory.value = next
      savePersisted()
    }
  }

  private fun loadPersisted(): PersistedGuardData {
    return runCatching {
      if (!stateFile.exists()) PersistedGuardData()
      else storeJson.decodeFromString<PersistedGuardData>(stateFile.readText())
    }.getOrDefault(PersistedGuardData())
  }

  private fun savePersisted() {
    runCatching { stateFile.writeText(storeJson.encodeToString(persisted)) }
  }
}

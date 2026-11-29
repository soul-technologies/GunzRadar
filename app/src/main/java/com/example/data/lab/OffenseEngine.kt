package com.example.data.lab

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.example.domain.model.ArpWatchEntry
import com.example.domain.model.ArpWatchReport
import com.example.domain.model.BaselineDrift
import com.example.domain.model.BaselineReport
import com.example.domain.model.BaselineSnapshot
import com.example.domain.model.DeauthRiskItem
import com.example.domain.model.DeauthRiskReport
import com.example.domain.model.FeedExportResult
import com.example.domain.model.FeedImportResult
import com.example.domain.model.HomoglyphFinding
import com.example.domain.model.HomoglyphReport
import com.example.domain.model.RiskLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json

@Singleton
class OffenseEngine @Inject constructor(@ApplicationContext private val context: Context) {

  private val json = Json { ignoreUnknownKeys = true }
  private val prefs = context.getSharedPreferences("offense_lab", Context.MODE_PRIVATE)

  private val confusables: Map<Char, Char> = buildMap {
    "аеорсхуіѕԁ".forEachIndexed { i, c -> put(c, "aeopcxyisd"[i]) }
    put('ο', 'o'); put('α', 'a'); put('ν', 'v'); put('ρ', 'p'); put('χ', 'x'); put('ι', 'i')
    put('κ', 'k'); put('υ', 'u'); put('0', 'o'); put('1', 'l'); put('5', 's'); put('3', 'e')
    put('¡', 'i'); put('ł', 'l'); put('ø', 'o')
  }

  private val brands = listOf(
    "google", "gmail", "apple", "icloud", "microsoft", "outlook", "office365", "paypal",
    "binance", "facebook", "instagram", "whatsapp", "telegram", "amazon", "netflix", "steam",
    "vodafone", "instapay", "fawry", "nbe", "stcpay", "etisalat", "orange", "valu",
  )

  private val riskyTlds = setOf("zip", "mov", "tk", "ml", "ga", "cf", "gq", "top", "xyz", "click", "rest", "cyou")

  private fun skeleton(raw: String): String =
    raw.lowercase().map { confusables[it] ?: it }.joinToString("")
      .filter { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '.' }

  private fun levenshtein(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    var prev = IntArray(b.length + 1) { it }
    var cur = IntArray(b.length + 1)
    for (i in 1..a.length) {
      cur[0] = i
      for (j in 1..b.length) {
        val cost = if (a[i - 1] == b[j - 1]) 0 else 1
        cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
      }
      val t = prev; prev = cur; cur = t
    }
    return prev[b.length]
  }

  private fun similarity(a: String, b: String): Int {
    if (a.isEmpty() && b.isEmpty()) return 100
    val m = maxOf(a.length, b.length).coerceAtLeast(1)
    return ((1.0 - levenshtein(a, b).toDouble() / m) * 100).toInt().coerceIn(0, 100)
  }

  fun analyzeHomoglyph(inputRaw: String): HomoglyphReport {
    val input = inputRaw.trim()
    val host = runCatching {
      URI(if (input.contains("://")) input else "http://$input").host.orEmpty().lowercase()
    }.getOrElse { "" }
    if (host.isBlank() || !host.contains('.')) {
      return HomoglyphReport(input, host, "", "", 0, 0, "INVALID", emptyList(), "NO_HOST")
    }

    val f = mutableListOf<HomoglyphFinding>()
    var score = 0

    val nonLatin = host.filter { it in '\u0370'..'\u04FF' }
    if (nonLatin.isNotEmpty()) {
      score += 35
      f += HomoglyphFinding("MIXED_SCRIPT", RiskLevel.HIGH,
        "الاسم فيه حروف سيريلية/يونانية بتشبه اللاتيني.", nonLatin)
    }
    if (host.contains("xn--")) {
      score += 25
      f += HomoglyphFinding("PUNYCODE", RiskLevel.MEDIUM,
        "نطاق مشفّر Punycode — الأصل مخفي.", host.substringBefore('.'))
    }
    val authority = input.substringAfter("://", input).substringBefore("/")
    if (authority.contains("@")) {
      score += 20
      f += HomoglyphFinding("USERINFO_AT", RiskLevel.MEDIUM,
        "علامة @ بتخلي النطاق الحقيقي هو اللي بعدها.", authority.substringAfterLast("@"))
    }
    if (Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(host)) {
      score += 15
      f += HomoglyphFinding("RAW_IPV4", RiskLevel.MEDIUM, "رابط بـIP خام.", host)
    }
    val tld = host.substringAfterLast('.')
    if (tld in riskyTlds) {
      score += 10
      f += HomoglyphFinding("RISKY_TLD", RiskLevel.LOW, "TLD رخيص كثير الإساءة.", tld)
    }
    val hy = host.count { it == '-' }
    if (hy >= 3) {
      score += 10
      f += HomoglyphFinding("MANY_HYPHENS", RiskLevel.LOW, "شرطات كتيرة — نمط نطاقات مزيّفة.", "$hy")
    }

    val skel = skeleton(host.substringBefore('.'))
    val (brand, sim) = brands.map { it to similarity(skel, it) }.maxByOrNull { it.second } ?: ("" to 0)
    if (sim >= 80 && skel != brand) {
      score += 30
      f += HomoglyphFinding("BRAND_LOOKALIKE", if (sim >= 92) RiskLevel.HIGH else RiskLevel.MEDIUM,
        "بيشبه «$brand» بنسبة $sim% ومش هو.", "$skel ≈ $brand")
    }

    val s = score.coerceIn(0, 100)
    val verdict = when {
      s >= 70 -> "DANGEROUS"; s >= 40 -> "SUSPICIOUS"; s >= 15 -> "WATCH"; else -> "CLEAN"
    }
    return HomoglyphReport(input, host, skel, brand, sim, s, verdict, f)
  }

  fun analyzeArp(): ArpWatchReport {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
    val connected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val gw = gatewayIp()
    val entries = readArp()
    val gwMac = entries.firstOrNull { it.ip == gw }?.mac.orEmpty()
    val stored = prefs.getString("baseline_gw_mac", null)
    if (gwMac.isNotBlank()) prefs.edit().putString("baseline_gw_mac", gwMac).apply()

    val groups = entries.filter { it.mac.isNotBlank() && it.mac != "00:00:00:00:00:00" }
      .groupBy { it.mac }.filterValues { it.size > 1 }.keys.toList()
    val changed = !stored.isNullOrBlank() && gwMac.isNotBlank() && stored != gwMac

    val risk = when {
      !connected -> RiskLevel.LOW
      changed -> RiskLevel.HIGH
      groups.isNotEmpty() -> RiskLevel.MEDIUM
      else -> RiskLevel.LOW
    }
    return ArpWatchReport(
      connected, wifiSsid(), gw, gwMac, stored.orEmpty(), changed, groups,
      entries.map { it.copy(isGateway = it.ip == gw, macReused = it.mac in groups) },
      risk, "ARP poisoning بيخلي المهاجم ينتحل الراوتر ويعدّي الترافيك عليه.",
    )
  }

  private fun readArp(): List<ArpWatchEntry> = runCatching {
    File("/proc/net/arp").readLines().drop(1).mapNotNull { line ->
      val p = line.trim().split(Regex("\\s+"))
      if (p.size < 4) null
      else ArpWatchEntry(p[0], p[3].lowercase(), p[5].ifBlank { "?" }, p[2], false, false)
    }
  }.getOrElse { emptyList() }

  private fun gatewayIp(): String {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return ""
    return cm.getLinkProperties(cm.activeNetwork)?.routes
      ?.firstOrNull { it.isDefaultRoute }?.gateway?.hostAddress.orEmpty()
  }

  private fun wifiSsid(): String {
    val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return ""
    return wm.connectionInfo.ssid?.trim('"').orEmpty()
  }

  @Suppress("DEPRECATION")
  fun analyzeDeauthRisk(): DeauthRiskReport {
    val wm = context.applicationContext.getSystemService(WifiManager::class.java)
      ?: return DeauthRiskReport(0, emptyList(), 0, 0, "NO_WIFI_SERVICE")
    if (!wm.isWifiEnabled) return DeauthRiskReport(0, emptyList(), 0, 0, "WIFI_OFF")
    wm.startScan()
    val results = runCatching { wm.scanResults }.getOrElse { emptyList() }

    val items = results.map { r ->
      val cap = r.capabilities.orEmpty()
      val reasons = mutableListOf<String>()
      var risk = RiskLevel.LOW
      val enc = when {
        cap.contains("SAE") -> "WPA3"
        cap.contains("EAP") -> "WPA2-Enterprise"
        cap.contains("PSK") -> "WPA2"
        cap.contains("WEP") -> "WEP"
        else -> "OPEN"
      }
      when (enc) {
        "OPEN" -> { risk = RiskLevel.HIGH; reasons += "بدون تشفير — أي حد يقرا الترافيك." }
        "WEP" -> { risk = RiskLevel.HIGH; reasons += "WEP مكسور." }
        "WPA2" -> { risk = RiskLevel.MEDIUM; reasons += "WPA2 معرّض لـdeauth." }
        "WPA2-Enterprise" -> { risk = RiskLevel.MEDIUM; reasons += "Enterprise — evil twin." }
        else -> reasons += "WPA3/SAE — أقل عرضة."
      }
      val pmf = cap.contains("MFP") || cap.contains("802.11w") || cap.contains("SAE")
      if (!pmf) {
        reasons += "مفيش PMF — إطارات الإدارة مكشوفة."
        if (risk == RiskLevel.LOW) risk = RiskLevel.MEDIUM
      }
      val wps = cap.contains("WPS")
      if (wps) { reasons += "WPS مفعّل — PIN brute force."; if (risk != RiskLevel.HIGH) risk = RiskLevel.MEDIUM }

      DeauthRiskItem(
        r.SSID.ifBlank { "<hidden>" }, r.BSSID.orEmpty(),
        if (r.frequency in 2407..2484) (r.frequency - 2407) / 5 else r.frequency,
        if (r.frequency < 3000) "2.4G" else if (r.frequency < 5925) "5G" else "6G",
        r.level, enc, pmf, wps, risk, reasons,
      )
    }.sortedByDescending { it.rssiDbm }

    return DeauthRiskReport(
      results.size, items, items.count { it.encryptionLabel == "OPEN" || it.encryptionLabel == "WEP" },
      items.count { it.wps }, "التقييم من بيانات الفحص المتاحة — مش إثبات.",
    )
  }

  fun takeBaseline(): BaselineReport {
    val arp = analyzeArp()
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val dns = cm?.getLinkProperties(cm.activeNetwork)?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
    val snap = BaselineSnapshot(
      System.currentTimeMillis(), arp.ssid, "", arp.gatewayIp, arp.gatewayMac, dns, arp.entries.size,
    )
    prefs.edit().putString("baseline_json", json.encodeToString(BaselineSnapshot.serializer(), snap)).apply()
    return compareBaseline()
  }

  fun compareBaseline(): BaselineReport {
    val raw = prefs.getString("baseline_json", null)
      ?: return BaselineReport(false, 0, emptyList(), "NO_BASELINE", RiskLevel.LOW)
    val base = runCatching { json.decodeFromString(BaselineSnapshot.serializer(), raw) }.getOrNull()
      ?: return BaselineReport(false, 0, emptyList(), "NO_BASELINE", RiskLevel.LOW)

    val arp = analyzeArp()
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val dns = cm?.getLinkProperties(cm.activeNetwork)?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()

    val drift = mutableListOf<BaselineDrift>()
    if (base.gatewayMac.isNotBlank() && arp.gatewayMac.isNotBlank() && base.gatewayMac != arp.gatewayMac) {
      drift += BaselineDrift("GATEWAY_MAC", base.gatewayMac, arp.gatewayMac, RiskLevel.HIGH)
    }
    if (base.gatewayIp.isNotBlank() && base.gatewayIp != arp.gatewayIp) {
      drift += BaselineDrift("GATEWAY_IP", base.gatewayIp, arp.gatewayIp, RiskLevel.MEDIUM)
    }
    if (base.ssid != arp.ssid) drift += BaselineDrift("SSID", base.ssid, arp.ssid, RiskLevel.MEDIUM)
    if (base.dnsServers != dns) {
      drift += BaselineDrift("DNS", base.dnsServers.joinToString(","), dns.joinToString(","), RiskLevel.HIGH)
    }
    if (arp.duplicateMacGroups.isNotEmpty()) {
      drift += BaselineDrift("DUPLICATE_MAC", "-", arp.duplicateMacGroups.joinToString(","), RiskLevel.HIGH)
    }

    val risk = when {
      drift.any { it.severity == RiskLevel.HIGH } -> RiskLevel.HIGH
      drift.isNotEmpty() -> RiskLevel.MEDIUM
      else -> RiskLevel.LOW
    }
    return BaselineReport(
      true, (System.currentTimeMillis() - base.takenAtMs) / 3_600_000, drift,
      if (drift.isEmpty()) "MATCH" else "DRIFT", risk,
    )
  }

  private val domainRegex = Regex("""^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,}$""")

  fun exportFeed(): FeedExportResult {
    val lines = (blocklistLines() + customLines()).map { it.trim().lowercase() }
      .filter { domainRegex.matches(it) }.distinct()
    return FeedExportResult(lines.size, lines.joinToString("\n"))
  }

  fun importFeed(text: String): FeedImportResult {
    val raw = text.lines().map { it.trim().lowercase() }.filter { it.isNotBlank() && !it.startsWith("#") }
    val good = mutableListOf<String>()
    val bad = mutableListOf<String>()
    raw.forEach { if (domainRegex.matches(it)) good += it else if (bad.size < 5) bad += it }
    val existing = customLines().toMutableSet()
    existing += good
    prefs.edit().putStringSet("custom_domains", existing).apply()
    return FeedImportResult(good.size, raw.size - good.size, bad, existing.size)
  }

  private fun customLines(): List<String> = prefs.getStringSet("custom_domains", emptySet())?.toList().orEmpty()

  private fun blocklistLines(): List<String> = runCatching {
    val f = File(context.filesDir, "blocklist.txt")
    if (f.exists()) f.readLines() else emptyList()
  }.getOrElse { emptyList() }
}

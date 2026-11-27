package com.example.data.lab

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.example.domain.analyzer.LabTargetValidator
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class XtHost(val ip: String, val how: String, val mac: String = "")

data class XtCheck(val title: String, val ok: Boolean?, val detail: String)

/**
 * Pure IPv4 subnet calculator (no network access).
 */
object SubnetCalculator {
  fun calculate(input: String): List<String>? {
    val parts = input.trim().split('/')
    if (parts.size != 2) return null
    val ipText = parts[0].trim()
    val bits = parts[1].trim().toIntOrNull() ?: return null
    if (!LabTargetValidator.isValidIpv4(ipText) || bits !in 0..32) return null
    val octets = ipText.split('.').map { it.toLong() }
    val ip = (octets[0] shl 24) or (octets[1] shl 16) or (octets[2] shl 8) or octets[3]
    val full = 0xFFFFFFFFL
    val mask = if (bits == 0) 0L else (full shl (32 - bits)) and full
    val network = ip and mask
    val broadcast = network or (mask.inv() and full)
    val hosts =
      when (bits) {
        32 -> 1L
        31 -> 2L
        else -> (1L shl (32 - bits)) - 2L
      }
    val first = if (bits >= 31) network else network + 1
    val last = if (bits >= 31) broadcast else broadcast - 1
    val firstOctet = octets[0].toInt()
    val klass =
      when {
        firstOctet < 128 -> "A"
        firstOctet < 192 -> "B"
        firstOctet < 224 -> "C"
        firstOctet < 240 -> "D (multicast)"
        else -> "E (reserved)"
      }
    val scope =
      if (LabTargetValidator.isRfc1918PrivateIpv4(ipText)) "Private (RFC1918)" else "Not an RFC1918 private range"
    return listOf(
      "Network: ${toIp(network)}/$bits",
      "Netmask: ${toIp(mask)}",
      "Wildcard: ${toIp(mask.inv() and full)}",
      "Broadcast: ${toIp(broadcast)}",
      "First host: ${toIp(first)}",
      "Last host: ${toIp(last)}",
      "Usable hosts: $hosts",
      "Class: $klass",
      "Scope: $scope",
    )
  }

  private fun toIp(value: Long): String =
    "${(value shr 24) and 255}.${(value shr 16) and 255}.${(value shr 8) and 255}.${value and 255}"
}

/**
 * Engines for the "Extra Defensive Tools" screen. All active LAN actions are limited to the
 * private /24 of the phone's active Wi-Fi network (callers pass that prefix). Public lookups
 * use only public APIs (Google DoH, Cloudflare trace, NVD).
 */
@Singleton
class ExtraToolsEngine
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val scanEngine: NetworkScanLabEngine,
) {

  fun wifiContext(): Pair<String?, String?> = scanEngine.getActiveWifiContext()

  // ---------------------------------------------------------------- Host sweep

  suspend fun sweepSubnet(prefix: String): List<String> =
    withContext(Dispatchers.IO) {
      val semaphore = Semaphore(48)
      val alive: List<XtHost> =
        coroutineScope {
          (1..254)
            .map { i -> async { semaphore.withPermit { probeHost("$prefix.$i") } } }
            .awaitAll()
        }.filterNotNull()
      val arp = readArp()
      val byIp = LinkedHashMap<String, XtHost>()
      alive.forEach { byIp[it.ip] = it.copy(mac = arp[it.ip].orEmpty()) }
      arp.forEach { (ip, mac) ->
        if (ip.startsWith("$prefix.") && !byIp.containsKey(ip)) {
          byIp[ip] = XtHost(ip, "ARP cache only", mac)
        }
      }
      val sorted = byIp.values.sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
      val lines = mutableListOf("Hosts found on $prefix.0/24: ${sorted.size}")
      sorted.forEach { h ->
        lines += "${h.ip}  ${if (h.mac.isBlank()) "MAC unknown" else h.mac}  (${h.how})"
      }
      lines
    }

  private fun probeHost(ip: String): XtHost? {
    val address = InetAddress.getByName(ip)
    if (runCatching { address.isReachable(250) }.getOrDefault(false)) {
      return XtHost(ip, "answers echo")
    }
    for (port in listOf(80, 443, 53, 22, 445, 8080, 62078)) {
      try {
        Socket().use { it.connect(InetSocketAddress(address, port), 150) }
        return XtHost(ip, "TCP $port open")
      } catch (e: ConnectException) {
        return XtHost(ip, "TCP $port refused, host is alive")
      } catch (e: Exception) {
        // timeout or unreachable: try next port
      }
    }
    return null
  }

  private fun readArp(): Map<String, String> {
    val out = HashMap<String, String>()
    runCatching {
      File("/proc/net/arp").readLines().drop(1).forEach { line ->
        val p = line.trim().split(Regex("\\s+"))
        if (p.size >= 4 && p[3] != "00:00:00:00:00:00") out[p[0]] = p[3]
      }
    }
    return out
  }

  // ---------------------------------------------------------------- SSDP / UPnP

  suspend fun ssdpDiscover(): List<String> =
    withContext(Dispatchers.IO) {
      val results = LinkedHashMap<String, String>()
      DatagramSocket().use { sock ->
        sock.soTimeout = 700
        val msg =
          ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n" +
              "MX: 2\r\nST: ssdp:all\r\n\r\n")
            .toByteArray(Charsets.US_ASCII)
        val group = InetAddress.getByName("239.255.255.250")
        sock.send(DatagramPacket(msg, msg.size, group, 1900))
        val end = System.currentTimeMillis() + 4000
        val buf = ByteArray(2048)
        while (System.currentTimeMillis() < end && results.size < 100) {
          val pkt = DatagramPacket(buf, buf.size)
          try {
            sock.receive(pkt)
          } catch (e: SocketTimeoutException) {
            continue
          }
          val ip = pkt.address.hostAddress.orEmpty()
          if (!LabTargetValidator.isRfc1918PrivateIpv4(ip)) continue
          val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
          val headers = HashMap<String, String>()
          text.lines().drop(1).forEach { l ->
            val i = l.indexOf(':')
            if (i > 0) headers[l.substring(0, i).trim().uppercase(Locale.US)] = l.substring(i + 1).trim()
          }
          val st = headers["ST"].orEmpty()
          val key = ip + "|" + (headers["USN"] ?: st)
          if (!results.containsKey(key)) {
            results[key] =
              "$ip  ${headers["SERVER"].orEmpty()}  ST=$st  ${headers["LOCATION"].orEmpty()}".trim()
          }
        }
      }
      val lines = mutableListOf("UPnP/SSDP responses from your LAN: ${results.size}")
      lines.addAll(results.values)
      lines
    }

  // ---------------------------------------------------------------- mDNS

  suspend fun mdnsDiscover(): List<String> =
    withContext(Dispatchers.IO) {
      val found = LinkedHashSet<String>()
      DatagramSocket().use { sock ->
        sock.soTimeout = 600
        val group = InetAddress.getByName("224.0.0.251")
        fun ask(name: String) {
          val q = buildMdnsQuery(name)
          sock.send(DatagramPacket(q, q.size, group, 5353))
        }
        fun listen(durationMs: Long) {
          val end = System.currentTimeMillis() + durationMs
          val buf = ByteArray(4096)
          while (System.currentTimeMillis() < end && found.size < 300) {
            val pkt = DatagramPacket(buf, buf.size)
            try {
              sock.receive(pkt)
            } catch (e: SocketTimeoutException) {
              continue
            }
            val ip = pkt.address.hostAddress.orEmpty()
            if (!LabTargetValidator.isRfc1918PrivateIpv4(ip)) continue
            parseMdns(pkt.data, pkt.length, ip, found)
          }
        }
        ask("_services._dns-sd._udp.local")
        listen(2500)
        val types =
          found
            .filter { it.contains("PTR  _services._dns-sd._udp.local") }
            .map { it.substringAfter("-> ").trim() }
            .distinct()
            .take(20)
        types.forEach { ask(it) }
        if (types.isNotEmpty()) listen(2500)
      }
      val lines = mutableListOf("mDNS records seen on your LAN: ${found.size}")
      lines.addAll(found)
      lines
    }

  private fun buildMdnsQuery(name: String): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
    name.split('.').forEach { label ->
      val b = label.toByteArray(Charsets.UTF_8)
      out.write(b.size)
      out.write(b)
    }
    out.write(0)
    out.write(byteArrayOf(0, 12, 0x80.toByte(), 1))
    return out.toByteArray()
  }

  private fun readName(b: ByteArray, start: Int): Pair<String, Int> {
    val sb = StringBuilder()
    var pos = start
    var jumped = false
    var end = -1
    var guard = 0
    while (pos < b.size && guard++ < 64) {
      val len = b[pos].toInt() and 0xFF
      if (len == 0) {
        pos++
        break
      }
      if ((len and 0xC0) == 0xC0) {
        if (pos + 1 >= b.size) break
        val ptr = ((len and 0x3F) shl 8) or (b[pos + 1].toInt() and 0xFF)
        if (!jumped) end = pos + 2
        jumped = true
        pos = ptr
        continue
      }
      if (pos + 1 + len > b.size) break
      if (sb.isNotEmpty()) sb.append('.')
      sb.append(String(b, pos + 1, len, Charsets.UTF_8))
      pos += 1 + len
    }
    return sb.toString() to (if (jumped) end else pos)
  }

  private fun parseMdns(buffer: ByteArray, length: Int, from: String, out: MutableSet<String>) {
    if (length < 12) return
    val data = buffer.copyOf(length)
    fun u16(p: Int): Int = ((data[p].toInt() and 0xFF) shl 8) or (data[p + 1].toInt() and 0xFF)
    val questions = u16(4)
    val records = u16(6) + u16(8) + u16(10)
    var pos = 12
    for (q in 0 until questions) {
      if (pos >= length) return
      pos = readName(data, pos).second + 4
    }
    for (r in 0 until records) {
      if (pos >= length) return
      val nameAndNext = readName(data, pos)
      val name = nameAndNext.first
      pos = nameAndNext.second
      if (pos + 10 > length) return
      val type = u16(pos)
      val rdLen = u16(pos + 8)
      val rd = pos + 10
      if (rd + rdLen > length) return
      when (type) {
        12 -> out.add("$from  PTR  $name -> ${readName(data, rd).first}")
        1 ->
          if (rdLen == 4) {
            val addr = (0..3).joinToString(".") { (data[rd + it].toInt() and 0xFF).toString() }
            out.add("$from  A  $name = $addr")
          }
        33 ->
          if (rdLen >= 6) {
            out.add("$from  SRV  $name -> ${readName(data, rd + 6).first}:${u16(rd + 4)}")
          }
      }
      pos = rd + rdLen
    }
  }

  // ---------------------------------------------------------------- Wake-on-LAN

  fun parseMac(raw: String): ByteArray? {
    val hex = raw.filter { it.isLetterOrDigit() }
    if (hex.length != 12 || !hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return ByteArray(6) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
  }

  fun formatMac(mac: ByteArray): String =
    mac.joinToString(":") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }

  suspend fun sendWakeOnLan(mac: ByteArray, prefix: String): List<String> =
    withContext(Dispatchers.IO) {
      val packet = ByteArray(6) { 0xFF.toByte() } + (1..16).flatMap { mac.asList() }.toByteArray()
      DatagramSocket().use { s ->
        s.broadcast = true
        val addr = InetAddress.getByName("$prefix.255")
        s.send(DatagramPacket(packet, packet.size, addr, 9))
      }
      listOf(
        "Magic packet (102 bytes) sent to ${formatMac(mac)} via $prefix.255 UDP/9.",
        "Delivery cannot be confirmed: the target must have Wake-on-LAN enabled in its BIOS/OS or router.",
      )
    }

  // ---------------------------------------------------------------- DNS resolver check

  suspend fun dnsResolverCheck(): List<String> =
    withContext(Dispatchers.IO) {
      val lines = mutableListOf<String>()
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
      val lp = cm.activeNetwork?.let { cm.getLinkProperties(it) }
      lines += "Configured DNS servers: " + (lp?.dnsServers?.joinToString { it.hostAddress.orEmpty() } ?: "n/a")
      lines +=
        "Private DNS (DNS over TLS): " +
          if (lp?.isPrivateDnsActive == true) "ON (${lp.privateDnsServerName ?: "automatic"})" else "OFF"
      val system =
        runCatching { InetAddress.getAllByName("whoami.akamai.net").joinToString { it.hostAddress.orEmpty() } }
          .getOrElse { "failed (${it.javaClass.simpleName})" }
      lines += "Resolver seen by Akamai when using system DNS: $system"
      val doh =
        runCatching {
            val (code, body) = httpGet("https://dns.google/resolve?name=whoami.akamai.net&type=A")
            if (code != 200) error("HTTP $code")
            val answers = JSONObject(body).getJSONArray("Answer")
            (0 until answers.length())
              .map { answers.getJSONObject(it) }
              .filter { it.optInt("type") == 1 }
              .joinToString { it.optString("data") }
          }
          .getOrElse { "failed (${it.message})" }
      lines += "Resolver seen by Akamai when using Google DoH: $doh"
      val publicIp =
        runCatching {
            val (code, body) = httpGet("https://1.1.1.1/cdn-cgi/trace")
            if (code != 200) error("HTTP $code")
            body.lines().firstOrNull { it.startsWith("ip=") }?.removePrefix("ip=") ?: "unknown"
          }
          .getOrElse { "failed (${it.message})" }
      lines += "Your public IP (Cloudflare trace): $publicIp"
      lines +=
        if (system.isNotBlank() && system == doh) {
          "Result: system DNS exits through the same resolver as Google DoH."
        } else {
          "Result: your normal DNS queries reach the internet through $system, not through Google DoH. " +
            "That is expected on an ISP or router resolver. If you expected a VPN or private DNS " +
            "provider, this is a DNS leak."
        }
      lines
    }

  // ---------------------------------------------------------------- CVE lookup (NVD)

  suspend fun cveSearch(keyword: String): List<String> =
    withContext(Dispatchers.IO) {
      val kw = keyword.trim().take(80)
      require(kw.length >= 3) { "Enter at least 3 characters (for example: openssh 7.4)." }
      val url =
        "https://services.nvd.nist.gov/rest/json/cves/2.0?resultsPerPage=8&keywordSearch=" +
          URLEncoder.encode(kw, "UTF-8")
      val (code, body) = httpGet(url, 15000)
      if (code == 403 || code == 429) error("NVD rate limit reached (HTTP $code). Wait 30 seconds and retry.")
      if (code != 200) error("NVD returned HTTP $code")
      val root = JSONObject(body)
      val arr = root.optJSONArray("vulnerabilities") ?: JSONArray()
      val out = mutableListOf("NVD matches: ${root.optInt("totalResults")} (showing ${arr.length()})")
      for (i in 0 until arr.length()) {
        val cve = arr.getJSONObject(i).getJSONObject("cve")
        val descs = cve.optJSONArray("descriptions")
        var desc = ""
        if (descs != null) {
          for (j in 0 until descs.length()) {
            val d = descs.getJSONObject(j)
            if (d.optString("lang") == "en") {
              desc = d.optString("value")
              break
            }
          }
        }
        var score = "no CVSS score"
        val metrics = cve.optJSONObject("metrics")
        for (k in listOf("cvssMetricV31", "cvssMetricV30", "cvssMetricV2")) {
          val m = metrics?.optJSONArray(k)
          if (m != null && m.length() > 0) {
            val data = m.getJSONObject(0).optJSONObject("cvssData")
            score = "CVSS ${data?.optDouble("baseScore")} ${data?.optString("baseSeverity").orEmpty()}".trim()
            break
          }
        }
        out += "${cve.optString("id")}  $score\n${desc.take(220)}"
      }
      out += "Source: NVD (nvd.nist.gov). A keyword match is a lead, not proof your device is affected."
      out
    }

  private fun httpGet(url: String, timeoutMs: Int = 8000): Pair<Int, String> {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = timeoutMs
    conn.readTimeout = timeoutMs
    conn.setRequestProperty("User-Agent", "GunzRadar/1.0")
    return try {
      val code = conn.responseCode
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      code to (stream?.bufferedReader()?.use { it.readText() }.orEmpty())
    } finally {
      conn.disconnect()
    }
  }

  // ---------------------------------------------------------------- Hardening score

  @Suppress("DEPRECATION")
  fun hardeningChecks(): List<XtCheck> {
    val checks = mutableListOf<XtCheck>()
    val cr = context.contentResolver

    val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    checks += XtCheck("Screen lock set", keyguard?.isDeviceSecure, "PIN, pattern or password protects the phone.")

    val adb = runCatching { Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) }.getOrNull()
    checks += XtCheck("USB debugging off", adb?.let { it == 0 }, "ADB lets a connected computer control the phone.")

    val dev =
      runCatching { Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) }.getOrNull()
    checks += XtCheck("Developer options off", dev?.let { it == 0 }, "Developer options expose extra attack surface.")

    val patch = Build.VERSION.SECURITY_PATCH
    val days =
      runCatching {
          val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch)
          ((System.currentTimeMillis() - d!!.time) / 86_400_000L).toInt()
        }
        .getOrNull()
    checks +=
      XtCheck(
        "Security patch newer than 180 days",
        days?.let { it <= 180 },
        "Patch level $patch" + (days?.let { " ($it days old)" } ?: "") + ", Android ${Build.VERSION.RELEASE}.",
      )

    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val active = cm.activeNetwork
    val lp = active?.let { cm.getLinkProperties(it) }
    checks +=
      XtCheck(
        "Private DNS (DoT) active",
        lp?.isPrivateDnsActive,
        "Encrypts DNS lookups so the network cannot read or change them.",
      )

    val vpn = active?.let { cm.getNetworkCapabilities(it) }?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    checks += XtCheck("VPN or DNS shield running", vpn, "Informational: protects traffic on untrusted Wi-Fi.")

    val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    val enc = dpm?.storageEncryptionStatus
    checks +=
      XtCheck(
        "Storage encrypted",
        enc?.let {
          it == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE ||
            it == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER ||
            it == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY
        },
        "Encrypted storage protects data if the phone is lost.",
      )

    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    val a11y = am?.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)?.size
    checks +=
      XtCheck(
        "No accessibility services enabled",
        a11y?.let { it == 0 },
        "Enabled services: ${a11y ?: "unknown"}. Accessibility services can read the screen.",
      )
    return checks
  }

  fun hardeningLines(): List<String> {
    val checks = hardeningChecks()
    val known = checks.filter { it.ok != null }
    val passed = known.count { it.ok == true }
    val score = if (known.isEmpty()) 0 else passed * 100 / known.size
    val lines = mutableListOf("Hardening score: $score% ($passed of ${known.size} checks passed)")
    checks.forEach { c ->
      val tag =
        when (c.ok) {
          true -> "PASS"
          false -> "WARN"
          null -> "N/A "
        }
      lines += "[$tag] ${c.title}: ${c.detail}"
    }
    return lines
  }

  // ---------------------------------------------------------------- Local scan history

  fun addHistory(tool: String, summary: String) {
    val prefs = context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
    val existing = runCatching { JSONArray(prefs.getString(HISTORY_KEY, "[]")) }.getOrDefault(JSONArray())
    val entries = mutableListOf<JSONObject>()
    entries += JSONObject().put("t", System.currentTimeMillis()).put("tool", tool).put("s", summary.take(300))
    for (i in 0 until minOf(existing.length(), 49)) entries += existing.getJSONObject(i)
    prefs.edit().putString(HISTORY_KEY, JSONArray(entries).toString()).apply()
  }

  fun history(): List<String> {
    val prefs = context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE)
    val arr = runCatching { JSONArray(prefs.getString(HISTORY_KEY, "[]")) }.getOrDefault(JSONArray())
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    return (0 until arr.length()).map {
      val o = arr.getJSONObject(it)
      "${fmt.format(Date(o.optLong("t")))}  ${o.optString("tool")}: ${o.optString("s")}"
    }
  }

  fun clearHistory() {
    context.getSharedPreferences(HISTORY_PREFS, Context.MODE_PRIVATE).edit().remove(HISTORY_KEY).apply()
  }

  private companion object {
    const val HISTORY_PREFS = "extra_tools_history"
    const val HISTORY_KEY = "items"
  }
}

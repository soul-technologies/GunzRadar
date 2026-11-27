package com.example.data.lab

import com.example.domain.analyzer.HttpSecurityHeadersAnalyzer
import com.example.domain.analyzer.LabTargetValidator
import com.example.domain.model.DnsRecordEntry
import com.example.domain.model.HttpHeadersAuditResult
import com.example.domain.model.PassiveReconResult
import com.example.domain.model.RiskLevel
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Engines for Security Lab Tools #4 and #5:
 * 4. HTTP Security Headers Checker
 * 5. Passive Recon (Public RDAP + DNS-over-HTTPS + crt.sh Certificate Transparency + DNSSEC/SPF/DMARC)
 */
@Singleton
class WebReconLabEngine @Inject constructor() {

  // ---------------------------------------------------------------------------
  // Tool 4: HTTP Security Headers Checker
  // ---------------------------------------------------------------------------
  suspend fun auditHttpHeaders(rawUrl: String): Result<HttpHeadersAuditResult> =
    withContext(Dispatchers.IO) {
      val urlStr = LabTargetValidator.normalizeHttpUrl(rawUrl)
        ?: return@withContext Result.failure(IllegalArgumentException("INVALID_URL"))

      val conn =
        (URL(urlStr).openConnection() as HttpURLConnection).apply {
          connectTimeout = 6000
          readTimeout = 6000
          instanceFollowRedirects = true
          requestMethod = "GET"
          setRequestProperty("User-Agent", "GunzRadar-SecurityLab/1.0")
        }
      try {
        val statusCode = conn.responseCode
        val flatHeaders = linkedMapOf<String, String>()
        conn.headerFields.forEach { (k, values) ->
          if (!k.isNullOrBlank() && !values.isNullOrEmpty()) {
            flatHeaders[k] = values.joinToString("; ")
          }
        }
        val (score, findings) = HttpSecurityHeadersAnalyzer.evaluate(flatHeaders)
        val risk =
          when {
            score >= 80 -> RiskLevel.LOW
            score >= 45 -> RiskLevel.MEDIUM
            else -> RiskLevel.HIGH
          }
        Result.success(
          HttpHeadersAuditResult(
            url = urlStr,
            statusCode = statusCode,
            finalUrl = conn.url?.toString() ?: urlStr,
            score = score,
            riskLevel = risk,
            findings = findings,
            serverBanner = flatHeaders.entries.firstOrNull { it.key.equals("Server", true) }?.value.orEmpty(),
          )
        )
      } catch (e: Exception) {
        Result.failure(e)
      } finally {
        conn.disconnect()
      }
    }

  // ---------------------------------------------------------------------------
  // Tool 5: Passive Recon (RDAP + DoH + crt.sh + DNSSEC/SPF/DMARC)
  // ---------------------------------------------------------------------------
  suspend fun runPassiveRecon(rawDomain: String): Result<PassiveReconResult> =
    withContext(Dispatchers.IO) {
      val domain = LabTargetValidator.extractDomain(rawDomain)
        ?: return@withContext Result.failure(IllegalArgumentException("INVALID_DOMAIN"))

      val errors = mutableListOf<String>()

      // 1. Public RDAP
      var registrar = "Unavailable"
      val rdapStatuses = mutableListOf<String>()
      val rdapEvents = mutableListOf<String>()
      val rdapNs = mutableListOf<String>()
      runCatching {
        val text = fetchGetText("https://rdap.org/domain/$domain", timeoutMs = 7000)
        val obj = JSONObject(text)
        obj.optJSONArray("status")?.let { arr ->
          for (i in 0 until arr.length()) rdapStatuses.add(arr.optString(i))
        }
        obj.optJSONArray("events")?.let { arr ->
          for (i in 0 until arr.length()) {
            val ev = arr.optJSONObject(i) ?: continue
            val act = ev.optString("eventAction")
            val date = ev.optString("eventDate").take(10)
            if (act.isNotBlank()) rdapEvents.add("$act: $date")
          }
        }
        obj.optJSONArray("nameservers")?.let { arr ->
          for (i in 0 until arr.length()) {
            val ns = arr.optJSONObject(i)?.optString("ldhName").orEmpty()
            if (ns.isNotBlank()) rdapNs.add(ns)
          }
        }
        obj.optJSONArray("entities")?.let { entities ->
          for (i in 0 until entities.length()) {
            val ent = entities.optJSONObject(i) ?: continue
            val roles = ent.optJSONArray("roles")?.toString().orEmpty()
            if (roles.contains("registrar", ignoreCase = true)) {
              val vcard = ent.optJSONArray("vcardArray")?.optJSONArray(1)
              if (vcard != null) {
                for (j in 0 until vcard.length()) {
                  val row = vcard.optJSONArray(j) ?: continue
                  if (row.optString(0) == "fn") {
                    registrar = row.optString(3).ifBlank { registrar }
                  }
                }
              }
            }
          }
        }
      }.onFailure { err ->
        errors.add("RDAP: ${err.localizedMessage?.take(60)}")
      }

      // 2. Public DNS-over-HTTPS (Google JSON DoH)
      val dnsRecords = mutableListOf<DnsRecordEntry>()
      var dnssecAd = false
      var spfRecord = ""
      val types = listOf("A", "AAAA", "MX", "NS", "TXT", "CAA")
      for (type in types) {
        runCatching {
          val url = "https://dns.google/resolve?name=${URLEncoder.encode(domain, "UTF-8")}&type=$type"
          val json = JSONObject(fetchGetText(url, timeoutMs = 5000))
          if (json.optBoolean("AD", false)) {
            dnssecAd = true
          }
          val answers = json.optJSONArray("Answer") ?: return@runCatching
          for (i in 0 until answers.length()) {
            val ans = answers.optJSONObject(i) ?: continue
            val data = ans.optString("data").trim()
            val ttl = ans.optInt("TTL", 0)
            if (data.isNotBlank()) {
              dnsRecords.add(DnsRecordEntry(type, ans.optString("name", domain), ttl, data))
              if (type == "TXT" && data.contains("v=spf1", ignoreCase = true)) {
                spfRecord = data
              }
            }
          }
        }
      }

      // Query _dmarc.<domain> TXT separately
      var dmarcRecord = ""
      runCatching {
        val dmarcUrl = "https://dns.google/resolve?name=${URLEncoder.encode("_dmarc.$domain", "UTF-8")}&type=TXT"
        val json = JSONObject(fetchGetText(dmarcUrl, timeoutMs = 5000))
        val answers = json.optJSONArray("Answer")
        if (answers != null) {
          for (i in 0 until answers.length()) {
            val data = answers.optJSONObject(i)?.optString("data").orEmpty()
            if (data.contains("v=DMARC1", ignoreCase = true)) {
              dmarcRecord = data
              break
            }
          }
        }
      }

      // 3. Public Certificate Transparency (crt.sh)
      val subdomains = linkedSetOf<String>()
      var crtHits = 0
      runCatching {
        val crtUrl = "https://crt.sh/?q=${URLEncoder.encode(domain, "UTF-8")}&output=json"
        val raw = fetchGetText(crtUrl, timeoutMs = 8000)
        val arr = JSONArray(raw)
        crtHits = arr.length()
        for (i in 0 until minOf(arr.length(), 150)) {
          val entry = arr.optJSONObject(i) ?: continue
          val nameVal = entry.optString("name_value")
          nameVal.split('\n', ',', ' ').forEach { sub ->
            val clean = sub.trim().lowercase()
            if (clean.isNotBlank() && subdomains.size < 40) {
              subdomains.add(clean)
            }
          }
        }
      }.onFailure { err ->
        errors.add("crt.sh: ${err.localizedMessage?.take(60)}")
      }

      Result.success(
        PassiveReconResult(
          domain = domain,
          rdapRegistrar = registrar,
          rdapStatus = rdapStatuses.take(6),
          rdapEvents = rdapEvents.take(5),
          rdapNameservers = rdapNs.take(6),
          dnsRecords = dnsRecords,
          dnssecValidatedAd = dnssecAd,
          spfRecord = spfRecord,
          dmarcRecord = dmarcRecord,
          crtShSubdomains = subdomains.toList(),
          crtShTotalHits = crtHits,
          errors = errors,
        )
      )
    }

  private fun fetchGetText(urlStr: String, timeoutMs: Int): String {
    val conn =
      (URL(urlStr).openConnection() as HttpURLConnection).apply {
        connectTimeout = timeoutMs
        readTimeout = timeoutMs
        requestMethod = "GET"
        setRequestProperty("Accept", "application/json")
        setRequestProperty("User-Agent", "GunzRadar-PassiveRecon/1.0")
      }
    try {
      val code = conn.responseCode
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val text = stream?.bufferedReader()?.readText().orEmpty()
      if (code !in 200..299) {
        error("HTTP $code")
      }
      return text
    } finally {
      conn.disconnect()
    }
  }
}

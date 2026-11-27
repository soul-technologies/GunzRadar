package com.example.data.scanner

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.data.security.BlocklistRepository
import com.example.domain.analyzer.LinkHeuristicAnalyzer
import com.example.domain.analyzer.PermissionRiskClassifier
import com.example.domain.model.ApkAnalysisResult
import com.example.domain.model.FileHashInspectionResult
import com.example.domain.model.LinkCheckResult
import com.example.domain.model.RedirectHop
import com.example.domain.model.RiskLevel
import com.example.domain.model.VirusTotalReport
import com.example.util.PinSecurityHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Inspects suspicious links (blocklist + heuristics + redirect chain + optional Safe Browsing),
 * pre-install APK files (package, certs, permissions, hash), and general files (SHA-256 + VirusTotal).
 */
@Singleton
class LinkAndFileInspectors
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val blocklistRepository: BlocklistRepository,
) {

  suspend fun checkLink(
    rawUrl: String,
    safeBrowsingApiKey: String,
  ): LinkCheckResult =
    withContext(Dispatchers.IO) {
      val heuristic = LinkHeuristicAnalyzer.analyze(rawUrl)
      val blockCategory = blocklistRepository.matchDomain(heuristic.host)

      val hops = mutableListOf<RedirectHop>()
      var currentUrl = heuristic.normalizedUrl
      var finalUrl = heuristic.normalizedUrl
      var fetchError: String? = null
      val visited = mutableSetOf<String>()

      try {
        repeat(6) {
          val parsedCurrent = runCatching { URI(currentUrl) }.getOrNull()
          val scheme = parsedCurrent?.scheme?.lowercase()
          if (scheme != "http" && scheme != "https") {
            fetchError = "Blocked non-HTTP redirect scheme ($scheme)"
            return@repeat
          }
          if (!visited.add(currentUrl)) {
            fetchError = "Redirect loop detected"
            return@repeat
          }

          var method = "HEAD"
          var code = 0
          var location: String? = null
          for (attempt in 0..1) {
            val conn =
              (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                instanceFollowRedirects = false
                requestMethod = method
                setRequestProperty("User-Agent", "GunzRadar-LinkShield/1.0")
              }
            try {
              code = conn.responseCode
              location = conn.getHeaderField("Location")
            } finally {
              conn.disconnect()
            }
            if (attempt == 0 && (code == 403 || code == 405 || code == 501)) {
              method = "GET"
            } else {
              break
            }
          }

          hops.add(RedirectHop(url = currentUrl, statusCode = code))
          finalUrl = currentUrl
          if (code in 300..399 && !location.isNullOrBlank()) {
            val resolved = URI(currentUrl).resolve(location).toString()
            currentUrl = resolved
            finalUrl = resolved
          } else {
            return@repeat
          }
        }
      } catch (e: Exception) {
        fetchError = e.localizedMessage?.take(90) ?: "Redirect check failed"
      }

      val finalHost = runCatching { URI(finalUrl).host.orEmpty() }.getOrDefault("")
      val finalHeuristic = LinkHeuristicAnalyzer.analyze(finalUrl)
      val finalBlockCat = blockCategory ?: blocklistRepository.matchDomain(finalHost)

      val combinedFindings =
        (heuristic.findings + finalHeuristic.findings).distinct()

      var sbChecked = false
      val sbThreats = mutableListOf<String>()
      var sbError: String? = null
      if (safeBrowsingApiKey.isNotBlank()) {
        val sbResult = querySafeBrowsing(safeBrowsingApiKey.trim(), listOf(heuristic.normalizedUrl, finalUrl).distinct())
        sbResult.onSuccess { threats ->
          sbChecked = true
          sbThreats.addAll(threats)
        }.onFailure { err ->
          sbError = "Safe Browsing: ${err.localizedMessage?.take(60)}"
        }
      }

      val overallRisk =
        when {
          finalBlockCat != null || sbThreats.isNotEmpty() -> RiskLevel.HIGH
          heuristic.riskLevel == RiskLevel.HIGH || finalHeuristic.riskLevel == RiskLevel.HIGH -> RiskLevel.HIGH
          heuristic.riskLevel == RiskLevel.MEDIUM || finalHeuristic.riskLevel == RiskLevel.MEDIUM || hops.size >= 3 ->
            RiskLevel.MEDIUM
          else -> RiskLevel.LOW
        }

      LinkCheckResult(
        inputUrl = rawUrl.trim(),
        normalizedUrl = heuristic.normalizedUrl,
        finalUrl = finalUrl,
        riskLevel = overallRisk,
        matchedBlocklist = finalBlockCat != null,
        blocklistCategory = finalBlockCat,
        heuristicFindings = combinedFindings,
        redirectChain = hops,
        safeBrowsingChecked = sbChecked,
        safeBrowsingThreats = sbThreats,
        errorNote = listOfNotNull(fetchError, sbError).joinToString(" • ").ifBlank { null },
      )
    }

  private fun querySafeBrowsing(apiKey: String, urls: List<String>): Result<List<String>> = runCatching {
    val endpoint =
      URL("https://safebrowsing.googleapis.com/v4/threatMatches:find?key=$apiKey")
    val entries = JSONArray().apply {
      urls.forEach { url -> put(JSONObject().put("url", url)) }
    }
    val payload =
      JSONObject()
        .put(
          "client",
          JSONObject().put("clientId", "gunzradar").put("clientVersion", "1.0"),
        )
        .put(
          "threatInfo",
          JSONObject()
            .put(
              "threatTypes",
              JSONArray(listOf("MALWARE", "SOCIAL_ENGINEERING", "UNWANTED_SOFTWARE", "POTENTIALLY_HARMFUL_APPLICATION")),
            )
            .put("platformTypes", JSONArray(listOf("ANY_PLATFORM", "ANDROID")))
            .put("threatEntryTypes", JSONArray(listOf("URL")))
            .put("threatEntries", entries),
        )

    val conn =
      (endpoint.openConnection() as HttpURLConnection).apply {
        connectTimeout = 6000
        readTimeout = 6000
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
      }
    try {
      conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
      val code = conn.responseCode
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val responseText = stream?.bufferedReader()?.readText().orEmpty()
      if (code !in 200..299) {
        error("HTTP $code")
      }
      val json = JSONObject(responseText)
      val matches = json.optJSONArray("matches") ?: return@runCatching emptyList()
      val threats = mutableListOf<String>()
      for (i in 0 until matches.length()) {
        val m = matches.optJSONObject(i) ?: continue
        val type = m.optString("threatType", "THREAT")
        val matchedUrl = m.optJSONObject("threat")?.optString("url").orEmpty()
        threats.add("$type ($matchedUrl)")
      }
      threats
    } finally {
      conn.disconnect()
    }
  }

  suspend fun analyzeApkUri(uri: Uri): Result<ApkAnalysisResult> =
    withContext(Dispatchers.IO) {
      val tempFile = File(context.cacheDir, "inspect_${System.currentTimeMillis()}.apk")
      try {
        val meta = queryDisplayMeta(uri)
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L

        context.contentResolver.openInputStream(uri)?.use { input ->
          FileOutputStream(tempFile).use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              val read = input.read(buf)
              if (read <= 0) break
              digest.update(buf, 0, read)
              out.write(buf, 0, read)
              totalBytes += read
            }
          }
        } ?: error("Cannot open selected APK file")

        val apkSha256 = digest.digest().joinToString("") { "%02x".format(it) }
        val pm = context.packageManager
        val flags =
          PackageManager.GET_PERMISSIONS or
            PackageManager.GET_SIGNING_CERTIFICATES

        val pkgInfo: PackageInfo =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
              tempFile.absolutePath,
              PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
          } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(tempFile.absolutePath, flags)
          } ?: error("Selected file is not a valid Android APK archive")

        val signerHashes = mutableListOf<String>()
        var signerSubject = "Unknown Signer"
        val signingInfo = pkgInfo.signingInfo
        val certs = signingInfo?.apkContentsSigners ?: signingInfo?.signingCertificateHistory
        val certFactory = CertificateFactory.getInstance("X.509")
        certs?.forEach { sig ->
          val bytes = sig.toByteArray()
          signerHashes.add(PinSecurityHelper.sha256Hex(bytes))
          runCatching {
            val x509 = certFactory.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
            signerSubject = x509.subjectX500Principal.name.take(120)
          }
        }

        val requested = pkgInfo.requestedPermissions?.toList().orEmpty()
        val classifiedPerms =
          requested
            .map { perm -> PermissionRiskClassifier.classify(perm, granted = false) }
            .sortedByDescending { it.riskLevel.ordinal }

        val versionCode =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode
          else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()

        val appInfo = pkgInfo.applicationInfo
        val minSdk = appInfo?.minSdkVersion ?: 0
        val targetSdk = appInfo?.targetSdkVersion ?: 0

        Result.success(
          ApkAnalysisResult(
            fileName = meta.first,
            fileSizeBytes = totalBytes,
            apkSha256 = apkSha256,
            packageName = pkgInfo.packageName ?: "unknown.package",
            versionName = pkgInfo.versionName ?: "-",
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            signerSha256List = signerHashes,
            signerSubject = signerSubject,
            permissions = classifiedPerms,
            highRiskCount = classifiedPerms.count { it.riskLevel == RiskLevel.HIGH },
            mediumRiskCount = classifiedPerms.count { it.riskLevel == RiskLevel.MEDIUM },
          )
        )
      } catch (e: Exception) {
        Result.failure(e)
      } finally {
        tempFile.delete()
      }
    }

  suspend fun hashFileUri(uri: Uri): Result<FileHashInspectionResult> =
    withContext(Dispatchers.IO) {
      runCatching {
        val meta = queryDisplayMeta(uri)
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
          val buf = ByteArray(64 * 1024)
          while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            digest.update(buf, 0, read)
            totalBytes += read
          }
        } ?: error("Cannot read selected file")
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        FileHashInspectionResult(
          fileName = meta.first,
          fileSizeBytes = totalBytes,
          mimeType = mime,
          sha256 = sha256,
        )
      }
    }

  suspend fun lookupVirusTotalByHash(sha256: String, apiKey: String): VirusTotalReport =
    withContext(Dispatchers.IO) {
      if (apiKey.isBlank()) {
        return@withContext VirusTotalReport(
          foundInDatabase = false,
          errorMessage = "VirusTotal API key not configured in Settings",
        )
      }
      try {
        val url = URL("https://www.virustotal.com/api/v3/files/${sha256.trim()}")
        val conn =
          (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 7000
            requestMethod = "GET"
            setRequestProperty("x-apikey", apiKey.trim())
            setRequestProperty("Accept", "application/json")
          }
        try {
          val code = conn.responseCode
          if (code == 404) {
            return@withContext VirusTotalReport(foundInDatabase = false)
          }
          val stream = if (code in 200..299) conn.inputStream else conn.errorStream
          val body = stream?.bufferedReader()?.readText().orEmpty()
          if (code !in 200..299) {
            return@withContext VirusTotalReport(
              foundInDatabase = false,
              errorMessage = "VirusTotal HTTP $code",
            )
          }
          val attrs = JSONObject(body).optJSONObject("data")?.optJSONObject("attributes")
          val stats = attrs?.optJSONObject("last_analysis_stats")
          VirusTotalReport(
            foundInDatabase = true,
            malicious = stats?.optInt("malicious", 0) ?: 0,
            suspicious = stats?.optInt("suspicious", 0) ?: 0,
            harmless = stats?.optInt("harmless", 0) ?: 0,
            undetected = stats?.optInt("undetected", 0) ?: 0,
            meaningfulName = attrs?.optString("meaningful_name", "").orEmpty(),
            typeDescription = attrs?.optString("type_description", "").orEmpty(),
          )
        } finally {
          conn.disconnect()
        }
      } catch (e: Exception) {
        VirusTotalReport(
          foundInDatabase = false,
          errorMessage = e.localizedMessage?.take(90) ?: "VirusTotal request failed",
        )
      }
    }

  private fun queryDisplayMeta(uri: Uri): Pair<String, Long> {
    var name = uri.lastPathSegment ?: "selected_file"
    var size = 0L
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
        if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
      }
    }
    return name to size
  }
}

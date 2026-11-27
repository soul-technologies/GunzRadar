package com.example

import com.example.data.lab.LocalPracticeServer
import com.example.domain.analyzer.CryptoAndEncodingLabEngine
import com.example.domain.analyzer.HttpSecurityHeadersAnalyzer
import com.example.domain.analyzer.LabTargetValidator
import com.example.domain.analyzer.OfflineBannerCveDatabase
import com.example.domain.analyzer.PortListCatalog
import com.example.domain.model.LanRejectionReason
import com.example.domain.model.LanTargetValidation
import com.example.domain.model.PortScanRangeMode
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityLabAnalyzersTest {

  @Test
  fun targetValidator_enforcesRfc1918SameSubnetAndLoopbackOnly() {
    // Allowed: same /24 RFC1918
    val okLan = LabTargetValidator.validateLanOwnTarget("192.168.1.1", "192.168.1")
    assertTrue(okLan is LanTargetValidation.Allowed)
    assertFalse((okLan as LanTargetValidation.Allowed).isLoopback)

    // Allowed: 127.0.0.1 even when offline
    val okLoopback = LabTargetValidator.validateLanOwnTarget("127.0.0.1", null)
    assertTrue(okLoopback is LanTargetValidation.Allowed)
    assertTrue((okLoopback as LanTargetValidation.Allowed).isLoopback)

    // Rejected: public IP
    val rejectPublic = LabTargetValidator.validateLanOwnTarget("8.8.8.8", "192.168.1")
    assertEquals(LanTargetValidation.Rejected(LanRejectionReason.OUTSIDE_RFC1918), rejectPublic)

    // Rejected: RFC1918 on different /24 subnet
    val rejectOtherSubnet = LabTargetValidator.validateLanOwnTarget("192.168.2.10", "192.168.1")
    assertEquals(LanTargetValidation.Rejected(LanRejectionReason.OUTSIDE_ACTIVE_SUBNET), rejectOtherSubnet)

    // Rejected: RFC1918 when not on Wi-Fi
    val rejectNoWifi = LabTargetValidator.validateLanOwnTarget("10.0.0.1", null)
    assertEquals(LanTargetValidation.Rejected(LanRejectionReason.NOT_CONNECTED_TO_WIFI), rejectNoWifi)
  }

  @Test
  fun offlineCveDatabase_marksMatchesAsPossibleNeverConfirmed() {
    val matches = OfflineBannerCveDatabase.matchBanner("HTTP/1.1 200 OK | Server: Apache/2.4.49 (Unix)")
    assertEquals(1, matches.size)
    assertEquals("CVE-2021-41773", matches.first().cveId)
    assertTrue(matches.first().confidenceLabel.contains("Possible", ignoreCase = true))
    assertFalse(matches.first().confidenceLabel.contains("Confirmed", ignoreCase = true))
  }

  @Test
  fun portCatalog_buildsTop100AndCustomRanges() {
    assertTrue(PortListCatalog.portsForMode(PortScanRangeMode.TOP_100, "").size >= 95)
    assertEquals(1000, PortListCatalog.portsForMode(PortScanRangeMode.TOP_1000, "").size)
    assertEquals(listOf(22, 80, 81, 82, 443), PortListCatalog.parseCustomPorts("22, 80-82, 443"))
  }

  @Test
  fun httpHeadersAnalyzer_gradesMissingVsHardened() {
    val (lowScore, _) = HttpSecurityHeadersAnalyzer.evaluate(mapOf("Server" to "Apache/2.4.49"))
    assertEquals(0, lowScore)

    val (fullScore, findings) =
      HttpSecurityHeadersAnalyzer.evaluate(
        mapOf(
          "Strict-Transport-Security" to "max-age=31536000; includeSubDomains",
          "Content-Security-Policy" to "default-src 'self'",
          "X-Frame-Options" to "DENY",
          "X-Content-Type-Options" to "nosniff",
          "Referrer-Policy" to "strict-origin-when-cross-origin",
          "Permissions-Policy" to "camera=(), microphone=()",
        )
      )
    assertEquals(100, fullScore)
    assertTrue(findings.all { it.passed })
  }

  @Test
  fun cryptoEngine_hashesEncodesAndFlagsJwtIssues() {
    val hashes = CryptoAndEncodingLabEngine.computeAllHashes("Hello GunzRadar")
    assertEquals(64, hashes["SHA-256"]?.length)
    assertTrue(CryptoAndEncodingLabEngine.identifyHashFormat(hashes["SHA-256"]!!).contains("SHA-256"))

    val b64 = CryptoAndEncodingLabEngine.encodeBase64("GunzRadar")
    assertEquals("GunzRadar", CryptoAndEncodingLabEngine.decodeBase64(b64).getOrThrow())

    val hex = CryptoAndEncodingLabEngine.encodeHex("ABC")
    assertEquals("414243", hex)
    assertEquals("ABC", CryptoAndEncodingLabEngine.decodeHex(hex).getOrThrow())

    val insecureExpiredJwt =
      "eyJhbGciOiJub25lIiwidHlwIjoiSldUIn0.eyJzdWIiOiJ0ZXN0IiwiZXhwIjoxNjAwMDAwMDAwfQ."
    val jwt = CryptoAndEncodingLabEngine.decodeJwt(insecureExpiredJwt, nowEpochSec = 1700000000L)
    assertTrue(jwt.validFormat)
    assertTrue(jwt.algNoneFlagged)
    assertTrue(jwt.expiredFlagged)
  }

  @Test
  fun localPracticeServer_servesLoopbackDemoEndpointsSafely() {
    val server = LocalPracticeServer()
    val state = server.start()
    try {
      assertTrue(state.running)
      assertTrue(state.baseUrl.startsWith("http://127.0.0.1:"))

      val missingConn = URL("${state.baseUrl}/missing-headers").openConnection() as HttpURLConnection
      assertEquals(200, missingConn.responseCode)
      assertTrue(missingConn.getHeaderField("Server").orEmpty().contains("Apache/2.4.49"))
      missingConn.disconnect()

      val adminUnauth = URL("${state.baseUrl}/admin").openConnection() as HttpURLConnection
      assertEquals(401, adminUnauth.responseCode)
      adminUnauth.disconnect()

      val adminAuth = URL("${state.baseUrl}/admin").openConnection() as HttpURLConnection
      val token = Base64.getEncoder().encodeToString("admin:admin".toByteArray())
      adminAuth.setRequestProperty("Authorization", "Basic $token")
      assertEquals(200, adminAuth.responseCode)
      adminAuth.disconnect()
    } finally {
      server.stop()
    }
  }
}

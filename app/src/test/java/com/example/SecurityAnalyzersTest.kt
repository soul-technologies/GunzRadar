package com.example

import android.Manifest
import com.example.domain.analyzer.ArpAndCellAnalyzer
import com.example.domain.analyzer.DnsPacketCodec
import com.example.domain.analyzer.DomainBlocklistMatcher
import com.example.domain.analyzer.LinkHeuristicAnalyzer
import com.example.domain.analyzer.PermissionRiskClassifier
import com.example.domain.analyzer.VpnCategoryAggregator
import com.example.domain.model.CellTowerSnapshot
import com.example.domain.model.DnsLogEntry
import com.example.domain.model.RiskLevel
import com.example.domain.model.RouterBaseline
import com.example.domain.model.TrackerCategory
import com.example.util.BidiUtils
import com.example.util.PinSecurityHelper
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityAnalyzersTest {

  @Test
  fun bidiUtils_isolatesRatioAndDbmCleanly() {
    val ratio = BidiUtils.formatScoreRatio(88, 100)
    assertEquals("\u206688 / 100\u2069", ratio)

    val dbm = BidiUtils.formatDbm(-62)
    assertEquals("\u2066-62 dBm\u2069", dbm)
  }

  @Test
  fun pinSecurityHelper_saltedHashVerifiesCorrectPinOnly() {
    val salt = PinSecurityHelper.generateSaltHex()
    val hash = PinSecurityHelper.hashPin("4829", salt)
    assertTrue(PinSecurityHelper.verifyPin("4829", salt, hash))
    assertFalse(PinSecurityHelper.verifyPin("0000", salt, hash))
    assertFalse(PinSecurityHelper.verifyPin("", salt, hash))
  }

  @Test
  fun domainBlocklistMatcher_respectsAllowlistPriorityAndCategorization() {
    val feed = setOf("evil-phish.example")
    val customBlocked = setOf("custom-tracker.net")
    val customAllowed = setOf("sub.doubleclick.net")

    assertNull(
      DomainBlocklistMatcher.matchDomain(
        domain = "sub.doubleclick.net",
        downloadedPhishDomains = feed,
        customBlockedDomains = customBlocked,
        customAllowedDomains = customAllowed,
      )
    )

    assertEquals(
      TrackerCategory.ADS,
      DomainBlocklistMatcher.matchDomain(
        domain = "pagead2.googlesyndication.com",
        downloadedPhishDomains = feed,
        customBlockedDomains = customBlocked,
        customAllowedDomains = customAllowed,
      ),
    )

    assertEquals(
      TrackerCategory.PHISHING_MALWARE,
      DomainBlocklistMatcher.matchDomain(
        domain = "login.evil-phish.example",
        downloadedPhishDomains = feed,
        customBlockedDomains = customBlocked,
        customAllowedDomains = customAllowed,
      ),
    )

    assertEquals(
      TrackerCategory.ANALYTICS,
      DomainBlocklistMatcher.matchDomain(
        domain = "sub.custom-tracker.net",
        downloadedPhishDomains = feed,
        customBlockedDomains = customBlocked,
        customAllowedDomains = customAllowed,
      ),
    )
  }

  @Test
  fun linkHeuristicAnalyzer_flagsPhishingAndApkPatterns() {
    val suspicious = LinkHeuristicAnalyzer.analyze("http://paypal-verify-login.tk/update.apk")
    assertEquals(RiskLevel.HIGH, suspicious.riskLevel)
    assertTrue(suspicious.findings.any { it.contains("HTTP") })
    assertTrue(suspicious.findings.any { it.contains(".apk") })

    val rawIp = LinkHeuristicAnalyzer.analyze("http://192.168.1.50:8080/login")
    assertEquals(RiskLevel.HIGH, rawIp.riskLevel)
    assertTrue(rawIp.findings.any { it.contains("Raw IPv4") })

    val clean = LinkHeuristicAnalyzer.analyze("https://developer.android.com/guide")
    assertEquals(RiskLevel.LOW, clean.riskLevel)
  }

  @Test
  fun permissionRiskClassifier_mapsHighMediumLow() {
    assertEquals(
      RiskLevel.HIGH,
      PermissionRiskClassifier.classify(Manifest.permission.CAMERA, granted = true).riskLevel,
    )
    assertEquals(
      RiskLevel.MEDIUM,
      PermissionRiskClassifier.classify(Manifest.permission.ACCESS_FINE_LOCATION).riskLevel,
    )
    assertEquals(
      RiskLevel.LOW,
      PermissionRiskClassifier.classify(Manifest.permission.INTERNET).riskLevel,
    )
  }

  @Test
  fun dnsPacketCodec_parsesQueryAndBuildsNxdomainResponsePacket() {
    val rawPacket = buildSampleDnsQueryPacket("ads.doubleclick.net", txId = 0x1234)
    val parsed = DnsPacketCodec.parseIpv4UdpDnsPacket(rawPacket, rawPacket.size)
    assertNotNull(parsed)
    assertEquals("ads.doubleclick.net", parsed!!.queriedDomain)
    assertEquals(0x1234, parsed.dnsTransactionId)

    val blockedDns = DnsPacketCodec.buildBlockedDnsResponse(parsed.dnsPayload)
    // QR=1 (bit 7 of byte 2) and RCODE=3 (low nibble of byte 3)
    assertTrue((blockedDns[2].toInt() and 0x80) != 0)
    assertEquals(3, blockedDns[3].toInt() and 0x0F)

    val ipReply = DnsPacketCodec.buildIpv4UdpResponsePacket(parsed, blockedDns)
    // Swapped destination port should now equal original srcPort (54321)
    val replyDstPort = ((ipReply[22].toInt() and 0xFF) shl 8) or (ipReply[23].toInt() and 0xFF)
    assertEquals(54321, replyDstPort)
  }

  @Test
  fun arpAndCellAnalyzer_detectsSpoofingBaselineDriftAndDowngrade() {
    val arpRows =
      ArpAndCellAnalyzer.parseArpLines(
        listOf(
          "IP address       HW type     Flags       HW address            Mask     Device",
          "192.168.1.1      0x1         0x2         aa:bb:cc:dd:ee:01     *        wlan0",
          "192.168.1.99     0x1         0x2         aa:bb:cc:dd:ee:01     *        wlan0",
        )
      )
    val (dup, detail) = ArpAndCellAnalyzer.findDuplicateMacs(arpRows)
    assertTrue(dup)
    assertTrue(detail.contains("192.168.1.99"))

    val baseline =
      RouterBaseline(
        ssid = "HomeNet",
        gatewayIp = "192.168.1.1",
        gatewayMac = "aa:bb:cc:dd:ee:01",
        dnsServers = listOf("1.1.1.1"),
        savedAtMs = 1000L,
      )
    val warnings =
      ArpAndCellAnalyzer.compareWithBaseline(
        baseline = baseline,
        gatewayIp = "192.168.1.1",
        gatewayMac = "ff:ee:dd:cc:bb:aa",
        dnsServers = listOf("8.8.8.8"),
      )
    assertEquals(2, warnings.size)

    val prevCell =
      CellTowerSnapshot("1", "LTE (4G)", "310", "260", "1234", "9999", -85, 10_000L)
    val curCell =
      CellTowerSnapshot("2", "GSM (2G)", "310", "260", "1234", "1111", -70, 20_000L)
    val (suspicious, cellWarn) = ArpAndCellAnalyzer.detectSuspiciousCellTransition(prevCell, curCell)
    assertTrue(suspicious)
    assertTrue(cellWarn.contains("downgrade"))
  }

  @Test
  fun vpnCategoryAggregator_splitsPipedKeysIntoTrackerAndAppCategories() {
    val raw =
      mapOf(
        "ADS|Browsers" to 7L,
        "ADS|Social" to 3L,
        "ANALYTICS|Other Apps" to 4L,
        "PHISHING_MALWARE" to 2L,
      )
    val byTracker = VpnCategoryAggregator.aggregateTrackerCategories(raw)
    assertEquals(10L, byTracker[TrackerCategory.ADS])
    assertEquals(4L, byTracker[TrackerCategory.ANALYTICS])
    assertEquals(2L, byTracker[TrackerCategory.PHISHING_MALWARE])

    val byApp = VpnCategoryAggregator.aggregateAppCategories(raw)
    assertEquals(7L, byApp["Browsers"])
    assertEquals(4L, byApp["Other Apps"])
    assertEquals(3L, byApp["Social"])

    val legacyLogs =
      listOf(
        DnsLogEntry("1", "ads.example", "com.android.chrome", "Chrome", true, TrackerCategory.ADS, 1L),
        DnsLogEntry("2", "ok.example", "com.android.chrome", "Chrome", false, TrackerCategory.OTHER, 2L),
      )
    val fallbackApp = VpnCategoryAggregator.aggregateAppCategories(mapOf("ADS" to 1L), legacyLogs)
    assertEquals(1L, fallbackApp["Browsers"])
  }

  private fun buildSampleDnsQueryPacket(domain: String, txId: Int): ByteArray {
    val dnsOut = ByteArrayOutputStream()
    dnsOut.write((txId ushr 8) and 0xFF)
    dnsOut.write(txId and 0xFF)
    dnsOut.write(0x01); dnsOut.write(0x00) // RD=1
    dnsOut.write(0x00); dnsOut.write(0x01) // QDCOUNT=1
    dnsOut.write(0x00); dnsOut.write(0x00) // ANCOUNT
    dnsOut.write(0x00); dnsOut.write(0x00) // NSCOUNT
    dnsOut.write(0x00); dnsOut.write(0x00) // ARCOUNT
    domain.split('.').forEach { label ->
      dnsOut.write(label.length)
      dnsOut.write(label.toByteArray(Charsets.US_ASCII))
    }
    dnsOut.write(0x00)
    dnsOut.write(0x00); dnsOut.write(0x01) // QTYPE A
    dnsOut.write(0x00); dnsOut.write(0x01) // QCLASS IN
    val dnsBytes = dnsOut.toByteArray()

    val udpLen = 8 + dnsBytes.size
    val totalLen = 20 + udpLen
    val pkt = ByteArray(totalLen)
    pkt[0] = 0x45.toByte()
    pkt[2] = ((totalLen ushr 8) and 0xFF).toByte()
    pkt[3] = (totalLen and 0xFF).toByte()
    pkt[8] = 64
    pkt[9] = 17 // UDP
    System.arraycopy(InetAddress.getByName("10.254.0.1").address, 0, pkt, 12, 4)
    System.arraycopy(InetAddress.getByName("1.1.1.1").address, 0, pkt, 16, 4)

    // UDP header: srcPort 54321, dstPort 53
    pkt[20] = (54321 ushr 8).toByte()
    pkt[21] = (54321 and 0xFF).toByte()
    pkt[22] = 0
    pkt[23] = 53
    pkt[24] = (udpLen ushr 8).toByte()
    pkt[25] = (udpLen and 0xFF).toByte()
    System.arraycopy(dnsBytes, 0, pkt, 28, dnsBytes.size)
    return pkt
  }
}

package com.example

import com.example.domain.analyzer.BleDistanceEstimator
import com.example.domain.analyzer.PublicWifiShieldScorer
import com.example.domain.analyzer.SubnetHelper
import com.example.domain.analyzer.WifiSignalAnalyzer
import com.example.domain.model.DnsClassification
import com.example.domain.model.EncryptionType
import com.example.domain.model.ProximityTier
import com.example.domain.model.SignalTier
import com.example.notifications.ReminderNotificationHelper
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests covering GunzRadar deterministic signal, distance, shield scoring,
 * subnet helpers, and reminder scheduling calculations.
 */
class NetworkAnalyzersTest {

  @Test
  fun `frequencyToChannel maps 2_4 GHz, 5 GHz, and 6 GHz accurately`() {
    assertEquals(1, WifiSignalAnalyzer.frequencyToChannel(2412))
    assertEquals(6, WifiSignalAnalyzer.frequencyToChannel(2437))
    assertEquals(11, WifiSignalAnalyzer.frequencyToChannel(2462))
    assertEquals(14, WifiSignalAnalyzer.frequencyToChannel(2484))
    assertEquals(36, WifiSignalAnalyzer.frequencyToChannel(5180))
    assertEquals(149, WifiSignalAnalyzer.frequencyToChannel(5745))
    assertEquals(1, WifiSignalAnalyzer.frequencyToChannel(5955))
  }

  @Test
  fun `parseEncryption identifies WPA3, WPA2, WPA, WEP, and Open networks`() {
    assertEquals(EncryptionType.WPA3, WifiSignalAnalyzer.parseEncryption("[WPA2-SAE-CCMP][ESS]"))
    assertEquals(EncryptionType.WPA2, WifiSignalAnalyzer.parseEncryption("[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]"))
    assertEquals(EncryptionType.WPA, WifiSignalAnalyzer.parseEncryption("[WPA-PSK-TKIP][ESS]"))
    assertEquals(EncryptionType.WEP, WifiSignalAnalyzer.parseEncryption("[WEP][ESS]"))
    assertEquals(EncryptionType.OPEN, WifiSignalAnalyzer.parseEncryption("[ESS]"))
    assertEquals(EncryptionType.WPA3, WifiSignalAnalyzer.parseEncryption("", listOf(4)))
  }

  @Test
  fun `signalQualityPercent and classifySignal stay bounded`() {
    assertEquals(100, WifiSignalAnalyzer.signalQualityPercent(-30))
    assertEquals(0, WifiSignalAnalyzer.signalQualityPercent(-110))
    assertEquals(SignalTier.EXCELLENT, WifiSignalAnalyzer.classifySignal(-50))
    assertEquals(SignalTier.GOOD, WifiSignalAnalyzer.classifySignal(-65))
    assertEquals(SignalTier.FAIR, WifiSignalAnalyzer.classifySignal(-75))
    assertEquals(SignalTier.WEAK, WifiSignalAnalyzer.classifySignal(-92))
  }

  @Test
  fun `BLE distance estimator computes reasonable distances and proximity tiers`() {
    val closeMeters = BleDistanceEstimator.estimateDistanceMeters(rssiDbm = -59, txPowerDbm = -59)
    assertEquals(1.0, closeMeters, 0.05)
    assertEquals(ProximityTier.IMMEDIATE, BleDistanceEstimator.classifyProximity(closeMeters))

    val nearMeters = BleDistanceEstimator.estimateDistanceMeters(rssiDbm = -70, txPowerDbm = -59)
    assertTrue(nearMeters in 1.5..4.9)
    assertEquals(ProximityTier.NEAR, BleDistanceEstimator.classifyProximity(nearMeters))

    val farMeters = BleDistanceEstimator.estimateDistanceMeters(rssiDbm = -90, txPowerDbm = -59)
    assertTrue(farMeters >= 5.0)
    assertEquals(ProximityTier.FAR, BleDistanceEstimator.classifyProximity(farMeters))
  }

  @Test
  fun `PublicWifiShieldScorer rewards secure WPA3 + Private DNS + HTTPS and penalizes Open captive portals`() {
    val maxScore =
      PublicWifiShieldScorer.computeScore(
        encryption = EncryptionType.WPA3,
        captivePortalDetected = false,
        networkValidated = true,
        dnsClassification = DnsClassification.PRIVATE_ENCRYPTED,
        httpsHealthy = true,
      )
    assertEquals(100, maxScore)

    val riskyScore =
      PublicWifiShieldScorer.computeScore(
        encryption = EncryptionType.OPEN,
        captivePortalDetected = true,
        networkValidated = false,
        dnsClassification = DnsClassification.LOCAL_ROUTER_OR_ISP,
        httpsHealthy = false,
      )
    assertEquals(12, riskyScore)
  }

  @Test
  fun `DNS classifier distinguishes Private DNS, public resolvers, and router DNS`() {
    assertEquals(
      DnsClassification.PRIVATE_ENCRYPTED,
      PublicWifiShieldScorer.classifyDns(listOf("192.168.1.1"), privateDnsActive = true),
    )
    assertEquals(
      DnsClassification.KNOWN_PUBLIC_TRUSTED,
      PublicWifiShieldScorer.classifyDns(listOf("1.1.1.1"), privateDnsActive = false),
    )
    assertEquals(
      DnsClassification.LOCAL_ROUTER_OR_ISP,
      PublicWifiShieldScorer.classifyDns(listOf("192.168.1.1"), privateDnsActive = false),
    )
    assertEquals(
      DnsClassification.MISSING,
      PublicWifiShieldScorer.classifyDns(emptyList(), privateDnsActive = false),
    )
  }

  @Test
  fun `SubnetHelper converts little-endian IPv4, extracts prefix, and sanitizes IDs`() {
    // 192.168.1.1 in little-endian int = (1 shl 24) or (1 shl 16) or (168 shl 8) or 192
    val packed = (1 shl 24) or (1 shl 16) or (168 shl 8) or 192
    assertEquals("192.168.1.1", SubnetHelper.intIpToString(packed))
    assertEquals("192.168.1", SubnetHelper.subnetPrefixFromIp("192.168.1.42"))
    assertNull(SubnetHelper.subnetPrefixFromIp("not.an.ip"))
    assertEquals("dev_192_168_1_1", SubnetHelper.sanitizeDeviceId("192.168.1.1"))
  }

  @Test
  fun `reminder initial delay rolls over to next day when target hour passed`() {
    val now =
      Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 21)
        set(Calendar.MINUTE, 30)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
      }
    val delayMinutes = ReminderNotificationHelper.computeInitialDelayMinutes(20, now)
    assertEquals(22 * 60L + 30L, delayMinutes)
  }
}

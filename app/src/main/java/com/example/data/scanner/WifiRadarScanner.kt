package com.example.data.scanner

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.domain.analyzer.WifiSignalAnalyzer
import com.example.domain.model.WifiNetworkItem
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Hardware-backed Wi-Fi scanner using [WifiManager] and system scan result broadcasts.
 *
 * Compatible with Redmi Note 7 on Android 10 (API 29) through Android 16 (API 36).
 */
@Singleton
class WifiRadarScanner
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val wifiManager: WifiManager,
) {

  fun isWifiEnabled(): Boolean = runCatching { wifiManager.isWifiEnabled }.getOrDefault(false)

  /**
   * Triggers a foreground Wi-Fi scan and emits live updated [WifiNetworkItem] lists
   * whenever the system posts scan results or live RSSI values change.
   */
  @SuppressLint("MissingPermission")
  fun observeWifiScans(): Flow<List<WifiNetworkItem>> = callbackFlow {
    // Emit immediately from cached system scanResults so UI responds fast
    trySend(readCurrentScanResults())

    val receiver =
      object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
          if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
            trySend(readCurrentScanResults())
          }
        }
      }

    val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
    ContextCompat.registerReceiver(
      context,
      receiver,
      filter,
      ContextCompat.RECEIVER_EXPORTED,
    )

    val liveRefreshJob =
      launch {
        while (isActive) {
          @Suppress("DEPRECATION")
          runCatching { wifiManager.startScan() }
          trySend(readCurrentScanResults())
          delay(2500L)
        }
      }

    awaitClose {
      liveRefreshJob.cancel()
      runCatching { context.unregisterReceiver(receiver) }
    }
  }

  /**
   * Requests a manual scan refresh and returns the latest visible access points.
   */
  @SuppressLint("MissingPermission")
  fun triggerRefresh(): List<WifiNetworkItem> {
    @Suppress("DEPRECATION")
    runCatching { wifiManager.startScan() }
    return readCurrentScanResults()
  }

  @SuppressLint("MissingPermission")
  fun readCurrentScanResults(): List<WifiNetworkItem> {
    val results = runCatching { wifiManager.scanResults }.getOrNull().orEmpty()
    return results
      .map { sr -> mapScanResult(sr) }
      .sortedByDescending { it.signalDbm }
  }

  private fun mapScanResult(sr: ScanResult): WifiNetworkItem {
    val rawSsid =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        sr.wifiSsid?.toString()?.removeSurrounding("\"") ?: ""
      } else {
        @Suppress("DEPRECATION")
        sr.SSID ?: ""
      }
    val hidden = rawSsid.isBlank()
    val securityTypes =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        sr.securityTypes.toList()
      } else {
        emptyList()
      }
    val encryption = WifiSignalAnalyzer.parseEncryption(sr.capabilities ?: "", securityTypes)
    val channel = WifiSignalAnalyzer.frequencyToChannel(sr.frequency)
    return WifiNetworkItem(
      ssid = if (hidden) "" else rawSsid,
      bssid = sr.BSSID ?: "00:00:00:00:00:00",
      signalDbm = sr.level,
      channel = channel,
      frequencyMhz = sr.frequency,
      encryption = encryption,
      signalTier = WifiSignalAnalyzer.classifySignal(sr.level),
      signalPercent = WifiSignalAnalyzer.signalQualityPercent(sr.level),
      hiddenSsid = hidden,
      timestampMs = System.currentTimeMillis(),
    )
  }
}

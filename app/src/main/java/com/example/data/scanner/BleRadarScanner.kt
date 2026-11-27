package com.example.data.scanner

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import com.example.domain.analyzer.BleDistanceEstimator
import com.example.domain.analyzer.WifiSignalAnalyzer
import com.example.domain.model.BleDeviceItem
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Hardware-backed Bluetooth Low Energy (BLE) radar scanner using [BluetoothAdapter].
 *
 * Computes smoothed RSSI meters and approximate distance in meters using [BleDistanceEstimator].
 */
@Singleton
class BleRadarScanner
@Inject
constructor(
  private val bluetoothAdapter: BluetoothAdapter?,
) {

  fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

  fun isBluetoothEnabled(): Boolean = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)

  /**
   * Streams discovered BLE devices while collected, automatically stopping the hardware scan
   * when collection cancels.
   */
  @SuppressLint("MissingPermission")
  fun observeBleDevices(): Flow<List<BleDeviceItem>> = callbackFlow {
    val scanner = bluetoothAdapter?.bluetoothLeScanner
    if (scanner == null || !isBluetoothEnabled()) {
      trySend(emptyList())
      close()
      return@callbackFlow
    }

    val devices = ConcurrentHashMap<String, BleDeviceItem>()

    val callback =
      object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
          val item = mapResult(result)
          devices[item.address] = item
          trySend(devices.values.sortedByDescending { it.rssiDbm })
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
          results.forEach { result ->
            val item = mapResult(result)
            devices[item.address] = item
          }
          trySend(devices.values.sortedByDescending { it.rssiDbm })
        }

        override fun onScanFailed(errorCode: Int) {
          close(IllegalStateException("BLE scan failed with error code $errorCode"))
        }
      }

    val settings =
      ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()

    runCatching { scanner.startScan(null, settings, callback) }
      .onFailure { close(it) }

    awaitClose {
      runCatching { scanner.stopScan(callback) }
    }
  }

  @SuppressLint("MissingPermission")
  private fun mapResult(result: ScanResult): BleDeviceItem {
    val rawName =
      runCatching { result.scanRecord?.deviceName ?: result.device?.name }.getOrNull()?.trim().orEmpty()
    val txPower =
      when {
        result.txPower != ScanResult.TX_POWER_NOT_PRESENT && result.txPower in -100..20 ->
          result.txPower
        result.scanRecord?.txPowerLevel != null &&
          result.scanRecord!!.txPowerLevel in -100..20 -> result.scanRecord!!.txPowerLevel
        else -> -59
      }
    val distance = BleDistanceEstimator.estimateDistanceMeters(result.rssi, txPower)
    return BleDeviceItem(
      name = rawName,
      address = result.device?.address ?: "00:00:00:00:00:00",
      rssiDbm = result.rssi,
      txPowerDbm = txPower,
      estimatedDistanceMeters = distance,
      proximityTier = BleDistanceEstimator.classifyProximity(distance),
      signalPercent = WifiSignalAnalyzer.signalQualityPercent(result.rssi),
      unknownName = rawName.isBlank(),
      lastSeenMs = System.currentTimeMillis(),
    )
  }
}

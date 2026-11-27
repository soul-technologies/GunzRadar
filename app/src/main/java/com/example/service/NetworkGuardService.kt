package com.example.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.security.BlocklistRepository
import com.example.data.security.GuardEventsStore
import com.example.domain.analyzer.WifiSignalAnalyzer
import com.example.domain.model.EncryptionType
import com.example.notifications.ReminderNotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Background defensive Guard Foreground Service (`specialUse`) providing:
 * 1. Public Wi-Fi Auto-Prompt: posts an approval notification when joining an open or unknown
 *    Wi-Fi network (never activates VPN silently).
 * 2. USB Data / Accessory Warning: alerts when a USB data link or USB host accessory attaches.
 */
@AndroidEntryPoint
class NetworkGuardService : Service() {

  @Inject lateinit var connectivityManager: ConnectivityManager
  @Inject lateinit var wifiManager: WifiManager
  @Inject lateinit var guardEventsStore: GuardEventsStore
  @Inject lateinit var blocklistRepository: BlocklistRepository

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var lastPromptedSsid: String = ""
  private var lastUsbSignature: String = ""
  private var lastUsbTimestamp: Long = 0L

  private val networkCallback =
    object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        evaluateWifiConnection(network)
      }

      override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
        if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
          evaluateWifiConnection(network, networkCapabilities)
        }
      }

      override fun onLost(network: Network) {
        lastPromptedSsid = ""
      }
    }

  private val usbReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
          ACTION_USB_STATE -> {
            val connected = intent.getBooleanExtra("connected", false)
            if (!connected) return
            val modes =
              buildList {
                if (intent.getBooleanExtra("mtp", false)) add("MTP File Transfer")
                if (intent.getBooleanExtra("ptp", false)) add("PTP Camera")
                if (intent.getBooleanExtra("adb", false)) add("ADB Debug")
                if (intent.getBooleanExtra("rndis", false)) add("USB Tethering")
                if (intent.getBooleanExtra("accessory", false)) add("USB Accessory")
              }
            val modeSummary = if (modes.isEmpty()) "Charging / USB Link" else modes.joinToString(", ")
            if (modes.isNotEmpty()) {
              recordAndWarnUsb(
                summary = getString(R.string.usb_warning_data_detected, modeSummary),
                flags = modeSummary,
              )
            }
          }
          UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
            recordAndWarnUsb(
              summary = getString(R.string.usb_warning_device_attached),
              flags = "USB Host Device",
            )
          }
          UsbManager.ACTION_USB_ACCESSORY_ATTACHED -> {
            recordAndWarnUsb(
              summary = getString(R.string.usb_warning_accessory_attached),
              flags = "USB Accessory",
            )
          }
        }
      }
    }

  override fun onCreate() {
    super.onCreate()
    startForegroundGuard()
    guardEventsStore.setGuardServiceRunning(true)

    val req =
      NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        .build()
    runCatching { connectivityManager.registerNetworkCallback(req, networkCallback) }

    val filter =
      IntentFilter().apply {
        addAction(ACTION_USB_STATE)
        addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        addAction(UsbManager.ACTION_USB_ACCESSORY_ATTACHED)
      }
    ContextCompat.registerReceiver(this, usbReceiver, filter, ContextCompat.RECEIVER_EXPORTED)

    // Refresh phishing feed daily in the guard cycle (offline-safe)
    scope.launch {
      while (isActive) {
        blocklistRepository.refreshFeedFromNetwork()
        delay(TimeUnit.HOURS.toMillis(24))
      }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }
    return START_STICKY
  }

  private fun startForegroundGuard() {
    val notification =
      ReminderNotificationHelper.buildForegroundNotification(
        context = this,
        title = getString(R.string.guard_notif_title),
        text = getString(R.string.guard_notif_body),
        navTarget = ReminderNotificationHelper.NAV_PUBLIC_WIFI_PROMPT,
      )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    } else {
      startForeground(NOTIF_ID, notification)
    }
  }

  @SuppressLint("MissingPermission")
  private fun evaluateWifiConnection(
    network: Network,
    knownCaps: NetworkCapabilities? = null,
  ) {
    val caps = knownCaps ?: connectivityManager.getNetworkCapabilities(network) ?: return
    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return

    val wifiInfo: WifiInfo? =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (caps.transportInfo as? WifiInfo) ?: runCatching {
          @Suppress("DEPRECATION")
          wifiManager.connectionInfo
        }.getOrNull()
      } else {
        @Suppress("DEPRECATION")
        runCatching { wifiManager.connectionInfo }.getOrNull()
      }

    val ssid =
      wifiInfo?.ssid?.removeSurrounding("\"")?.takeUnless {
        it.isBlank() || it == "<unknown ssid>"
      } ?: getString(R.string.wifi_hidden_ssid)

    if (ssid == lastPromptedSsid) return

    val trusted = guardEventsStore.trustedSsids.value.contains(ssid)
    val encryption = detectEncryption(wifiInfo)
    val captive = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)

    val isOpenOrLegacy =
      encryption == EncryptionType.OPEN ||
        encryption == EncryptionType.WEP ||
        encryption == EncryptionType.WPA

    if (isOpenOrLegacy || captive || !trusted) {
      lastPromptedSsid = ssid
      val reason =
        when {
          encryption == EncryptionType.OPEN -> getString(R.string.guard_reason_open_wifi)
          captive -> getString(R.string.guard_reason_captive)
          isOpenOrLegacy -> getString(R.string.guard_reason_weak_enc, encryption.label)
          else -> getString(R.string.guard_reason_unknown_net)
        }
      ReminderNotificationHelper.showPublicWifiPrompt(this, ssid, reason)
    }
  }

  @SuppressLint("MissingPermission")
  private fun detectEncryption(wifiInfo: WifiInfo?): EncryptionType {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wifiInfo != null) {
      val mapped = WifiSignalAnalyzer.parseEncryption("", listOf(wifiInfo.currentSecurityType))
      if (mapped != EncryptionType.UNKNOWN) return mapped
    }
    val bssid = wifiInfo?.bssid ?: return EncryptionType.UNKNOWN
    val match =
      runCatching { wifiManager.scanResults }.getOrNull()
        ?.firstOrNull { it.BSSID.equals(bssid, ignoreCase = true) }
        ?: return EncryptionType.UNKNOWN
    val secTypes =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) match.securityTypes.toList()
      else emptyList()
    return WifiSignalAnalyzer.parseEncryption(match.capabilities ?: "", secTypes)
  }

  private fun recordAndWarnUsb(summary: String, flags: String) {
    val now = System.currentTimeMillis()
    if (flags == lastUsbSignature && now - lastUsbTimestamp < 4000L) return
    lastUsbSignature = flags
    lastUsbTimestamp = now
    guardEventsStore.addUsbAlert(summary = summary, modeFlags = flags)
    ReminderNotificationHelper.showUsbWarning(this, summary)
  }

  override fun onDestroy() {
    guardEventsStore.setGuardServiceRunning(false)
    runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
    runCatching { unregisterReceiver(usbReceiver) }
    scope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    private const val NOTIF_ID = 8102
    private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
    const val ACTION_START = "com.example.service.GUARD_START"
    const val ACTION_STOP = "com.example.service.GUARD_STOP"

    fun start(context: Context) {
      val intent = Intent(context, NetworkGuardService::class.java).setAction(ACTION_START)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, NetworkGuardService::class.java))
    }
  }
}

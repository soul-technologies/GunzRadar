package com.example.data.scanner

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.example.domain.analyzer.SubnetHelper
import com.example.domain.model.LanDeviceItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Result of a defensive local Wi-Fi LAN scan on the user's own home subnet.
 */
data class LanScanSnapshot(
  val connectedToWifi: Boolean,
  val localIp: String,
  val gatewayIp: String,
  val subnetLabel: String,
  val devices: List<LanDeviceItem>,
)

/**
 * Discovers active devices on the user's own Wi-Fi `/24` LAN using:
 * 1. Android [ConnectivityManager] `LinkProperties` + [WifiManager] gateway info
 * 2. `/proc/net/arp` neighbor table when permitted (works on Android 10 / Redmi Note 7)
 * 3. mDNS / DNS-SD [NsdManager] discovery for friendly names
 * 4. Bounded parallel reachability probes (`InetAddress.isReachable` + common local service ports)
 */
@Singleton
class LanNetworkScanner
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val connectivityManager: ConnectivityManager,
  private val wifiManager: WifiManager,
  private val nsdManager: NsdManager?,
) {

  suspend fun scanLocalNetwork(): LanScanSnapshot = withContext(Dispatchers.IO) {
    val activeNetwork = connectivityManager.activeNetwork
    val capabilities = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
    val linkProps = activeNetwork?.let { connectivityManager.getLinkProperties(it) }

    val onWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    if (!onWifi || linkProps == null) {
      return@withContext LanScanSnapshot(
        connectedToWifi = false,
        localIp = "",
        gatewayIp = "",
        subnetLabel = "-",
        devices = emptyList(),
      )
    }

    val localIp =
      linkProps.linkAddresses
        .map { it.address }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { !it.isLoopbackAddress }
        ?.hostAddress
        ?: run {
          @Suppress("DEPRECATION")
          SubnetHelper.intIpToString(wifiManager.dhcpInfo?.ipAddress ?: 0)
        }

    val gatewayIp =
      linkProps.routes
        .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
        ?.gateway
        ?.hostAddress
        ?: run {
          @Suppress("DEPRECATION")
          SubnetHelper.intIpToString(wifiManager.dhcpInfo?.gateway ?: 0)
        }

    val prefix = SubnetHelper.subnetPrefixFromIp(localIp)
    if (prefix == null) {
      return@withContext LanScanSnapshot(
        connectedToWifi = true,
        localIp = localIp,
        gatewayIp = gatewayIp,
        subnetLabel = localIp.ifBlank { "-" },
        devices = emptyList(),
      )
    }

    val foundDevices = ConcurrentHashMap<String, LanDeviceItem>()
    // Add phone itself
    if (localIp.isNotBlank()) {
      foundDevices[localIp] =
        LanDeviceItem(
          ipAddress = localIp,
          deviceName = android.os.Build.MODEL ?: "Android Device",
          gateway = false,
          currentDevice = true,
          reachabilityMs = 0L,
        )
    }

    // Read /proc/net/arp when accessible (Android 10 / API 29 permits reading ARP table)
    readArpEntries().forEach { ip ->
      if (ip.startsWith("$prefix.")) {
        foundDevices.putIfAbsent(
          ip,
          LanDeviceItem(
            ipAddress = ip,
            deviceName = resolveHostname(ip),
            gateway = ip == gatewayIp,
            currentDevice = ip == localIp,
          ),
        )
      }
    }

    // Start short mDNS discovery for friendly names
    val mdnsNames = ConcurrentHashMap<String, String>()
    val listeners = startNsdDiscovery(mdnsNames)

    try {
      // Bounded parallel sweep of key hosts + full /24 subnet
      val semaphore = Semaphore(32)
      coroutineScope {
        val candidates = (1..254).map { "$prefix.$it" }
        candidates
          .map { ip ->
            async {
              if (ip == localIp) return@async
              semaphore.withPermit {
                val start = System.currentTimeMillis()
                val reachable = probeHost(ip)
                if (reachable || ip == gatewayIp) {
                  val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                  val hostName = mdnsNames[ip] ?: resolveHostname(ip)
                  foundDevices[ip] =
                    LanDeviceItem(
                      ipAddress = ip,
                      deviceName = hostName,
                      gateway = ip == gatewayIp,
                      currentDevice = false,
                      reachabilityMs = if (reachable) rtt else null,
                    )
                }
              }
            }
          }
          .awaitAll()
      }
      // Give mDNS a brief moment to attach friendly names
      delay(250)
      mdnsNames.forEach { (ip, friendly) ->
        foundDevices[ip]?.let { existing ->
          if (existing.deviceName == ip || existing.deviceName.isBlank()) {
            foundDevices[ip] = existing.copy(deviceName = friendly)
          }
        }
      }
    } finally {
      listeners.forEach { listener ->
        runCatching { nsdManager?.stopServiceDiscovery(listener) }
      }
    }

    val sorted =
      foundDevices.values.sortedWith(
        compareByDescending<LanDeviceItem> { it.currentDevice }
          .thenByDescending { it.gateway }
          .thenBy { ipSortKey(it.ipAddress) }
      )

    LanScanSnapshot(
      connectedToWifi = true,
      localIp = localIp,
      gatewayIp = gatewayIp,
      subnetLabel = "$prefix.0/24",
      devices = sorted,
    )
  }

  private fun probeHost(ip: String): Boolean {
    val reachable =
      runCatching { InetAddress.getByName(ip).isReachable(220) }.getOrDefault(false)
    if (reachable) return true

    val commonPorts = intArrayOf(80, 443, 53, 8080, 5353)
    for (port in commonPorts) {
      val open =
        runCatching {
          Socket().use { socket ->
            socket.connect(InetSocketAddress(ip, port), 140)
            true
          }
        }.getOrDefault(false)
      if (open) return true
    }
    return false
  }

  private fun resolveHostname(ip: String): String {
    return runCatching {
      val addr = InetAddress.getByName(ip)
      val host = addr.canonicalHostName
      if (host.isNullOrBlank() || host == ip) ip else host
    }.getOrDefault(ip)
  }

  private fun readArpEntries(): List<String> {
    return runCatching {
      val file = File("/proc/net/arp")
      if (!file.exists() || !file.canRead()) return emptyList()
      file.readLines().drop(1).mapNotNull { line ->
        val cols = line.trim().split(Regex("\\s+"))
        if (cols.size >= 4 && cols[2] != "0x0") cols[0] else null
      }
    }.getOrDefault(emptyList())
  }

  private fun startNsdDiscovery(
    mdnsNames: ConcurrentHashMap<String, String>,
  ): List<NsdManager.DiscoveryListener> {
    val manager = nsdManager ?: return emptyList()
    val serviceTypes = listOf("_http._tcp.", "_ipp._tcp.", "_googlecast._tcp.")
    val activeListeners = mutableListOf<NsdManager.DiscoveryListener>()
    for (type in serviceTypes) {
      val listener =
        object : NsdManager.DiscoveryListener {
          override fun onDiscoveryStarted(regType: String) {}
          override fun onServiceFound(service: NsdServiceInfo) {
            @Suppress("DEPRECATION")
            runCatching {
              manager.resolveService(
                service,
                object : NsdManager.ResolveListener {
                  override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                  override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    val host = serviceInfo.host?.hostAddress ?: return
                    val name = serviceInfo.serviceName?.takeIf { it.isNotBlank() } ?: return
                    mdnsNames[host] = name
                  }
                },
              )
            }
          }

          override fun onServiceLost(service: NsdServiceInfo) {}
          override fun onDiscoveryStopped(serviceType: String) {}
          override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
          override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
      runCatching {
        manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
        activeListeners.add(listener)
      }
    }
    return activeListeners
  }

  private fun ipSortKey(ip: String): Int {
    val lastOctet = ip.substringAfterLast('.').toIntOrNull() ?: 999
    return lastOctet
  }
}

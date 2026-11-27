package com.example.vpn

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import android.util.Log
import com.example.R
import com.example.data.security.BlocklistRepository
import com.example.data.security.VpnStatsStore
import com.example.domain.analyzer.DnsPacketCodec
import com.example.domain.model.TrackerCategory
import com.example.notifications.ReminderNotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Local rootless VpnService DNS blocker & per-app DNS observer.
 *
 * Routes system DNS queries (`10.254.0.1/32`) through a local TUN interface so GunzRadar
 * can block known tracker/phishing domains and attribute DNS queries to apps via
 * Android 10's `ConnectivityManager.getConnectionOwnerUid` — without root and without
 * intercepting encrypted HTTPS payloads.
 */
@AndroidEntryPoint
class GunzRadarDnsVpnService : VpnService() {

  @Inject lateinit var blocklistRepository: BlocklistRepository
  @Inject lateinit var vpnStatsStore: VpnStatsStore
  @Inject lateinit var connectivityManager: ConnectivityManager

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var vpnLoopJob: Job? = null
  private var tunInterface: ParcelFileDescriptor? = null
  private val writeLock = Any()

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopVpnAndSelf()
      return Service.START_NOT_STICKY
    }

    startAsForeground()
    startTunnel()
    return Service.START_STICKY
  }

  private fun startAsForeground() {
    val notification =
      ReminderNotificationHelper.buildForegroundNotification(
        context = this,
        title = getString(R.string.vpn_notif_title),
        text = getString(R.string.vpn_notif_body),
        navTarget = ReminderNotificationHelper.NAV_PUBLIC_WIFI_PROMPT,
      )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    } else {
      startForeground(NOTIF_ID, notification)
    }
  }

  private fun startTunnel() {
    if (vpnLoopJob?.isActive == true && tunInterface != null) return

    val builder =
      Builder()
        .setSession("GunzRadar DNS Shield")
        .setMtu(1500)
        .addAddress("10.254.0.2", 32)
        .addDnsServer("10.254.0.1")
        .addRoute("10.254.0.1", 32)
    runCatching { builder.addDisallowedApplication(packageName) }

    val pfd = builder.establish()
    if (pfd == null) {
      Log.w(TAG, "VpnService.Builder.establish() returned null (missing VPN consent)")
      stopVpnAndSelf()
      return
    }

    tunInterface = pfd
    vpnStatsStore.setVpnActive(true)

    vpnLoopJob =
      serviceScope.launch {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buffer = ByteArray(4096)

        while (isActive) {
          val len =
            try {
              input.read(buffer)
            } catch (e: Exception) {
              break
            }
          if (len <= 0) continue

          val packetCopy = buffer.copyOf(len)
          val query = DnsPacketCodec.parseIpv4UdpDnsPacket(packetCopy, len) ?: continue
          launch {
            handleDnsQuery(query, output)
          }
        }
      }
  }

  private fun handleDnsQuery(
    query: DnsPacketCodec.ParsedUdpDnsQuery,
    output: FileOutputStream,
  ) {
    val (pkgName, appLabel) = resolveAppForQuery(query)
    val matchedCat = blocklistRepository.matchDomain(query.queriedDomain)

    if (matchedCat != null) {
      vpnStatsStore.recordDnsEvent(
        domain = query.queriedDomain,
        packageName = pkgName,
        appName = appLabel,
        blocked = true,
        category = matchedCat,
      )
      val dnsResp = DnsPacketCodec.buildBlockedDnsResponse(query.dnsPayload)
      val ipResp = DnsPacketCodec.buildIpv4UdpResponsePacket(query, dnsResp)
      writePacket(output, ipResp)
      return
    }

    vpnStatsStore.recordDnsEvent(
      domain = query.queriedDomain,
      packageName = pkgName,
      appName = appLabel,
      blocked = false,
      category = TrackerCategory.OTHER,
    )

    val upstreamDns = forwardToUpstreamDns(query.dnsPayload) ?: return
    val ipResp = DnsPacketCodec.buildIpv4UdpResponsePacket(query, upstreamDns)
    writePacket(output, ipResp)
  }

  private fun writePacket(output: FileOutputStream, packet: ByteArray) {
    synchronized(writeLock) {
      runCatching { output.write(packet) }
    }
  }

  private fun forwardToUpstreamDns(dnsQueryPayload: ByteArray): ByteArray? {
    val upstreams = listOf("1.1.1.1", "8.8.8.8")
    for (server in upstreams) {
      var socket: DatagramSocket? = null
      try {
        socket = DatagramSocket()
        if (!protect(socket)) {
          socket.close()
          continue
        }
        socket.soTimeout = 2500
        val addr = InetAddress.getByName(server)
        val req = DatagramPacket(dnsQueryPayload, dnsQueryPayload.size, addr, 53)
        socket.send(req)

        val respBuf = ByteArray(2048)
        val respPacket = DatagramPacket(respBuf, respBuf.size)
        socket.receive(respPacket)
        return respBuf.copyOf(respPacket.length)
      } catch (_: Exception) {
        // try fallback upstream
      } finally {
        runCatching { socket?.close() }
      }
    }
    return null
  }

  private fun resolveAppForQuery(query: DnsPacketCodec.ParsedUdpDnsQuery): Pair<String, String> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val uid =
        runCatching {
          val local = InetSocketAddress(DnsPacketCodec.bytesToInetAddress(query.srcIp), query.srcPort)
          val remote = InetSocketAddress(DnsPacketCodec.bytesToInetAddress(query.dstIp), query.dstPort)
          connectivityManager.getConnectionOwnerUid(OsConstants.IPPROTO_UDP, local, remote)
        }.getOrDefault(-1)

      if (uid > 0) {
        val packages = packageManager.getPackagesForUid(uid)
        val pkg = packages?.firstOrNull()
        if (!pkg.isNullOrBlank()) {
          val label =
            runCatching {
              val ai = packageManager.getApplicationInfo(pkg, 0)
              packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(pkg)
          return pkg to label
        }
      }
    }
    return "android.system" to getString(R.string.vpn_unknown_app)
  }

  private fun stopVpnAndSelf() {
    vpnLoopJob?.cancel()
    vpnLoopJob = null
    runCatching { tunInterface?.close() }
    tunInterface = null
    vpnStatsStore.setVpnActive(false)
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onRevoke() {
    stopVpnAndSelf()
    super.onRevoke()
  }

  override fun onDestroy() {
    vpnLoopJob?.cancel()
    runCatching { tunInterface?.close() }
    vpnStatsStore.setVpnActive(false)
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val TAG = "GunzDnsVpn"
    private const val NOTIF_ID = 8101
    const val ACTION_START = "com.example.vpn.START"
    const val ACTION_STOP = "com.example.vpn.STOP"

    fun start(context: Context) {
      val intent = Intent(context, GunzRadarDnsVpnService::class.java).setAction(ACTION_START)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      val intent = Intent(context, GunzRadarDnsVpnService::class.java).setAction(ACTION_STOP)
      context.startService(intent)
    }
  }
}

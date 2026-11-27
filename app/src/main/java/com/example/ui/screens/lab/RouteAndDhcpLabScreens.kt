package com.example.ui.screens.lab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.HonestLimitationBanner
import com.example.ui.components.RiskBadgeChip
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.DeviceCryptoLabViewModel
import com.example.util.BidiUtils

@Composable
fun PingTraceConnsLabScreen(
  prefillTarget: String?,
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: DeviceCryptoLabViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val vpnStats by viewModel.vpnSnapshot.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current

  LaunchedEffect(prefillTarget) {
    if (!prefillTarget.isNullOrBlank()) {
      viewModel.setRouteTargetHost(prefillTarget)
    }
  }

  val shareText =
    state.routeResult?.let { r ->
      buildString {
        appendLine("GunzRadar Ping/Traceroute & Own Connections")
        appendLine("Active Interface: ${r.activeInterfaceSummary}")
        r.pingResult?.let { p ->
          appendLine("Ping ${p.host} (${p.resolvedIp}): ${p.packetsReceived}/${p.packetsSent} received, avg=${p.avgRttMs ?: "-"} ms")
        }
        if (r.tracerouteHops.isNotEmpty()) {
          appendLine("Traceroute Hops:")
          r.tracerouteHops.forEach { h -> appendLine("  #${h.hopNumber}: ${h.hopIp} (${h.rttMs})") }
        }
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool9_title),
    explanationText = stringResource(R.string.tool9_explain),
    shareText = shareText,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      LabSectionCard {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
          shape = MaterialTheme.shapes.small,
        ) {
          Text(
            text = stringResource(R.string.tool9_own_only_badge),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().padding(8.dp),
          )
        }

        OutlinedTextField(
          value = state.routeTargetHost,
          onValueChange = viewModel::setRouteTargetHost,
          label = { Text(stringResource(R.string.tool9_host_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("route_host_input"),
        )

        if (!state.routeError.isNullOrBlank()) {
          Text(
            text = BidiUtils.ltrIsolate(state.routeError.orEmpty()),
            style = MaterialTheme.typography.bodySmall,
            color = extended.risk,
          )
        }

        Button(
          onClick = { viewModel.runPingAndTraceroute(includeTraceroute = true) },
          enabled = !state.routeRunning && state.routeTargetHost.isNotBlank(),
          modifier = Modifier.fillMaxWidth().testTag("route_run_btn"),
        ) {
          if (state.routeRunning) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(8.dp))
          }
          Text(
            text =
              if (state.routeRunning) stringResource(R.string.seclab_running)
              else stringResource(R.string.tool9_ping_trace_btn),
          )
        }

        OutlinedButton(
          onClick = viewModel::refreshOwnDeviceConnections,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(text = stringResource(R.string.tool9_refresh_sockets_btn))
        }
      }
    }

    state.routeResult?.let { res ->
      res.pingResult?.let { p ->
        item {
          LabSectionCard {
            Text(
              text = BidiUtils.ltrIsolate("Ping: ${p.host} (${p.resolvedIp})"),
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = BidiUtils.ltrIsolate("Rx ${p.packetsReceived}/${p.packetsSent} • avg=${p.avgRttMs?.let { "$it ms" } ?: "-"}"),
              style = MaterialTheme.typography.bodySmall,
              color = if (p.reachable) extended.safe else extended.risk,
            )
            if (p.rawOutput.isNotBlank()) {
              Text(
                text = BidiUtils.ltrIsolate(p.rawOutput),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      if (res.tracerouteHops.isNotEmpty()) {
        item {
          LabSectionCard {
            Text(text = stringResource(R.string.tool9_traceroute_header), style = MaterialTheme.typography.titleMedium)
            res.tracerouteHops.forEach { hop ->
              Text(
                text = BidiUtils.ltrIsolate("${hop.hopNumber}. ${hop.hopIp}  (${hop.rttMs})"),
                style = MaterialTheme.typography.bodySmall,
                color = if (hop.timedOut) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }

      item {
        LabSectionCard {
          Text(text = stringResource(R.string.tool9_own_only_badge), style = MaterialTheme.typography.titleSmall)
          Text(
            text = BidiUtils.ltrIsolate(res.activeInterfaceSummary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text =
              stringResource(
                R.string.tool9_vpn_dns_count,
                BidiUtils.ltrIsolate(vpnStats.queriesTodayTotal.toString()),
                BidiUtils.ltrIsolate(vpnStats.blockedTodayTotal.toString()),
              ),
            style = MaterialTheme.typography.labelSmall,
          )
          HonestLimitationBanner(text = res.ownSocketsNote)
          res.ownSockets.take(30).forEach { sock ->
            Text(
              text = BidiUtils.ltrIsolate("${sock.protocol} ${sock.stateLabel} | ${sock.localEndpoint} -> ${sock.remoteEndpoint} (${sock.appLabel})"),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
fun RogueDhcpArpLabScreen(
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: DeviceCryptoLabViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current

  LaunchedEffect(Unit) {
    if (state.dhcpReport == null) {
      viewModel.runRogueDhcpAndArpCheck()
    }
  }

  val shareText =
    state.dhcpReport?.let { r ->
      buildString {
        appendLine("GunzRadar Rogue DHCP / ARP Audit: ${r.ssid}")
        appendLine("Local IP: ${r.localIp} | Gateway: ${r.gatewayIp} (MAC ${r.gatewayMac}) | DHCP Server: ${r.dhcpServerIp}")
        appendLine("DNS: ${r.dnsServers.joinToString()} | Lease: ${r.leaseDurationSec}s")
        appendLine("ARP Entries: ${r.arpEntries.size}")
        r.arpEntries.forEach { a -> appendLine("  ${a.ip} -> ${a.mac} (${a.iface})") }
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool10_title),
    explanationText = stringResource(R.string.tool10_explain),
    shareText = shareText,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      Button(
        onClick = viewModel::runRogueDhcpAndArpCheck,
        enabled = !state.dhcpChecking,
        modifier = Modifier.fillMaxWidth().testTag("dhcp_arp_run_btn"),
      ) {
        if (state.dhcpChecking) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text = stringResource(R.string.tool10_run_btn))
      }
    }

    state.dhcpReport?.let { rep ->
      item {
        HonestLimitationBanner(text = rep.honestAndroid10Note)
      }

      if (!rep.connectedToWifi) {
        item {
          LabSectionCard {
            Text(
              text = stringResource(R.string.shield_not_on_wifi),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        item {
          LabSectionCard {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = BidiUtils.ltrIsolate(rep.ssid),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              RiskBadgeChip(riskLevel = rep.riskLevel)
            }
            Text(
              text = BidiUtils.ltrIsolate("Local IP: ${rep.localIp}\nGateway: ${rep.gatewayIp} (MAC: ${rep.gatewayMac.ifBlank { "Unavailable" }})\nDHCP Server: ${rep.dhcpServerIp.ifBlank { "-" }}\nLease: ${rep.leaseDurationSec}s\nDNS: ${rep.dnsServers.joinToString()}"),
              style = MaterialTheme.typography.bodySmall,
            )
            rep.duplicateMacWarnings.forEach { warn ->
              Text(
                text = "• ${BidiUtils.ltrIsolate(warn)}",
                style = MaterialTheme.typography.bodySmall,
                color = extended.risk,
              )
            }
            rep.baselineWarnings.forEach { warn ->
              Text(
                text = "• ${BidiUtils.ltrIsolate(warn)}",
                style = MaterialTheme.typography.bodySmall,
                color = extended.risk,
              )
            }
          }
        }

        if (rep.arpEntries.isNotEmpty()) {
          item {
            Text(
              text = BidiUtils.ltrIsolate("/proc/net/arp (${rep.arpEntries.size})"),
              style = MaterialTheme.typography.titleMedium,
            )
          }
          items(rep.arpEntries, key = { "${it.ip}_${it.mac}" }) { arp ->
            LabSectionCard {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(text = BidiUtils.formatNetworkId(arp.ip), style = MaterialTheme.typography.titleSmall)
                Text(
                  text = BidiUtils.formatNetworkId(arp.mac),
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }
        }
      }
    }
  }
}

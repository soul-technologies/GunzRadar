package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.MacPrivacyState
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.HonestLimitationBanner
import com.example.ui.components.RiskBadgeChip
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.NetworkToolsAndAcademyViewModel
import com.example.util.BidiUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkToolsScreen(
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  val viewModel: NetworkToolsAndAcademyViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val extended = LocalGunzRadarColors.current
  var showBaselineConfirm by remember { mutableStateOf(false) }
  var expandedHost by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(Unit) {
    viewModel.runAllNetworkChecks()
  }

  LaunchedEffect(state.statusMessage) {
    if (state.statusMessage == "BASELINE_SAVED") {
      onShowSnackbar(context.getString(R.string.snack_baseline_saved))
      viewModel.clearMessage()
    }
  }

  PullToRefreshBox(
    isRefreshing = state.runningRouter || state.runningMitm,
    onRefresh = {
      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
      viewModel.runAllNetworkChecks()
    },
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
          ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("nettools_back_button")) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
              )
            }
            Text(
              text = stringResource(R.string.nettools_title),
              style = MaterialTheme.typography.titleLarge,
            )
          }
          OutlinedButton(
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              viewModel.runAllNetworkChecks()
            },
            enabled = !state.runningRouter && !state.runningMitm,
          ) {
            if (state.runningRouter || state.runningMitm) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
              Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(R.string.action_scan))
          }
        }
      }

      // Feature 12: Router Guard
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = MaterialTheme.shapes.large,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Filled.Router, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                  text = stringResource(R.string.router_guard_title),
                  style = MaterialTheme.typography.titleMedium,
                )
              }
              state.routerReport?.let { RiskBadgeChip(riskLevel = it.riskLevel) }
            }

            state.routerReport?.let { r ->
              if (!r.connectedToWifi) {
                Text(
                  text = stringResource(R.string.shield_not_on_wifi),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              } else {
                Text(
                  text =
                    stringResource(
                      R.string.router_ssid_gw_line,
                      BidiUtils.ltrIsolate(r.ssid),
                      BidiUtils.formatNetworkId(r.gatewayIp),
                      BidiUtils.formatNetworkId(r.gatewayMac.ifBlank { "?" }),
                    ),
                  style = MaterialTheme.typography.bodySmall,
                )
                Text(
                  text =
                    stringResource(
                      R.string.router_dns_arp_line,
                      BidiUtils.ltrIsolate(r.dnsServers.joinToString()),
                      BidiUtils.ltrIsolate(r.arpEntriesCount.toString()),
                    ),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                )
                if (r.duplicateMacDetected) {
                  Text(
                    text = stringResource(R.string.router_arp_dup_warn, BidiUtils.ltrIsolate(r.duplicateMacDetail)),
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.risk,
                  )
                }
                if (r.dnsHijackSuspected) {
                  Text(
                    text = BidiUtils.ltrIsolate(r.dnsHijackDetail),
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.risk,
                  )
                }
                if (r.arpEntriesCount == 0 && r.gatewayMac.isBlank()) {
                  HonestLimitationBanner(text = stringResource(R.string.router_arp_android11_note))
                }
                r.changeWarnings.forEach { warn ->
                  Text(
                    text = "• ${BidiUtils.ltrIsolate(warn)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.risk,
                  )
                }
                Button(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showBaselineConfirm = true
                  },
                  modifier = Modifier.fillMaxWidth().testTag("router_save_baseline_btn"),
                ) {
                  Text(text = stringResource(R.string.router_save_baseline_btn))
                }
              }
            }
          }
        }
      }

      // Feature 16: HTTPS Cert / MITM & User CA Checker
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = extended.safe)
              Text(text = stringResource(R.string.mitm_title), style = MaterialTheme.typography.titleMedium)
            }

            state.mitmReport?.let { mitm ->
              Text(
                text = stringResource(R.string.mitm_user_cas, mitm.userInstalledCas.size),
                style = MaterialTheme.typography.labelMedium,
                color = if (mitm.userInstalledCas.isNotEmpty()) extended.risk else extended.safe,
              )
              mitm.userInstalledCas.forEach { ca ->
                Text(
                  text = "• ${BidiUtils.ltrIsolate(ca)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = extended.risk,
                )
              }
              mitm.hostChecks.forEach { host ->
                val expanded = expandedHost == host.host
                Surface(
                  color = MaterialTheme.colorScheme.surface,
                  shape = MaterialTheme.shapes.small,
                  modifier =
                    Modifier.fillMaxWidth()
                      .animateContentSize(animationSpec = spring())
                      .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        expandedHost = if (expanded) null else host.host
                      },
                ) {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Text(
                      text = "${BidiUtils.ltrIsolate(host.host)} (${BidiUtils.ltrIsolate(host.tlsProtocol)})",
                      style = MaterialTheme.typography.titleSmall,
                      color = if (host.expectedOrgMatched && host.validNow) extended.safe else extended.risk,
                    )
                    Text(
                      text = BidiUtils.ltrIsolate(host.note),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AnimatedVisibility(visible = expanded) {
                      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                          text = BidiUtils.ltrIsolate(host.issuerName),
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (host.spkiSha256.isNotBlank()) {
                          Text(
                            text = stringResource(R.string.mitm_spki_prefix, BidiUtils.ltrIsolate("${host.spkiSha256.take(24)}…")),
                            style = MaterialTheme.typography.labelSmall,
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
        }
      }

      // Feature 17: MAC Randomization Helper
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Text(text = stringResource(R.string.mac_title), style = MaterialTheme.typography.titleMedium)
            }

            state.macStatus?.let { mac ->
              val observed = BidiUtils.formatNetworkId(mac.observedMac)
              val statusLabel =
                when (mac.state) {
                  MacPrivacyState.RANDOMIZED_ACTIVE -> stringResource(R.string.mac_state_randomized, observed)
                  MacPrivacyState.OS_PROTECTED_MASKED -> stringResource(R.string.mac_state_masked, observed)
                  MacPrivacyState.HARDWARE_MAC_EXPOSED -> stringResource(R.string.mac_state_hardware, observed)
                  MacPrivacyState.NOT_CONNECTED -> stringResource(R.string.shield_not_on_wifi)
                }
              Text(
                text = statusLabel,
                style = MaterialTheme.typography.bodyMedium,
                color =
                  if (mac.state == MacPrivacyState.HARDWARE_MAC_EXPOSED) extended.caution
                  else extended.safe,
              )
            }

            HonestLimitationBanner(text = stringResource(R.string.mac_android10_note))

            OutlinedButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
              },
              modifier = Modifier.fillMaxWidth().testTag("mac_wifi_settings_button"),
            ) {
              Text(text = stringResource(R.string.mac_open_wifi_settings))
            }
          }
        }
      }
    }
  }

  if (showBaselineConfirm) {
    val ssid = state.routerReport?.ssid.orEmpty()
    ConfirmActionDialog(
      title = stringResource(R.string.router_confirm_baseline_title),
      body = stringResource(R.string.router_confirm_baseline_body, BidiUtils.ltrIsolate(ssid)),
      confirmLabel = stringResource(R.string.router_save_baseline_btn),
      onConfirm = {
        showBaselineConfirm = false
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.saveRouterBaseline()
      },
      onDismiss = { showBaselineConfirm = false },
    )
  }
}

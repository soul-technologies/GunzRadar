package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.data.preferences.GUEST_USER_ID
import com.example.domain.model.ShieldCheckItem
import com.example.domain.model.ShieldCheckKind
import com.example.domain.model.ShieldCheckStatus
import com.example.domain.model.ShieldReportRecord
import com.example.domain.model.UiState
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.components.GuestModeBannerCard
import com.example.ui.components.RiskBadgeChip
import com.example.ui.components.SafetyScoreGauge
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.WifiShieldViewModel
import com.example.util.BidiUtils

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun WifiShieldScreen(
  userId: String,
  onShowSnackbar: (String) -> Unit,
  onOpenReportsArchive: () -> Unit,
  onOpenNetworkTools: () -> Unit,
  autoPromptLockdown: Boolean = false,
  onConsumedAutoPromptLockdown: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val viewModel: WifiShieldViewModel =
    hiltViewModel<WifiShieldViewModel, WifiShieldViewModel.Factory>(key = userId) { factory ->
      factory.create(userId)
    }
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val vpnStats by viewModel.vpnStats.collectAsStateWithLifecycle()
  val trustedSsids by viewModel.trustedSsids.collectAsStateWithLifecycle()
  val historyState by viewModel.reportHistory.collectAsStateWithLifecycle()
  val localizedContext = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val isGuest = userId == GUEST_USER_ID

  var showLockdownConfirm by remember { mutableStateOf(false) }
  var showStopVpnConfirm by remember { mutableStateOf(false) }
  var showCutWifiConfirm by remember { mutableStateOf(false) }
  var showTrustConfirm by remember { mutableStateOf(false) }
  var expandedCheckId by remember { mutableStateOf<String?>(null) }
  var pendingDeleteReport by remember { mutableStateOf<ShieldReportRecord?>(null) }

  val vpnConsentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
      if (res.resultCode == Activity.RESULT_OK) {
        viewModel.executeOneTapLockdown(localizedContext.applicationContext, localizedContext)
      }
    }

  LaunchedEffect(userId) {
    if (state.latestResult == null) {
      viewModel.runAudit(localizedContext)
    }
  }

  LaunchedEffect(autoPromptLockdown, vpnStats.vpnActive) {
    if (autoPromptLockdown) {
      if (!vpnStats.vpnActive) {
        showLockdownConfirm = true
      }
      onConsumedAutoPromptLockdown()
    }
  }

  val savedMsg = stringResource(R.string.shield_report_saved)
  val pdfMsg = stringResource(R.string.shield_pdf_saved)
  val lockdownMsg = stringResource(R.string.dns_vpn_active)
  val vpnStoppedMsg = stringResource(R.string.dns_vpn_inactive)
  val trustUpdatedMsg = stringResource(R.string.snack_baseline_saved)
  val deletedMsg = stringResource(R.string.snack_report_deleted)
  LaunchedEffect(state.actionMessage) {
    val raw = state.actionMessage
    if (raw != null) {
      val msg =
        when (raw) {
          "SAVED" -> savedMsg
          "PDF_SAVED" -> pdfMsg
          "LOCKDOWN_ACTIVE" -> lockdownMsg
          "VPN_STOPPED" -> vpnStoppedMsg
          "TRUST_UPDATED" -> trustUpdatedMsg
          "DELETED" -> deletedMsg
          else -> raw
        }
      onShowSnackbar(msg)
      viewModel.clearMessage()
    }
  }

  PullToRefreshBox(
    isRefreshing = state.auditing,
    onRefresh = {
      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
      viewModel.runAudit(localizedContext)
    },
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 820.dp).fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = MaterialTheme.shapes.large,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.Shield,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = stringResource(R.string.shield_header_title),
                  style = MaterialTheme.typography.titleLarge,
                )
              }
              state.latestResult?.let { result ->
                Text(
                  text = BidiUtils.ltrIsolate(result.networkName),
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }

            val result = state.latestResult
            if (result != null && result.connectedToWifi) {
              val verdict =
                when {
                  result.safetyScore >= 80 -> stringResource(R.string.shield_verdict_strong)
                  result.safetyScore >= 50 -> stringResource(R.string.shield_verdict_caution)
                  else -> stringResource(R.string.shield_verdict_risk)
                }
              SafetyScoreGauge(score = result.safetyScore, verdict = verdict)
            } else if (result != null && !result.connectedToWifi) {
              Text(
                text = stringResource(R.string.shield_not_on_wifi),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            // One-Tap Lockdown + Audit + Cut Wi-Fi row
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  if (vpnStats.vpnActive) showStopVpnConfirm = true
                  else showLockdownConfirm = true
                },
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor =
                      if (vpnStats.vpnActive) MaterialTheme.colorScheme.secondary
                      else MaterialTheme.colorScheme.primary
                  ),
                modifier = Modifier.weight(1f).testTag("shield_lockdown_button"),
              ) {
                Icon(
                  imageVector = if (vpnStats.vpnActive) Icons.Filled.GppGood else Icons.Filled.Lock,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text =
                    if (vpnStats.vpnActive) stringResource(R.string.shield_stop_vpn_blocker)
                    else stringResource(R.string.shield_one_tap_lockdown)
                )
              }

              OutlinedButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  showCutWifiConfirm = true
                },
                modifier = Modifier.testTag("shield_cut_wifi_button"),
              ) {
                Icon(
                  imageVector = Icons.Filled.WifiOff,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.shield_cut_wifi))
              }
            }

            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  viewModel.runAudit(localizedContext)
                },
                enabled = !state.auditing,
                modifier = Modifier.testTag("shield_audit_button"),
              ) {
                if (state.auditing) {
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.shield_auditing))
                } else {
                  Text(text = stringResource(R.string.shield_run_audit))
                }
              }

              if (result != null && result.connectedToWifi) {
                OutlinedButton(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.exportPdfReport()
                  },
                  enabled = !state.exportingPdf,
                  modifier = Modifier.testTag("shield_pdf_button"),
                ) {
                  Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.shield_export_pdf))
                }

                OutlinedButton(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.saveLatestReport()
                  },
                  modifier = Modifier.testTag("shield_save_button"),
                ) {
                  Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.shield_save_report))
                }

                val isTrusted = trustedSsids.contains(result.networkName)
                OutlinedButton(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isTrusted) viewModel.markCurrentNetworkTrusted(result.networkName, false)
                    else showTrustConfirm = true
                  },
                ) {
                  Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text =
                      if (isTrusted) stringResource(R.string.shield_untrust_network)
                      else stringResource(R.string.shield_trust_network)
                  )
                }
              }

              OutlinedButton(onClick = onOpenReportsArchive) {
                Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.shield_open_reports_archive))
              }

              OutlinedButton(onClick = onOpenNetworkTools) {
                Icon(Icons.Filled.Router, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.shield_open_network_tools))
              }
            }

            if (isGuest) {
              GuestModeBannerCard()
            } else {
              DefensiveScopeBanner()
            }
          }
        }
      }

      // Live Router Guard quick summary when audited
      state.routerReport?.let { router ->
        if (router.connectedToWifi) {
          item {
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = stringResource(R.string.router_guard_title),
                    style = MaterialTheme.typography.titleMedium,
                  )
                  Text(
                    text =
                      stringResource(
                        R.string.shield_gw_dns_summary,
                        BidiUtils.ltrIsolate(router.gatewayIp.ifBlank { "-" }),
                        BidiUtils.ltrIsolate(router.dnsServers.joinToString().ifBlank { "-" }),
                      ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                RiskBadgeChip(riskLevel = router.riskLevel)
              }
            }
          }
        }
      }

      state.latestResult?.let { result ->
        items(result.checks, key = { it.id }) { check ->
          val isExpanded = expandedCheckId == check.id
          ShieldCheckCard(
            check = check,
            expanded = isExpanded,
            onToggleExpand = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              expandedCheckId = if (isExpanded) null else check.id
            },
          )
        }
      }

      when (val hist = historyState) {
        is UiState.Success -> {
          if (hist.data.isNotEmpty()) {
            item {
              Text(
                text = stringResource(R.string.shield_recent_reports, hist.data.size),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 6.dp),
              )
            }
            items(hist.data, key = { it.id }) { record ->
              ShieldHistoryCard(
                record = record,
                onDelete = { pendingDeleteReport = record },
              )
            }
          }
        }
        is UiState.Error -> {
          item {
            Text(
              text = hist.message,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
        UiState.Loading -> Unit
      }
    }
  }

  pendingDeleteReport?.let { target ->
    ConfirmActionDialog(
      title = stringResource(R.string.action_delete),
      body = "${BidiUtils.ltrIsolate(target.networkName)} (${BidiUtils.formatScoreRatio(target.safetyScore.toInt())})",
      confirmLabel = stringResource(R.string.action_delete),
      destructive = true,
      onConfirm = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.deleteReport(target.id)
        pendingDeleteReport = null
      },
      onDismiss = { pendingDeleteReport = null },
    )
  }

  if (showLockdownConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.shield_lockdown_confirm_title),
      body = stringResource(R.string.shield_lockdown_confirm_body),
      onConfirm = {
        showLockdownConfirm = false
        val prep = VpnService.prepare(localizedContext)
        if (prep != null) {
          vpnConsentLauncher.launch(prep)
        } else {
          viewModel.executeOneTapLockdown(localizedContext.applicationContext, localizedContext)
        }
      },
      onDismiss = { showLockdownConfirm = false },
    )
  }

  if (showStopVpnConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.dns_confirm_stop_title),
      body = stringResource(R.string.dns_confirm_stop_body),
      destructive = true,
      onConfirm = {
        showStopVpnConfirm = false
        viewModel.stopDnsBlocker(localizedContext.applicationContext)
      },
      onDismiss = { showStopVpnConfirm = false },
    )
  }

  if (showCutWifiConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.shield_cut_wifi_confirm_title),
      body = stringResource(R.string.shield_cut_wifi_confirm_body),
      destructive = true,
      onConfirm = {
        showCutWifiConfirm = false
        val intent =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
          } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
          }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        localizedContext.startActivity(intent)
      },
      onDismiss = { showCutWifiConfirm = false },
    )
  }

  if (showTrustConfirm) {
    val ssid = state.latestResult?.networkName.orEmpty()
    ConfirmActionDialog(
      title = stringResource(R.string.shield_trust_confirm_title),
      body = stringResource(R.string.shield_trust_confirm_body, BidiUtils.ltrIsolate(ssid)),
      onConfirm = {
        showTrustConfirm = false
        viewModel.markCurrentNetworkTrusted(ssid, true)
      },
      onDismiss = { showTrustConfirm = false },
    )
  }
}

@Composable
private fun ShieldCheckCard(
  check: ShieldCheckItem,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
) {
  val extended = LocalGunzRadarColors.current
  val statusColor =
    when (check.status) {
      ShieldCheckStatus.PASS -> extended.safe
      ShieldCheckStatus.WARN -> extended.caution
      ShieldCheckStatus.RISK -> extended.risk
    }
  val icon =
    when (check.status) {
      ShieldCheckStatus.PASS -> Icons.Filled.CheckCircle
      ShieldCheckStatus.WARN -> Icons.Filled.Warning
      ShieldCheckStatus.RISK -> Icons.Filled.Error
    }
  val title =
    when (check.titleKey) {
      ShieldCheckKind.ENCRYPTION -> stringResource(R.string.shield_check_encryption)
      ShieldCheckKind.CAPTIVE_PORTAL -> stringResource(R.string.shield_check_captive)
      ShieldCheckKind.DNS -> stringResource(R.string.shield_check_dns)
      ShieldCheckKind.HTTPS_CERT -> stringResource(R.string.shield_check_https)
    }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, if (expanded) statusColor else statusColor.copy(alpha = 0.4f)),
    shape = MaterialTheme.shapes.medium,
    modifier =
      Modifier.fillMaxWidth()
        .animateContentSize(animationSpec = spring())
        .clickable(onClick = onToggleExpand),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(imageVector = icon, contentDescription = null, tint = statusColor)
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          AssistChip(
            onClick = onToggleExpand,
            label = { Text(text = BidiUtils.ltrIsolate(check.valueBadge), color = statusColor) },
            colors =
              AssistChipDefaults.assistChipColors(containerColor = statusColor.copy(alpha = 0.14f)),
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
          )
          Icon(
            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = stringResource(R.string.tap_for_details),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
          )
        }
      }
      if (expanded) {
        Text(
          text = check.detailText,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        Text(
          text = stringResource(R.string.tap_for_details),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun ShieldHistoryCard(
  record: ShieldReportRecord,
  onDelete: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
    shape = MaterialTheme.shapes.medium,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text =
            "${BidiUtils.ltrIsolate(record.networkName)} — ${BidiUtils.formatScoreRatio(record.safetyScore.toInt())}",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = record.summaryText,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(onClick = onDelete) {
        Icon(
          imageVector = Icons.Filled.DeleteOutline,
          contentDescription = stringResource(R.string.action_delete),
          tint = MaterialTheme.colorScheme.error,
        )
      }
    }
  }
}

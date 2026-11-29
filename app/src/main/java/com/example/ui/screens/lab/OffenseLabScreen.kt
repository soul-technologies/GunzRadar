package com.example.ui.screens.lab

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.RiskLevel
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.OfKeys
import com.example.ui.viewmodel.OffenseLabViewModel
import com.example.util.BidiUtils

@Composable
fun OffenseLabScreen(onBack: () -> Unit, onShowSnackbar: (String) -> Unit) {
  val vm: OffenseLabViewModel = hiltViewModel()
  val state by vm.uiState.collectAsStateWithLifecycle()
  val colors = LocalGunzRadarColors.current
  var confirmLan by remember { mutableStateOf<String?>(null) }
  var confirmBaseline by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) { vm.runBaselineCompare() }

  LabToolScaffold(
    title = stringResource(R.string.of_title),
    explanationText = stringResource(R.string.of_explain),
    shareText = state.homoglyph?.host,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      OfCard(stringResource(R.string.of_homo_title), stringResource(R.string.of_homo_desc),
        stringResource(R.string.of_homo_btn), state.running == OfKeys.HOMOGLYPH,
        state.hostInput.isNotBlank() && state.running == null, "of_homo_btn", vm::runHomoglyph) {
        OutlinedTextField(state.hostInput, vm::setHostInput,
          label = { Text(stringResource(R.string.of_homo_label)) }, singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("of_homo_input"))
        state.homoglyph?.let { r ->
          Text("${r.verdict} · ${r.score}/100 · ${r.closestBrand} ${r.similarityPercent}%",
            color = if (r.riskLevel == RiskLevel.HIGH) colors.risk else colors.caution,
            style = MaterialTheme.typography.titleSmall)
          Text(BidiUtils.ltrIsolate(r.host), style = MaterialTheme.typography.bodySmall)
          Text(BidiUtils.ltrIsolate(r.asciiSkeleton), style = MaterialTheme.typography.bodySmall)
          r.findings.forEach { f ->
            Text("• ${f.code}: ${f.detail} ${BidiUtils.ltrIsolate(f.evidence)}",
              style = MaterialTheme.typography.bodySmall,
              color = if (f.severity == RiskLevel.HIGH) colors.risk else colors.caution)
          }
        }
      }
    }

    item {
      OfCard(stringResource(R.string.of_arp_title), stringResource(R.string.of_arp_desc),
        stringResource(R.string.of_arp_btn), state.running == OfKeys.ARP,
        state.running == null, "of_arp_btn", { confirmLan = OfKeys.ARP }) {
        state.arp?.let { r ->
          Text(if (r.connected) "${r.ssid} · ${r.gatewayIp}" else "NO_WIFI",
            style = MaterialTheme.typography.titleSmall,
            color = when (r.riskLevel) {
              RiskLevel.HIGH -> colors.risk; RiskLevel.MEDIUM -> colors.caution; else -> colors.safe
            })
          Text("GW ${BidiUtils.ltrIsolate(r.gatewayMac)} | base ${BidiUtils.ltrIsolate(r.baselineGatewayMac)}",
            style = MaterialTheme.typography.bodySmall)
          if (r.gatewayMacChanged) Text(stringResource(R.string.of_arp_changed), color = colors.risk)
          r.duplicateMacGroups.forEach { Text("DUP ${BidiUtils.ltrIsolate(it)}", color = colors.caution) }
          r.entries.take(24).forEach { e ->
            Text("${e.ip} ${e.mac} ${e.device}${if (e.isGateway) "  <GW>" else ""}",
              style = MaterialTheme.typography.bodySmall,
              color = if (e.macReused) colors.caution else MaterialTheme.colorScheme.onSurface)
          }
          Text(r.note, style = MaterialTheme.typography.bodySmall)
        }
      }
    }

    item {
      OfCard(stringResource(R.string.of_deauth_title), stringResource(R.string.of_deauth_desc),
        stringResource(R.string.of_deauth_btn), state.running == OfKeys.DEAUTH,
        state.running == null, "of_deauth_btn", { confirmLan = OfKeys.DEAUTH }) {
        state.deauth?.let { r ->
          Text("APs=${r.scanned} open=${r.unprotectedCount} wps=${r.wpsCount}",
            style = MaterialTheme.typography.titleSmall,
            color = if (r.unprotectedCount > 0) colors.caution else colors.safe)
          r.items.take(20).forEach { i ->
            Text("${i.ssid} ${i.encryptionLabel} ch${i.channel} ${i.rssiDbm}dBm PMF=${i.pmfLikely}",
              style = MaterialTheme.typography.bodySmall,
              color = when (i.riskLevel) {
                RiskLevel.HIGH -> colors.risk; RiskLevel.MEDIUM -> colors.caution; else -> colors.safe
              })
            i.reasons.forEach { Text("  – $it", style = MaterialTheme.typography.bodySmall) }
          }
          Text(r.note, style = MaterialTheme.typography.bodySmall)
        }
      }
    }

    item {
      OfCard(stringResource(R.string.of_base_title), stringResource(R.string.of_base_desc),
        stringResource(R.string.of_base_btn), state.running == OfKeys.BASELINE,
        state.running == null, "of_base_btn", { confirmBaseline = true }) {
        OutlinedButton(vm::runBaselineCompare, modifier = Modifier.fillMaxWidth().testTag("of_base_cmp_btn")) {
          Text(stringResource(R.string.of_base_cmp))
        }
        state.baseline?.let { b ->
          Text(if (!b.hasBaseline) "NO_BASELINE" else "${b.verdict} · ${b.drift.size} · ${b.baselineAgeHours}h",
            style = MaterialTheme.typography.titleSmall,
            color = when (b.riskLevel) {
              RiskLevel.HIGH -> colors.risk; RiskLevel.MEDIUM -> colors.caution; else -> colors.safe
            })
          b.drift.forEach { d ->
            Text("${d.field}: ${BidiUtils.ltrIsolate(d.before)} → ${BidiUtils.ltrIsolate(d.after)}",
              style = MaterialTheme.typography.bodySmall,
              color = if (d.severity == RiskLevel.HIGH) colors.risk else colors.caution)
          }
        }
      }
    }

    item {
      OfCard(stringResource(R.string.of_feed_title), stringResource(R.string.of_feed_desc),
        stringResource(R.string.of_feed_exp_btn), state.running == OfKeys.FEED,
        state.running == null, "of_feed_exp_btn", vm::runExport) {
        state.feedExport?.let { c ->
          Text("EXPORT ${c.lines().size} domains", style = MaterialTheme.typography.bodySmall)
          Text(c.lines().take(10).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
        }
        state.feedImport?.let { r ->
          Text("IMPORT ok=${r.accepted} bad=${r.rejected} total=${r.totalAfter}",
            style = MaterialTheme.typography.bodySmall,
            color = if (r.rejected > 0) colors.caution else colors.safe)
        }
      }
    }
  }

  confirmLan?.let { key ->
    OwnershipConfirmDialog(
      targetLabel = state.arp?.gatewayIp ?: stringResource(R.string.of_lan_label),
      onConfirm = {
        confirmLan = null
        if (key == OfKeys.ARP) vm.runArp() else vm.runDeauth()
      },
      onDismiss = { confirmLan = null },
    )
  }

  if (confirmBaseline) {
    AlertDialog(
      onDismissRequest = { confirmBaseline = false },
      title = { Text(stringResource(R.string.of_base_confirm_title)) },
      text = { Text(stringResource(R.string.of_base_confirm_body)) },
      confirmButton = {
        Button(onClick = { confirmBaseline = false; vm.runBaselineSnapshot() }) {
          Text(stringResource(R.string.of_base_confirm_ok))
        }
      },
      dismissButton = { TextButton(onClick = { confirmBaseline = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
  }
}

@Composable
private fun OfCard(
  title: String, desc: String, button: String, busy: Boolean, enabled: Boolean,
  tag: String, onRun: () -> Unit, extra: @Composable ColumnScope.() -> Unit,
) {
  LabSectionCard {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    extra()
    Button(onClick = onRun, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth().testTag(tag)) {
      if (busy) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
      Text(button)
    }
  }
}

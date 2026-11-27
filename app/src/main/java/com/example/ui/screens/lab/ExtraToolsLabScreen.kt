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
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.ExtraToolsViewModel
import com.example.ui.viewmodel.XtKeys
import com.example.util.BidiUtils

@Composable
fun ExtraToolsLabScreen(
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: ExtraToolsViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current

  var pendingLanAction by remember { mutableStateOf<String?>(null) }
  var showWolConfirm by remember { mutableStateOf(false) }
  var showClearConfirm by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) { viewModel.refreshContext() }

  val wifiPrefix = state.wifiPrefix
  val lanReady = wifiPrefix != null
  val busy = state.running

  val shareText =
    state.results.entries
      .joinToString("\n\n") { (key, lines) -> "== $key ==\n" + lines.joinToString("\n") }
      .ifBlank { null }

  @Composable
  fun errorText(key: String) {
    val raw = state.errors[key] ?: return
    val text =
      when (raw) {
        "NOT_CONNECTED_TO_WIFI" -> stringResource(R.string.xt_err_not_wifi)
        "INVALID_MAC" -> stringResource(R.string.xt_err_invalid_mac)
        "INVALID_CIDR" -> stringResource(R.string.xt_err_invalid_cidr)
        else -> raw
      }
    Text(
      text = BidiUtils.ltrIsolate(text),
      style = MaterialTheme.typography.bodySmall,
      color = extended.risk,
    )
  }

  LabToolScaffold(
    title = stringResource(R.string.xt_title),
    explanationText = stringResource(R.string.xt_explain),
    shareText = shareText,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      LabSectionCard {
        Text(
          text =
            if (lanReady) {
              stringResource(
                R.string.xt_wifi_ctx,
                BidiUtils.ltrIsolate(wifiPrefix.orEmpty()),
                BidiUtils.ltrIsolate(state.gateway ?: "?"),
              )
            } else {
              stringResource(R.string.xt_no_wifi)
            },
          style = MaterialTheme.typography.bodyMedium,
          color = if (lanReady) MaterialTheme.colorScheme.primary else extended.caution,
        )
      }
    }

    item {
      XtToolCard(
        title = stringResource(R.string.xt_sweep_title),
        desc = stringResource(R.string.xt_sweep_desc),
        buttonLabel = stringResource(R.string.xt_sweep_btn),
        busy = busy == XtKeys.SWEEP,
        enabled = lanReady && busy == null,
        tag = "xt_sweep_btn",
        onRun = { pendingLanAction = XtKeys.SWEEP },
        lines = state.results[XtKeys.SWEEP].orEmpty(),
      ) { errorText(XtKeys.SWEEP) }
    }

    item {
      XtToolCard(
        title = stringResource(R.string.xt_ssdp_title),
        desc = stringResource(R.string.xt_ssdp_desc),
        buttonLabel = stringResource(R.string.xt_ssdp_btn),
        busy = busy == XtKeys.SSDP,
        enabled = lanReady && busy == null,
        tag = "xt_ssdp_btn",
        onRun = { pendingLanAction = XtKeys.SSDP },
        lines = state.results[XtKeys.SSDP].orEmpty(),
      ) { errorText(XtKeys.SSDP) }
    }

    item {
      XtToolCard(
        title = stringResource(R.string.xt_mdns_title),
        desc = stringResource(R.string.xt_mdns_desc),
        buttonLabel = stringResource(R.string.xt_mdns_btn),
        busy = busy == XtKeys.MDNS,
        enabled = lanReady && busy == null,
        tag = "xt_mdns_btn",
        onRun = { pendingLanAction = XtKeys.MDNS },
        lines = state.results[XtKeys.MDNS].orEmpty(),
      ) { errorText(XtKeys.MDNS) }
    }

    item {
      XtToolCard(
        title = stringResource(R.string.xt_wol_title),
        desc = stringResource(R.string.xt_wol_desc),
        buttonLabel = stringResource(R.string.xt_wol_btn),
        busy = busy == XtKeys.WOL,
        enabled = lanReady && busy == null && state.macInput.isNotBlank(),
        tag = "xt_wol_btn",
        onRun = {
          if (viewModel.macIsValid()) showWolConfirm = true else viewModel.runWakeOnLan()
        },
        lines = state.results[XtKeys.WOL].orEmpty(),
      ) {
        OutlinedTextField(
          value = state.macInput,
          onValueChange = viewModel::setMacInput,
          label = { Text(stringResource(R.string.xt_wol_mac_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("xt_mac_input"),
        )
        errorText(XtKeys.WOL)
      }
    }

    item {
      XtToolCard(
        title = stringResource(R.string.xt_calc_title),
        desc = stringResource(R.string.xt_calc_desc),
        buttonLabel = stringResource(R.string.xt_calc_btn),
        busy = false,
        enabled = state.calcInput.isNotBlank(),
        tag = "xt_calc_btn",
        onRun = viewModel::runCalc,
        lines = state.results[XtKeys.CALC].orEmpty(),
      ) {
        OutlinedTextField(
          value = state.calcInput,
          onValueChange = viewModel::setCalcInput,
          label = { Text(stringResource(R.string.xt_calc_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("xt_calc_input"),
        )
        errorText(XtKeys.CALC)
      }
    }

    item {
      XtToolCard(
        title = stringResource(R.string.xt_dns_title),
        desc = stringResource(R.string.xt_dns_desc),
        buttonLabel = stringResource(R.string.xt_dns_btn),
        busy = busy == XtKeys.DNS,
        enabled = busy == null,
        tag = "xt_dns_btn",
        onRun = viewModel::runDns,
        lines = state.results[XtKeys.DNS].orEmpty(),
      ) { errorText(XtKeys.DNS) }
    }

    item {
      XtToolCard(
        title = stringResource(R.string.xt_cve_title),
        desc = stringResource(R.string.xt_cve_desc),
        buttonLabel = stringResource(R.string.xt_cve_btn),
        busy = busy == XtKeys.CVE,
        enabled = busy == null && state.cveInput.isNotBlank(),
        tag = "xt_cve_btn",
        onRun = viewModel::runCve,
        lines = state.results[XtKeys.CVE].orEmpty(),
      ) {
        OutlinedTextField(
          value = state.cveInput,
          onValueChange = viewModel::setCveInput,
          label = { Text(stringResource(R.string.xt_cve_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("xt_cve_input"),
        )
        errorText(XtKeys.CVE)
      }
    }

    item {
      XtToolCard(
        title = stringResource(R.string.xt_hard_title),
        desc = stringResource(R.string.xt_hard_desc),
        buttonLabel = stringResource(R.string.xt_hard_btn),
        busy = busy == XtKeys.HARDENING,
        enabled = busy == null,
        tag = "xt_hard_btn",
        onRun = viewModel::runHardening,
        lines = state.results[XtKeys.HARDENING].orEmpty(),
      ) { errorText(XtKeys.HARDENING) }
    }

    item {
      LabSectionCard {
        Text(
          text = stringResource(R.string.xt_hist_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = stringResource(R.string.xt_hist_desc),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.history.isEmpty()) {
          Text(text = stringResource(R.string.xt_hist_empty), style = MaterialTheme.typography.bodySmall)
        } else {
          state.history.forEach { line ->
            Text(text = BidiUtils.ltrIsolate(line), style = MaterialTheme.typography.bodySmall)
          }
          OutlinedButton(
            onClick = { showClearConfirm = true },
            modifier = Modifier.fillMaxWidth().testTag("xt_hist_clear_btn"),
          ) {
            Text(text = stringResource(R.string.xt_hist_clear))
          }
        }
      }
    }
  }

  val pending = pendingLanAction
  if (pending != null) {
    OwnershipConfirmDialog(
      targetLabel = "${wifiPrefix ?: "?"}.0/24",
      onConfirm = {
        pendingLanAction = null
        when (pending) {
          XtKeys.SWEEP -> viewModel.runSweep()
          XtKeys.SSDP -> viewModel.runSsdp()
          XtKeys.MDNS -> viewModel.runMdns()
        }
      },
      onDismiss = { pendingLanAction = null },
    )
  }

  if (showWolConfirm) {
    AlertDialog(
      onDismissRequest = { showWolConfirm = false },
      title = { Text(stringResource(R.string.xt_wol_confirm_title)) },
      text = {
        Text(stringResource(R.string.xt_wol_confirm_body, BidiUtils.ltrIsolate(state.macInput.trim())))
      },
      confirmButton = {
        Button(
          onClick = {
            showWolConfirm = false
            viewModel.runWakeOnLan()
          },
          modifier = Modifier.testTag("xt_wol_confirm_ok"),
        ) {
          Text(stringResource(R.string.xt_wol_confirm_ok))
        }
      },
      dismissButton = {
        TextButton(onClick = { showWolConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    )
  }

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text(stringResource(R.string.xt_hist_clear_title)) },
      text = { Text(stringResource(R.string.xt_hist_clear_body)) },
      confirmButton = {
        Button(
          onClick = {
            showClearConfirm = false
            viewModel.clearHistory()
          },
        ) {
          Text(stringResource(R.string.xt_hist_clear_ok))
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
      },
    )
  }
}

@Composable
private fun XtToolCard(
  title: String,
  desc: String,
  buttonLabel: String,
  busy: Boolean,
  enabled: Boolean,
  tag: String,
  onRun: () -> Unit,
  lines: List<String>,
  extra: @Composable ColumnScope.() -> Unit,
) {
  LabSectionCard {
    Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Text(
      text = desc,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    extra()
    Button(
      onClick = onRun,
      enabled = enabled && !busy,
      modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
      if (busy) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(modifier = Modifier.width(8.dp))
      }
      Text(text = if (busy) stringResource(R.string.seclab_running) else buttonLabel)
    }
    lines.forEach { line ->
      Text(text = BidiUtils.ltrIsolate(line), style = MaterialTheme.typography.bodySmall)
    }
  }
}

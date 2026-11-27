package com.example.ui.screens.lab

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.LanTargetValidation
import com.example.domain.model.PortScanRangeMode
import com.example.ui.components.HonestLimitationBanner
import com.example.ui.components.RiskBadgeChip
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.NetworkLabToolsViewModel
import com.example.util.BidiUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortScannerLabScreen(
  prefillTarget: String?,
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: NetworkLabToolsViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current
  val (activePrefix, gatewayIp) = viewModel.activeWifiContext()

  var showOwnershipConfirm by remember { mutableStateOf(false) }
  var localValidationErrorCode by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(prefillTarget) {
    if (!prefillTarget.isNullOrBlank()) {
      viewModel.setPortTarget(prefillTarget)
    }
  }

  val shareSummary =
    state.portResult?.let { r ->
      buildString {
        appendLine("GunzRadar Port Scan: ${r.targetIp} (scanned ${r.scannedPortsCount} in ${r.durationMs}ms)")
        r.openPorts.forEach { p ->
          appendLine("- ${p.port}/tcp (${p.serviceName}) [${p.latencyMs}ms] | ${p.banner}")
          p.possibleCves.forEach { c ->
            appendLine("   * ${c.cveId} (${c.product}) - ${c.confidenceLabel}")
          }
        }
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool1_title),
    explanationText = stringResource(R.string.tool1_explain),
    shareText = shareSummary,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      LabSectionCard {
        OutlinedTextField(
          value = state.portTargetIp,
          onValueChange = {
            localValidationErrorCode = null
            viewModel.setPortTarget(it)
          },
          label = { Text(stringResource(R.string.tool1_target_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("port_target_input"),
        )

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedButton(
            onClick = {
              localValidationErrorCode = null
              viewModel.setPortTarget("127.0.0.1")
            },
          ) {
            Text(text = stringResource(R.string.seclab_use_loopback))
          }
          if (!gatewayIp.isNullOrBlank()) {
            OutlinedButton(
              onClick = {
                localValidationErrorCode = null
                viewModel.setPortTarget(gatewayIp)
              },
            ) {
              Text(text = "${stringResource(R.string.seclab_use_gateway)} (${BidiUtils.ltrIsolate(gatewayIp)})")
            }
          }
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = state.portRangeMode == PortScanRangeMode.TOP_100,
            onClick = { viewModel.setPortRangeMode(PortScanRangeMode.TOP_100) },
            label = { Text(stringResource(R.string.tool1_range_top100)) },
          )
          FilterChip(
            selected = state.portRangeMode == PortScanRangeMode.TOP_1000,
            onClick = { viewModel.setPortRangeMode(PortScanRangeMode.TOP_1000) },
            label = { Text(stringResource(R.string.tool1_range_top1000)) },
          )
          FilterChip(
            selected = state.portRangeMode == PortScanRangeMode.CUSTOM,
            onClick = { viewModel.setPortRangeMode(PortScanRangeMode.CUSTOM) },
            label = { Text(stringResource(R.string.tool1_range_custom)) },
          )
        }

        if (state.portRangeMode == PortScanRangeMode.CUSTOM) {
          OutlinedTextField(
            value = state.customPortsSpec,
            onValueChange = viewModel::setCustomPorts,
            label = { Text(stringResource(R.string.tool1_custom_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("port_custom_input"),
          )
        }

        val effectiveErr = localValidationErrorCode ?: state.portErrorCode
        if (!effectiveErr.isNullOrBlank()) {
          Text(
            text = lanRejectionMessage(effectiveErr, activePrefix),
            style = MaterialTheme.typography.bodySmall,
            color = extended.risk,
          )
        }

        Button(
          onClick = {
            when (val check = viewModel.validatePortTargetBeforeConfirm()) {
              is LanTargetValidation.Allowed -> {
                localValidationErrorCode = null
                showOwnershipConfirm = true
              }
              is LanTargetValidation.Rejected -> {
                localValidationErrorCode = check.reasonCode.name
              }
            }
          },
          enabled = !state.portScanning,
          modifier = Modifier.fillMaxWidth().testTag("port_scan_run_btn"),
        ) {
          if (state.portScanning) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(8.dp))
          }
          Text(
            text =
              if (state.portScanning) stringResource(R.string.seclab_running)
              else stringResource(R.string.tool1_scan_btn),
          )
        }
      }
    }

    state.portResult?.let { result ->
      item {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text =
              stringResource(
                R.string.tool1_summary,
                BidiUtils.ltrIsolate(result.scannedPortsCount.toString()),
                BidiUtils.ltrIsolate(result.targetIp),
                BidiUtils.ltrIsolate(result.durationMs.toString()),
                BidiUtils.ltrIsolate(result.openPorts.size.toString()),
              ),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(14.dp),
          )
        }
      }

      if (result.openPorts.isEmpty()) {
        item {
          LabSectionCard {
            Text(
              text = stringResource(R.string.tool1_no_open),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        items(result.openPorts, key = { it.port }) { finding ->
          LabSectionCard {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = BidiUtils.ltrIsolate("${finding.port}/tcp • ${finding.serviceName}"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = BidiUtils.ltrIsolate("${finding.latencyMs} ms"),
                style = MaterialTheme.typography.labelSmall,
                color = extended.safe,
              )
            }
            Text(
              text = BidiUtils.ltrIsolate(finding.banner),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            finding.possibleCves.forEach { cve ->
              Surface(
                color = extended.caution.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, extended.caution.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "${BidiUtils.ltrIsolate(cve.cveId)} • ${BidiUtils.ltrIsolate(cve.product)}",
                      style = MaterialTheme.typography.labelLarge,
                      color = extended.caution,
                    )
                    RiskBadgeChip(riskLevel = cve.severity)
                  }
                  Text(
                    text = stringResource(R.string.tool1_possible_cve_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = cve.summary,
                    style = MaterialTheme.typography.bodySmall,
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showOwnershipConfirm) {
    OwnershipConfirmDialog(
      targetLabel = state.portTargetIp,
      onConfirm = {
        showOwnershipConfirm = false
        viewModel.runPortScan()
      },
      onDismiss = { showOwnershipConfirm = false },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DefaultCredLabScreen(
  prefillTarget: String?,
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: NetworkLabToolsViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val serverState by viewModel.practiceServerState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current
  val (activePrefix, gatewayIp) = viewModel.activeWifiContext()

  var showOwnershipConfirm by remember { mutableStateOf(false) }
  var localValidationErrorCode by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(prefillTarget, gatewayIp, serverState.baseUrl) {
    if (!prefillTarget.isNullOrBlank()) {
      viewModel.setCredTargetUrl(prefillTarget)
    } else if (state.credTargetUrl.isBlank()) {
      val fallback =
        if (serverState.running) "${serverState.baseUrl}/admin"
        else if (!gatewayIp.isNullOrBlank()) "http://$gatewayIp"
        else "http://127.0.0.1:18080/admin"
      viewModel.setCredTargetUrl(fallback)
    }
  }

  val shareSummary =
    state.credResult?.let { r ->
      buildString {
        appendLine("GunzRadar Default-Credential Check: ${r.targetUrl}")
        appendLine("Attempts: ${r.attemptsExecuted}/${r.maxAllowedPerDevice} | Weak default found: ${r.weakDefaultFound}")
        r.attempts.forEach { a ->
          appendLine("- ${a.vendorProfile}: ${a.username}/${a.passwordMasked} -> HTTP ${a.httpStatusCode} (${a.detail})")
        }
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool2_title),
    explanationText = stringResource(R.string.tool2_explain),
    shareText = shareSummary,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      HonestLimitationBanner(text = stringResource(R.string.tool2_lockout_warning))
    }

    item {
      LabSectionCard {
        OutlinedTextField(
          value = state.credTargetUrl,
          onValueChange = {
            localValidationErrorCode = null
            viewModel.setCredTargetUrl(it)
          },
          label = { Text(stringResource(R.string.tool2_url_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("cred_target_input"),
        )

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (serverState.running) {
            OutlinedButton(
              onClick = {
                localValidationErrorCode = null
                viewModel.setCredTargetUrl("${serverState.baseUrl}/admin")
              },
            ) {
              Text(text = stringResource(R.string.tool2_use_lab_admin))
            }
          }
          if (!gatewayIp.isNullOrBlank()) {
            OutlinedButton(
              onClick = {
                localValidationErrorCode = null
                viewModel.setCredTargetUrl("http://$gatewayIp")
              },
            ) {
              Text(text = "${stringResource(R.string.seclab_use_gateway)} (${BidiUtils.ltrIsolate(gatewayIp)})")
            }
          }
        }

        Text(
          text =
            stringResource(
              R.string.tool2_remaining_budget,
              BidiUtils.ltrIsolate(state.remainingCredAttempts.toString()),
            ),
          style = MaterialTheme.typography.labelMedium,
          color = if (state.remainingCredAttempts > 0) MaterialTheme.colorScheme.primary else extended.risk,
        )

        val effectiveErr = localValidationErrorCode ?: state.credErrorCode
        if (!effectiveErr.isNullOrBlank()) {
          Text(
            text = lanRejectionMessage(effectiveErr, activePrefix),
            style = MaterialTheme.typography.bodySmall,
            color = extended.risk,
          )
        }

        Button(
          onClick = {
            when (val check = viewModel.validateCredTargetBeforeConfirm()) {
              is LanTargetValidation.Allowed -> {
                localValidationErrorCode = null
                showOwnershipConfirm = true
              }
              is LanTargetValidation.Rejected -> {
                localValidationErrorCode = check.reasonCode.name
              }
            }
          },
          enabled = !state.credChecking && state.remainingCredAttempts > 0,
          modifier = Modifier.fillMaxWidth().testTag("cred_check_run_btn"),
        ) {
          if (state.credChecking) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(8.dp))
          }
          Text(
            text =
              if (state.credChecking) stringResource(R.string.seclab_running)
              else stringResource(R.string.tool2_check_btn),
          )
        }
      }
    }

    state.credResult?.let { res ->
      item {
        LabSectionCard {
          Text(
            text = BidiUtils.ltrIsolate(res.targetUrl),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
          )
          if (res.realm.isNotBlank()) {
            Text(
              text = "HTTP Basic Realm: ${BidiUtils.ltrIsolate(res.realm)}",
              style = MaterialTheme.typography.labelSmall,
            )
          }
          Text(
            text = res.note,
            style = MaterialTheme.typography.bodyMedium,
            color = if (res.weakDefaultFound) extended.risk else extended.safe,
          )
          res.attempts.forEach { attempt ->
            Surface(
              color =
                if (attempt.accepted) extended.risk.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surfaceVariant,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = BidiUtils.ltrIsolate("${attempt.vendorProfile} • ${attempt.username} / ${attempt.passwordMasked}"),
                  style = MaterialTheme.typography.labelLarge,
                )
                Text(
                  text = BidiUtils.ltrIsolate(attempt.detail),
                  style = MaterialTheme.typography.bodySmall,
                  color = if (attempt.accepted) extended.risk else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }

  if (showOwnershipConfirm) {
    OwnershipConfirmDialog(
      targetLabel = state.credTargetUrl,
      onConfirm = {
        showOwnershipConfirm = false
        viewModel.runDefaultCredCheck()
      },
      onDismiss = { showOwnershipConfirm = false },
    )
  }
}

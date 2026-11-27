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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.HonestLimitationBanner
import com.example.ui.components.RiskBadgeChip
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.NetworkLabToolsViewModel
import com.example.util.BidiUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TlsCheckerLabScreen(
  prefillTarget: String?,
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: NetworkLabToolsViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current

  LaunchedEffect(prefillTarget) {
    if (!prefillTarget.isNullOrBlank()) {
      viewModel.setTlsInput(prefillTarget, "443")
    }
  }

  val shareText =
    state.tlsResult?.let { r ->
      buildString {
        appendLine("GunzRadar TLS Audit: ${r.host}:${r.port}")
        appendLine("Negotiated: ${r.negotiatedProtocol} / ${r.negotiatedCipher} | Hostname OK: ${r.hostnameVerified}")
        appendLine("Protocol Support: " + r.protocolMatrix.joinToString { "${it.protocolName}=${it.supported}" })
        r.certificates.forEachIndexed { idx, c ->
          appendLine("Cert[$idx]: ${c.subject} | Valid: ${c.notBefore}..${c.notAfter} | SHA256: ${c.sha256Fingerprint}")
        }
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool3_title),
    explanationText = stringResource(R.string.tool3_explain),
    shareText = shareText,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      LabSectionCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = state.tlsHost,
            onValueChange = { viewModel.setTlsInput(it, state.tlsPortText) },
            label = { Text(stringResource(R.string.tool3_host_label)) },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("tls_host_input"),
          )
          OutlinedTextField(
            value = state.tlsPortText,
            onValueChange = { p -> viewModel.setTlsInput(state.tlsHost, p.filter(Char::isDigit).take(5)) },
            label = { Text(stringResource(R.string.tool3_port_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(90.dp).testTag("tls_port_input"),
          )
        }

        if (!state.tlsError.isNullOrBlank()) {
          Text(
            text = BidiUtils.ltrIsolate(state.tlsError.orEmpty()),
            style = MaterialTheme.typography.bodySmall,
            color = extended.risk,
          )
        }

        Button(
          onClick = viewModel::runTlsCheck,
          enabled = !state.tlsChecking && state.tlsHost.isNotBlank(),
          modifier = Modifier.fillMaxWidth().testTag("tls_run_btn"),
        ) {
          if (state.tlsChecking) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(8.dp))
          }
          Text(
            text =
              if (state.tlsChecking) stringResource(R.string.seclab_running)
              else stringResource(R.string.seclab_run_check),
          )
        }
      }
    }

    state.tlsResult?.let { res ->
      item {
        HonestLimitationBanner(text = res.honestAndroid10Note)
      }

      item {
        LabSectionCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = BidiUtils.ltrIsolate("${res.host}:${res.port}"),
              style = MaterialTheme.typography.titleMedium,
            )
            RiskBadgeChip(riskLevel = res.riskLevel)
          }

          Text(
            text = BidiUtils.ltrIsolate("${res.negotiatedProtocol} • ${res.negotiatedCipher}"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = stringResource(R.string.tool3_hostname_match_fmt, BidiUtils.ltrIsolate(res.hostnameVerified.toString())),
            style = MaterialTheme.typography.labelMedium,
            color = if (res.hostnameVerified) extended.safe else extended.risk,
          )

          if (!res.errorNote.isNullOrBlank()) {
            Text(
              text = BidiUtils.ltrIsolate(res.errorNote),
              style = MaterialTheme.typography.bodySmall,
              color = extended.risk,
            )
          }

          Text(
            text = stringResource(R.string.tool3_protocols_header),
            style = MaterialTheme.typography.titleSmall,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            res.protocolMatrix.forEach { p ->
              val chipColor =
                when {
                  p.legacyWarning -> extended.caution
                  p.supported -> extended.safe
                  else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
              Surface(
                color = chipColor.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, chipColor.copy(alpha = 0.45f)),
              ) {
                Text(
                  text = BidiUtils.ltrIsolate("${p.protocolName}: ${if (p.supported) "YES" else "NO"}"),
                  style = MaterialTheme.typography.labelSmall,
                  color = chipColor,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
              }
            }
          }
        }
      }

      if (res.certificates.isNotEmpty()) {
        item {
          Text(
            text = stringResource(R.string.tool3_certs_header),
            style = MaterialTheme.typography.titleMedium,
          )
        }
        items(res.certificates) { cert ->
          LabSectionCard {
            Text(
              text = BidiUtils.ltrIsolate(cert.subject),
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = "Issuer: ${BidiUtils.ltrIsolate(cert.issuer)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = BidiUtils.ltrIsolate("Validity: ${cert.notBefore} -> ${cert.notAfter} (${cert.keyAlgorithm})"),
              style = MaterialTheme.typography.labelSmall,
              color = if (cert.expiredOrNotYetValid) extended.risk else extended.safe,
            )
            Text(
              text = BidiUtils.ltrIsolate("SHA-256: ${cert.sha256Fingerprint}"),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            if (cert.sans.isNotEmpty()) {
              Text(
                text = "SANs: ${BidiUtils.ltrIsolate(cert.sans.joinToString(", "))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HttpHeadersLabScreen(
  prefillTarget: String?,
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: NetworkLabToolsViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val serverState by viewModel.practiceServerState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current

  LaunchedEffect(prefillTarget) {
    if (!prefillTarget.isNullOrBlank()) {
      viewModel.setHeadersUrl(prefillTarget)
    }
  }

  val shareText =
    state.headersResult?.let { r ->
      buildString {
        appendLine("GunzRadar HTTP Headers Audit: ${r.finalUrl} (HTTP ${r.statusCode})")
        appendLine("Score: ${r.score} / 100")
        r.findings.forEach { f ->
          appendLine("- ${f.headerName}: ${if (f.present) f.value else "MISSING"} -> ${if (f.passed) "PASS" else f.adviceKey}")
        }
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool4_title),
    explanationText = stringResource(R.string.tool4_explain),
    shareText = shareText,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      LabSectionCard {
        OutlinedTextField(
          value = state.headersUrl,
          onValueChange = viewModel::setHeadersUrl,
          label = { Text(stringResource(R.string.tool4_url_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("headers_url_input"),
        )

        if (serverState.running) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            OutlinedButton(onClick = { viewModel.setHeadersUrl("${serverState.baseUrl}/missing-headers") }) {
              Text(text = stringResource(R.string.tool4_lab_missing_btn))
            }
            OutlinedButton(onClick = { viewModel.setHeadersUrl("${serverState.baseUrl}/hardened") }) {
              Text(text = stringResource(R.string.tool4_lab_hardened_btn))
            }
          }
        }

        if (!state.headersError.isNullOrBlank()) {
          Text(
            text = BidiUtils.ltrIsolate(state.headersError.orEmpty()),
            style = MaterialTheme.typography.bodySmall,
            color = extended.risk,
          )
        }

        Button(
          onClick = viewModel::runHeadersAudit,
          enabled = !state.headersChecking && state.headersUrl.isNotBlank(),
          modifier = Modifier.fillMaxWidth().testTag("headers_run_btn"),
        ) {
          if (state.headersChecking) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(8.dp))
          }
          Text(
            text =
              if (state.headersChecking) stringResource(R.string.seclab_running)
              else stringResource(R.string.seclab_run_check),
          )
        }
      }
    }

    state.headersResult?.let { res ->
      item {
        LabSectionCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.tool4_score_fmt, BidiUtils.formatScoreRatio(res.score, 100)),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = BidiUtils.ltrIsolate("HTTP ${res.statusCode} • ${res.finalUrl}"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            RiskBadgeChip(riskLevel = res.riskLevel)
          }

          if (res.serverBanner.isNotBlank()) {
            Text(
              text = BidiUtils.ltrIsolate("Server: ${res.serverBanner}"),
              style = MaterialTheme.typography.labelMedium,
              color = extended.caution,
            )
          }
        }
      }

      items(res.findings, key = { it.headerName }) { h ->
        val accent =
          when {
            h.passed -> extended.safe
            h.present -> extended.caution
            else -> extended.risk
          }
        LabSectionCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = BidiUtils.ltrIsolate(h.headerName),
              style = MaterialTheme.typography.titleSmall,
            )
            Surface(
              color = accent.copy(alpha = 0.14f),
              shape = MaterialTheme.shapes.small,
            ) {
              Text(
                text =
                  if (h.present) stringResource(R.string.tool4_header_present)
                  else stringResource(R.string.tool4_header_missing),
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
          if (h.value.isNotBlank()) {
            Text(
              text = BidiUtils.ltrIsolate(h.value),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (!h.passed) {
            Text(
              text = BidiUtils.ltrIsolate(h.adviceKey),
              style = MaterialTheme.typography.bodySmall,
              color = accent,
            )
          }
        }
      }
    }
  }
}

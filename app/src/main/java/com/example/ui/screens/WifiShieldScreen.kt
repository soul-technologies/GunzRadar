package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.ShieldCheckItem
import com.example.domain.model.ShieldCheckKind
import com.example.domain.model.ShieldCheckStatus
import com.example.domain.model.ShieldReportRecord
import com.example.domain.model.UiState
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.components.SafetyScoreGauge
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.WifiShieldViewModel

@Composable
fun WifiShieldScreen(
  userId: String,
  onShowSnackbar: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val viewModel: WifiShieldViewModel =
    hiltViewModel<WifiShieldViewModel, WifiShieldViewModel.Factory>(key = userId) { factory ->
      factory.create(userId)
    }
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val historyState by viewModel.reportHistory.collectAsStateWithLifecycle()
  val localizedContext = LocalContext.current

  LaunchedEffect(userId) {
    if (state.latestResult == null) {
      viewModel.runAudit(localizedContext)
    }
  }

  val savedMsg = stringResource(R.string.shield_report_saved)
  if (state.actionMessage != null) {
    val msg = if (state.actionMessage == "SAVED") savedMsg else state.actionMessage!!
    onShowSnackbar(msg)
    viewModel.clearMessage()
  }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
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
                  text = result.networkName,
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

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Button(
                onClick = { viewModel.runAudit(localizedContext) },
                enabled = !state.auditing,
                modifier = Modifier.weight(1f).testTag("shield_audit_button"),
              ) {
                if (state.auditing) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(text = stringResource(R.string.shield_auditing))
                } else {
                  Text(text = stringResource(R.string.shield_run_audit))
                }
              }

              if (result != null && result.connectedToWifi) {
                OutlinedButton(
                  onClick = { viewModel.saveLatestReport() },
                  modifier = Modifier.testTag("shield_save_button"),
                ) {
                  Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.action_save))
                }
              }
            }

            DefensiveScopeBanner()
          }
        }
      }

      state.latestResult?.let { result ->
        items(result.checks, key = { it.id }) { check ->
          ShieldCheckCard(check = check)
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
                onDelete = { viewModel.deleteReport(record.id) },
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
}

@Composable
private fun ShieldCheckCard(check: ShieldCheckItem) {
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
    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
    shape = MaterialTheme.shapes.medium,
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
        ) {
          Icon(imageVector = icon, contentDescription = null, tint = statusColor)
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        AssistChip(
          onClick = {},
          label = { Text(text = check.valueBadge, color = statusColor) },
          colors =
            AssistChipDefaults.assistChipColors(containerColor = statusColor.copy(alpha = 0.14f)),
          border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
        )
      }
      Text(
        text = check.detailText,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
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
          text = "${record.networkName} — ${record.safetyScore}/100",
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

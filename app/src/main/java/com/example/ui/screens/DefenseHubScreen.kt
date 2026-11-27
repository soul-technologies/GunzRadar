package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.TheftSirenStatus
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.components.GuestModeBannerCard
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.DefenseHubViewModel
import com.example.util.BidiUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DefenseHubScreen(
  isGuest: Boolean = false,
  onOpenDnsShield: () -> Unit,
  onOpenInspector: () -> Unit,
  onOpenDeviceGuard: () -> Unit,
  onOpenNetworkTools: () -> Unit,
  onOpenReportsArchive: () -> Unit,
  onOpenAcademy: () -> Unit,
  onOpenSecurityLab: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val viewModel: DefenseHubViewModel = hiltViewModel()
  val vpnStats by viewModel.vpnStats.collectAsStateWithLifecycle()
  val guardRunning by viewModel.guardServiceRunning.collectAsStateWithLifecycle()
  val sirenStatus by viewModel.sirenStatus.collectAsStateWithLifecycle()
  val reports by viewModel.reports.collectAsStateWithLifecycle()
  val blocklist by viewModel.blocklistStatus.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current
  val haptic = LocalHapticFeedback.current

  val sirenStatusText =
    when (sirenStatus) {
      TheftSirenStatus.DISARMED -> stringResource(R.string.siren_status_disarmed)
      TheftSirenStatus.ARMING_GRACE -> stringResource(R.string.siren_status_grace)
      TheftSirenStatus.ARMED -> stringResource(R.string.siren_status_armed)
      TheftSirenStatus.ALARMING -> stringResource(R.string.siren_status_alarming)
    }

  val totalRules = blocklist.builtInCount + blocklist.downloadedFeedCount + blocklist.customBlockedCount

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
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
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
              )
              Column {
                Text(
                  text = stringResource(R.string.hub_title),
                  style = MaterialTheme.typography.titleLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.hub_subtitle),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            if (isGuest) {
              GuestModeBannerCard()
            } else {
              DefensiveScopeBanner()
            }

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              StatusPillChip(
                label =
                  if (vpnStats.vpnActive) {
                    "${stringResource(R.string.dns_vpn_active)} • ${BidiUtils.ltrIsolate(vpnStats.blockedTodayTotal.toString())}"
                  } else {
                    stringResource(R.string.dns_vpn_inactive)
                  },
                color = if (vpnStats.vpnActive) extended.safe else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              StatusPillChip(
                label =
                  if (guardRunning) "${stringResource(R.string.guard_bg_service_title)} ✓"
                  else stringResource(R.string.android10_nonroot_badge),
                color = if (guardRunning) MaterialTheme.colorScheme.primary else extended.caution,
              )
              if (sirenStatus != TheftSirenStatus.DISARMED) {
                StatusPillChip(
                  label = "${stringResource(R.string.siren_title)}: $sirenStatusText",
                  color = extended.risk,
                )
              }
              StatusPillChip(
                label =
                  "${stringResource(R.string.hub_card_reports_title)}: ${BidiUtils.ltrIsolate(reports.size.toString())}",
                color = extended.neonPurple,
              )
            }
          }
        }
      }

      item {
        HubModuleCard(
          title = stringResource(R.string.hub_card_seclab_title),
          description = stringResource(R.string.hub_card_seclab_desc),
          badge = stringResource(R.string.hub_seclab_badge),
          icon = Icons.Filled.Science,
          accent = MaterialTheme.colorScheme.primary,
          testTag = "hub_card_seclab",
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenSecurityLab()
          },
        )
      }

      item {
        HubModuleCard(
          title = stringResource(R.string.hub_card_dns_title),
          description = stringResource(R.string.hub_card_dns_desc),
          badge =
            stringResource(
              R.string.hub_dns_rules_badge,
              BidiUtils.ltrIsolate(vpnStats.blockedTodayTotal.toString()),
              BidiUtils.ltrIsolate(totalRules.toString()),
            ),
          icon = Icons.Filled.Dns,
          accent = MaterialTheme.colorScheme.primary,
          testTag = "hub_card_dns",
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenDnsShield()
          },
        )
      }

      item {
        HubModuleCard(
          title = stringResource(R.string.hub_card_inspector_title),
          description = stringResource(R.string.hub_card_inspector_desc),
          badge = stringResource(R.string.android10_nonroot_badge),
          icon = Icons.Filled.Policy,
          accent = extended.neonPurple,
          testTag = "hub_card_inspector",
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenInspector()
          },
        )
      }

      item {
        HubModuleCard(
          title = stringResource(R.string.hub_card_device_title),
          description = stringResource(R.string.hub_card_device_desc),
          badge = sirenStatusText,
          icon = Icons.Filled.NotificationsActive,
          accent = if (sirenStatus == TheftSirenStatus.ALARMING) extended.risk else extended.caution,
          testTag = "hub_card_device",
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenDeviceGuard()
          },
        )
      }

      item {
        HubModuleCard(
          title = stringResource(R.string.hub_card_network_title),
          description = stringResource(R.string.hub_card_network_desc),
          badge = stringResource(R.string.nettools_title),
          icon = Icons.Filled.Router,
          accent = extended.safe,
          testTag = "hub_card_network",
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenNetworkTools()
          },
        )
      }

      item {
        HubModuleCard(
          title = stringResource(R.string.hub_card_reports_title),
          description = stringResource(R.string.hub_card_reports_desc),
          badge = stringResource(R.string.hub_reports_badge, BidiUtils.ltrIsolate(reports.size.toString())),
          icon = Icons.Filled.PictureAsPdf,
          accent = MaterialTheme.colorScheme.primary,
          testTag = "hub_card_reports",
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenReportsArchive()
          },
        )
      }

      item {
        HubModuleCard(
          title = stringResource(R.string.hub_card_academy_title),
          description = stringResource(R.string.hub_card_academy_desc),
          badge = stringResource(R.string.iot_guide_title),
          icon = Icons.Filled.School,
          accent = extended.neonPurple,
          testTag = "hub_card_academy",
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenAcademy()
          },
        )
      }
    }
  }
}

@Composable
private fun StatusPillChip(
  label: String,
  color: Color,
) {
  Surface(
    color = color.copy(alpha = 0.14f),
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = color,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
    )
  }
}

@Composable
private fun HubModuleCard(
  title: String,
  description: String,
  badge: String,
  icon: ImageVector,
  accent: Color,
  testTag: String,
  onClick: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().testTag(testTag).clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Surface(
        color = accent.copy(alpha = 0.16f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.size(48.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(imageVector = icon, contentDescription = null, tint = accent)
        }
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = description,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = badge,
          style = MaterialTheme.typography.labelSmall,
          color = accent,
        )
      }
      Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = title,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

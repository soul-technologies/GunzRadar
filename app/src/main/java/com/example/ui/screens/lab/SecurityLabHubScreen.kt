package com.example.ui.screens.lab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.domain.model.LabToolId
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.SecurityLabHubViewModel
import com.example.util.BidiUtils

private data class LabToolCardMeta(
  val id: LabToolId,
  val titleRes: Int,
  val descRes: Int,
  val icon: ImageVector,
)

@Composable
fun SecurityLabHubScreen(
  onBack: () -> Unit,
  onOpenTool: (LabToolId) -> Unit,
  onOpenLearningLab: () -> Unit,
  onOpenExtraTools: () -> Unit,
  onOpenOffenseLab: () -> Unit,
  onOpenIrForge: () -> Unit,
  onOpenNfcLab: () -> Unit,
  onOpenOffenseLab: () -> Unit,
  onOpenIrForge: () -> Unit,
  onOpenNfcLab: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  val viewModel: SecurityLabHubViewModel = hiltViewModel()
  val serverState by viewModel.practiceServerState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current
  val haptic = LocalHapticFeedback.current

  val tools =
    listOf(
      LabToolCardMeta(LabToolId.PORT_SCANNER, R.string.tool1_title, R.string.tool1_short_desc, Icons.Filled.Radar),
      LabToolCardMeta(LabToolId.DEFAULT_CRED_CHECKER, R.string.tool2_title, R.string.tool2_short_desc, Icons.Filled.Password),
      LabToolCardMeta(LabToolId.TLS_CHECKER, R.string.tool3_title, R.string.tool3_short_desc, Icons.Filled.EnhancedEncryption),
      LabToolCardMeta(LabToolId.HTTP_HEADERS, R.string.tool4_title, R.string.tool4_short_desc, Icons.Filled.Http),
      LabToolCardMeta(LabToolId.PASSIVE_RECON, R.string.tool5_title, R.string.tool5_short_desc, Icons.Filled.Public),
      LabToolCardMeta(LabToolId.CRYPTO_UTILS, R.string.tool6_title, R.string.tool6_short_desc, Icons.Filled.Key),
      LabToolCardMeta(LabToolId.APK_ANALYZER, R.string.tool7_title, R.string.tool7_short_desc, Icons.Filled.Android),
      LabToolCardMeta(LabToolId.WIFI_ANALYZER, R.string.tool8_title, R.string.tool8_short_desc, Icons.Filled.Wifi),
      LabToolCardMeta(LabToolId.PING_TRACE_CONNS, R.string.tool9_title, R.string.tool9_short_desc, Icons.Filled.Route),
      LabToolCardMeta(LabToolId.ROGUE_DHCP_ARP, R.string.tool10_title, R.string.tool10_short_desc, Icons.Filled.Router),
    )

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("seclab_hub_back_btn")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(R.string.seclab_hub_title), style = MaterialTheme.typography.titleLarge)
            Text(
              text = stringResource(R.string.seclab_hub_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      item { DefensiveScopeBanner() }

      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
          shape = MaterialTheme.shapes.medium,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Dns,
                contentDescription = null,
                tint = if (serverState.running) extended.safe else MaterialTheme.colorScheme.primary,
              )
              Text(
                text =
                  if (serverState.running) {
                    stringResource(R.string.lab_srv_running, BidiUtils.ltrIsolate(serverState.baseUrl))
                  } else {
                    "${stringResource(R.string.lab_srv_title)}: ${stringResource(R.string.lab_srv_stopped)}"
                  },
                style = MaterialTheme.typography.labelLarge,
                color = if (serverState.running) extended.safe else MaterialTheme.colorScheme.onSurface,
              )
            }
            Button(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenLearningLab()
              },
              modifier = Modifier.fillMaxWidth().testTag("seclab_to_learning_lab_btn"),
            ) {
              Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(text = stringResource(R.string.seclab_open_learning_lab))
            }
          }
        }
      }

      item {
        androidx.compose.material3.OutlinedButton(
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenExtraTools()
          },
          modifier = Modifier.fillMaxWidth().testTag("seclab_to_extra_tools_btn"),
        ) {
          Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(text = stringResource(R.string.xt_hub_button))
        }
      }

      item {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          androidx.compose.material3.OutlinedButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onOpenOffenseLab() }, modifier = Modifier.weight(1f).testTag("seclab_to_offense_lab_btn")) {
            Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.of_title))
          }
          androidx.compose.material3.OutlinedButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onOpenIrForge() }, modifier = Modifier.weight(1f).testTag("seclab_to_ir_btn")) {
            Icon(Icons.Filled.SettingsRemote, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          androidx.compose.material3.OutlinedButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onOpenNfcLab() }, modifier = Modifier.weight(1f).testTag("seclab_to_nfc_btn")) {
            Icon(Icons.Filled.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
          }
        }
      }

      item {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          androidx.compose.material3.OutlinedButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onOpenOffenseLab() }, modifier = Modifier.weight(1f).testTag("seclab_to_offense_lab_btn")) {
            Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.of_title))
          }
          androidx.compose.material3.OutlinedButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onOpenIrForge() }, modifier = Modifier.weight(1f).testTag("seclab_to_ir_btn")) {
            Icon(Icons.Filled.SettingsRemote, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          androidx.compose.material3.OutlinedButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onOpenNfcLab() }, modifier = Modifier.weight(1f).testTag("seclab_to_nfc_btn")) {
            Icon(Icons.Filled.Nfc, contentDescription = null, modifier = Modifier.size(18.dp))
          }
        }
      }

      items(tools, key = { it.id.name }) { tool ->
        val accent: Color =
          when (tool.id) {
            LabToolId.PORT_SCANNER, LabToolId.TLS_CHECKER, LabToolId.WIFI_ANALYZER -> MaterialTheme.colorScheme.primary
            LabToolId.DEFAULT_CRED_CHECKER, LabToolId.ROGUE_DHCP_ARP -> extended.caution
            LabToolId.PASSIVE_RECON, LabToolId.CRYPTO_UTILS, LabToolId.APK_ANALYZER -> extended.neonPurple
            else -> extended.safe
          }

        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
          shape = MaterialTheme.shapes.medium,
          modifier =
            Modifier.fillMaxWidth()
              .testTag("seclab_tool_card_${tool.id.name}")
              .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenTool(tool.id)
              },
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Surface(
              color = accent.copy(alpha = 0.14f),
              shape = MaterialTheme.shapes.medium,
              modifier = Modifier.size(46.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(imageVector = tool.icon, contentDescription = null, tint = accent)
              }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(text = stringResource(tool.titleRes), style = MaterialTheme.typography.titleMedium)
              Text(
                text = stringResource(tool.descRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
              contentDescription = stringResource(tool.titleRes),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.analyzer.WifiSignalAnalyzer
import com.example.domain.model.EncryptionType
import com.example.domain.model.UiState
import com.example.domain.model.WifiNetworkItem
import com.example.domain.model.WifiSnapshotRecord
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.components.LiveSignalMeter
import com.example.ui.components.PermissionRationaleCard
import com.example.ui.components.RadarSweepVisual
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.WifiFilterMode
import com.example.ui.viewmodel.WifiRadarViewModel
import com.example.util.PermissionHelper

@Composable
fun WifiRadarScreen(
  userId: String,
  onShowSnackbar: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val viewModel: WifiRadarViewModel =
    hiltViewModel<WifiRadarViewModel, WifiRadarViewModel.Factory>(key = userId) { factory ->
      factory.create(userId)
    }
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snapshotsState by viewModel.savedSnapshots.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val requiredPermissions = remember { PermissionHelper.wifiPermissions() }
  var hasPermission by remember {
    mutableStateOf(PermissionHelper.hasAllPermissions(context, requiredPermissions))
  }
  var permanentlyDenied by remember { mutableStateOf(false) }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      result ->
      val granted = result.values.all { it }
      hasPermission = granted
      if (granted) {
        permanentlyDenied = false
        viewModel.startScanning()
      } else {
        val activity = context as? Activity
        permanentlyDenied =
          activity != null &&
            requiredPermissions.any { perm ->
              !ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
            }
      }
    }

  DisposableEffect(hasPermission) {
    if (hasPermission) {
      viewModel.startScanning()
    }
    onDispose { viewModel.stopScanning() }
  }

  val savedMessage = stringResource(R.string.wifi_snapshot_saved)
  if (state.actionMessage != null) {
    val msg = if (state.actionMessage == "SAVED") savedMessage else state.actionMessage!!
    onShowSnackbar(msg)
    viewModel.clearMessage()
  }

  val visibleNetworks = viewModel.filteredNetworks(state)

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
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
              ) {
                RadarSweepVisual(
                  modifier = Modifier.size(56.dp),
                  active = state.scanning && hasPermission,
                )
                Column {
                  Text(
                    text = stringResource(R.string.wifi_header_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = stringResource(R.string.wifi_header_subtitle, visibleNetworks.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }

              if (state.scanning) {
                OutlinedButton(
                  onClick = { viewModel.stopScanning() },
                  modifier = Modifier.testTag("wifi_stop_button"),
                ) {
                  Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.action_stop_scan))
                }
              } else {
                Button(
                  onClick = {
                    if (hasPermission) viewModel.startScanning()
                    else permissionLauncher.launch(requiredPermissions)
                  },
                  modifier = Modifier.testTag("wifi_scan_button"),
                ) {
                  Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.action_scan))
                }
              }
            }

            DefensiveScopeBanner()

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilterChip(
                selected = state.filterMode == WifiFilterMode.ALL,
                onClick = { viewModel.setFilter(WifiFilterMode.ALL) },
                label = { Text(stringResource(R.string.wifi_filter_all)) },
              )
              FilterChip(
                selected = state.filterMode == WifiFilterMode.SECURE,
                onClick = { viewModel.setFilter(WifiFilterMode.SECURE) },
                label = { Text(stringResource(R.string.wifi_filter_secure)) },
              )
              FilterChip(
                selected = state.filterMode == WifiFilterMode.OPEN_OR_LEGACY,
                onClick = { viewModel.setFilter(WifiFilterMode.OPEN_OR_LEGACY) },
                label = { Text(stringResource(R.string.wifi_filter_open)) },
              )
            }
          }
        }
      }

      if (!hasPermission) {
        item {
          PermissionRationaleCard(
            title = stringResource(R.string.perm_wifi_title),
            rationale = stringResource(R.string.perm_wifi_rationale),
            permanentlyDenied = permanentlyDenied,
            onRequestPermission = { permissionLauncher.launch(requiredPermissions) },
            onOpenSettings = { PermissionHelper.openAppSettings(context) },
            testTagPrefix = "wifi_perm",
          )
        }
      } else if (!state.wifiEnabled) {
        item {
          Surface(
            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Filled.WifiOff, contentDescription = null, tint = MaterialTheme.colorScheme.error)
              Text(
                text = stringResource(R.string.wifi_disabled_warning),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
      } else if (visibleNetworks.isEmpty()) {
        item {
          Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Wifi,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
              )
              Text(
                text = stringResource(R.string.wifi_empty_title),
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = stringResource(R.string.wifi_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        items(visibleNetworks, key = { "${it.bssid}_${it.frequencyMhz}" }) { network ->
          WifiNetworkCard(
            item = network,
            onSave = { viewModel.saveSnapshot(network) },
          )
        }
      }

      // Saved cloud snapshots section (cached offline in Firestore)
      when (val snapState = snapshotsState) {
        is UiState.Success -> {
          if (snapState.data.isNotEmpty()) {
            item {
              Spacer(modifier = Modifier.height(8.dp))
              Text(
                text = stringResource(R.string.wifi_saved_snapshots, snapState.data.size),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
            items(snapState.data, key = { it.id }) { saved ->
              SavedWifiSnapshotCard(
                record = saved,
                onDelete = { viewModel.deleteSnapshot(saved.id) },
              )
            }
          }
        }
        is UiState.Error -> {
          item {
            Text(
              text = snapState.message,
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
private fun WifiNetworkCard(
  item: WifiNetworkItem,
  onSave: () -> Unit,
) {
  val extended = LocalGunzRadarColors.current
  val encColor =
    when (item.encryption) {
      EncryptionType.WPA3, EncryptionType.WPA2 -> extended.safe
      EncryptionType.WPA, EncryptionType.UNKNOWN -> extended.caution
      EncryptionType.WEP, EncryptionType.OPEN -> extended.risk
    }
  val displayName =
    if (item.hiddenSsid) stringResource(R.string.wifi_hidden_ssid) else item.ssid

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().testTag("wifi_item_card"),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${item.bssid} • ${stringResource(R.string.wifi_channel_label, item.channel, item.frequencyMhz)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          AssistChip(
            onClick = {},
            label = {
              Text(
                text = item.encryption.label,
                style = MaterialTheme.typography.labelSmall,
                color = encColor,
              )
            },
            colors =
              AssistChipDefaults.assistChipColors(
                containerColor = encColor.copy(alpha = 0.14f)
              ),
            border = BorderStroke(1.dp, encColor.copy(alpha = 0.5f)),
          )
          IconButton(
            onClick = onSave,
            modifier = Modifier.testTag("save_wifi_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.BookmarkAdd,
              contentDescription = stringResource(R.string.wifi_save_snapshot),
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      LiveSignalMeter(
        signalPercent = item.signalPercent,
        signalDbm = item.signalDbm,
        signalTier = item.signalTier,
      )
    }
  }
}

@Composable
private fun SavedWifiSnapshotCard(
  record: WifiSnapshotRecord,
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
          text = record.ssid,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            "${record.encryption} • ${stringResource(R.string.wifi_channel_label, record.channel.toInt(), record.frequencyMhz.toInt())} • ${stringResource(R.string.wifi_dbm_value, record.signalDbm.toInt())}",
          style = MaterialTheme.typography.labelSmall,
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

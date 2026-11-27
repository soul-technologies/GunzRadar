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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.example.domain.model.KnownDeviceRecord
import com.example.domain.model.LanDeviceItem
import com.example.domain.model.UiState
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.components.PermissionRationaleCard
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.MyNetworkViewModel
import com.example.util.PermissionHelper

@Composable
fun MyNetworkScreen(
  userId: String,
  modifier: Modifier = Modifier,
) {
  val viewModel: MyNetworkViewModel =
    hiltViewModel<MyNetworkViewModel, MyNetworkViewModel.Factory>(key = userId) { factory ->
      factory.create(userId)
    }
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val knownState by viewModel.knownDevicesState.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val requiredPermissions = remember { PermissionHelper.wifiPermissions() }
  var hasPermission by remember {
    mutableStateOf(PermissionHelper.hasAllPermissions(context, requiredPermissions))
  }
  var permanentlyDenied by remember { mutableStateOf(false) }

  var deviceToLabel by remember { mutableStateOf<LanDeviceItem?>(null) }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      result ->
      val granted = result.values.all { it }
      hasPermission = granted
      if (granted) {
        permanentlyDenied = false
        viewModel.scanHomeNetwork()
      } else {
        val activity = context as? Activity
        permanentlyDenied =
          activity != null &&
            requiredPermissions.any { perm ->
              !ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
            }
      }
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
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(
                  imageVector = Icons.Filled.Lan,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(30.dp),
                )
                Column {
                  Text(
                    text = stringResource(R.string.lan_header_title),
                    style = MaterialTheme.typography.titleLarge,
                  )
                  Text(
                    text =
                      stringResource(R.string.lan_subnet_info, state.subnetLabel, state.gatewayIp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }

              Button(
                onClick = {
                  if (hasPermission) viewModel.scanHomeNetwork()
                  else permissionLauncher.launch(requiredPermissions)
                },
                enabled = !state.scanning,
                modifier = Modifier.testTag("lan_scan_button"),
              ) {
                if (state.scanning) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.action_scanning))
                } else {
                  Text(text = stringResource(R.string.action_scan))
                }
              }
            }

            if (state.discoveredDevices.isNotEmpty()) {
              Text(
                text = stringResource(R.string.lan_devices_count, state.discoveredDevices.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
              )
            }

            DefensiveScopeBanner()
          }
        }
      }

      if (!hasPermission) {
        item {
          PermissionRationaleCard(
            title = stringResource(R.string.perm_lan_title),
            rationale = stringResource(R.string.perm_lan_rationale),
            permanentlyDenied = permanentlyDenied,
            onRequestPermission = { permissionLauncher.launch(requiredPermissions) },
            onOpenSettings = { PermissionHelper.openAppSettings(context) },
            testTagPrefix = "lan_perm",
          )
        }
      } else if (!state.connectedToWifi) {
        item {
          Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = stringResource(R.string.shield_not_on_wifi),
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.padding(16.dp),
            )
          }
        }
      } else if (state.discoveredDevices.isEmpty() && !state.scanning) {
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
                imageVector = Icons.Filled.Devices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
              )
              Text(
                text = stringResource(R.string.lan_empty_title),
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = stringResource(R.string.lan_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        items(state.discoveredDevices, key = { it.ipAddress }) { device ->
          LanDeviceCard(
            device = device,
            onLabelClick = { deviceToLabel = device },
          )
        }
      }

      when (val saved = knownState) {
        is UiState.Success -> {
          if (saved.data.isNotEmpty()) {
            item {
              Text(
                text = stringResource(R.string.lan_saved_devices, saved.data.size),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 6.dp),
              )
            }
            items(saved.data, key = { it.id }) { record ->
              SavedKnownDeviceCard(
                record = record,
                onDelete = { viewModel.deleteSavedDevice(record.ipAddress) },
              )
            }
          }
        }
        is UiState.Error -> {
          item {
            Text(
              text = saved.message,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
        UiState.Loading -> Unit
      }
    }
  }

  deviceToLabel?.let { target ->
    LabelDeviceDialog(
      device = target,
      onDismiss = { deviceToLabel = null },
      onSave = { label, trusted ->
        viewModel.saveDeviceLabel(target, label, trusted)
        deviceToLabel = null
      },
    )
  }
}

@Composable
private fun LanDeviceCard(
  device: LanDeviceItem,
  onLabelClick: () -> Unit,
) {
  val extended = LocalGunzRadarColors.current
  val displayName = device.customLabel.ifBlank { device.deviceName }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    shape = MaterialTheme.shapes.medium,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.weight(1f),
      ) {
        Icon(
          imageVector =
            when {
              device.gateway -> Icons.Filled.Router
              device.currentDevice -> Icons.Filled.Smartphone
              else -> Icons.Filled.Devices
            },
          contentDescription = null,
          tint =
            if (device.gateway) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.primary,
        )
        Column {
          Text(
            text = displayName,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              if (device.reachabilityMs != null && device.reachabilityMs > 0)
                "${device.ipAddress} • ${device.reachabilityMs} ms"
              else device.ipAddress,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (device.currentDevice) {
              AssistChip(
                onClick = {},
                label = { Text(stringResource(R.string.lan_this_phone)) },
              )
            }
            if (device.gateway) {
              AssistChip(
                onClick = {},
                label = { Text(stringResource(R.string.lan_gateway_badge)) },
              )
            }
            if (device.trusted) {
              AssistChip(
                onClick = {},
                leadingIcon = {
                  Icon(
                    Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = extended.safe,
                  )
                },
                label = { Text(stringResource(R.string.lan_trusted_badge), color = extended.safe) },
                colors =
                  AssistChipDefaults.assistChipColors(
                    containerColor = extended.safe.copy(alpha = 0.14f)
                  ),
              )
            }
          }
        }
      }

      OutlinedButton(
        onClick = onLabelClick,
        modifier = Modifier.testTag("label_device_button"),
      ) {
        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = stringResource(R.string.lan_label_action))
      }
    }
  }
}

@Composable
private fun SavedKnownDeviceCard(
  record: KnownDeviceRecord,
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
        Text(text = record.customLabel, style = MaterialTheme.typography.titleMedium)
        Text(
          text = "${record.ipAddress} (${record.deviceName})",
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

@Composable
private fun LabelDeviceDialog(
  device: LanDeviceItem,
  onDismiss: () -> Unit,
  onSave: (String, Boolean) -> Unit,
) {
  var label by remember { mutableStateOf(device.customLabel.ifBlank { device.deviceName }) }
  var trusted by remember { mutableStateOf(device.trusted) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(text = stringResource(R.string.lan_label_dialog_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = device.ipAddress,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        OutlinedTextField(
          value = label,
          onValueChange = { if (it.length <= 60) label = it },
          label = { Text(stringResource(R.string.lan_label_field)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.lan_trusted_toggle),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
          )
          Switch(checked = trusted, onCheckedChange = { trusted = it })
        }
      }
    },
    confirmButton = {
      Button(onClick = { onSave(label, trusted) }) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_close))
      }
    },
  )
}

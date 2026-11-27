package com.example.ui.screens

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.analyzer.WifiSignalAnalyzer
import com.example.domain.model.BleDeviceItem
import com.example.domain.model.ProximityTier
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.components.LiveSignalMeter
import com.example.ui.components.PermissionRationaleCard
import com.example.ui.components.RadarSweepVisual
import com.example.ui.components.SwipeActionContainer
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.BleRadarViewModel
import com.example.util.BidiUtils
import com.example.util.PermissionHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BluetoothRadarScreen(
  onShowSnackbar: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val viewModel: BleRadarViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val requiredPermissions = remember { PermissionHelper.blePermissions() }
  var hasPermission by remember {
    mutableStateOf(PermissionHelper.hasAllPermissions(context, requiredPermissions))
  }
  var permanentlyDenied by remember { mutableStateOf(false) }
  var expandedAddress by remember { mutableStateOf<String?>(null) }

  val enableBtLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
      viewModel.refreshAdapterState()
      if (hasPermission && viewModel.uiState.value.bluetoothEnabled) {
        viewModel.startScan()
      }
    }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      result ->
      val granted = result.values.all { it }
      hasPermission = granted
      if (granted) {
        permanentlyDenied = false
        viewModel.refreshAdapterState()
        viewModel.startScan()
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
    if (hasPermission && state.bluetoothEnabled) {
      viewModel.startScan()
    }
    onDispose { viewModel.stopScan() }
  }

  val visibleDevices = viewModel.visibleDevices(state)
  val refreshedMsg = stringResource(R.string.snack_scan_refreshed)
  val restoredMsg = stringResource(R.string.snack_restored_items)

  PullToRefreshBox(
    isRefreshing = state.isRefreshing,
    onRefresh = {
      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
      if (hasPermission) {
        viewModel.pullToRefresh()
        onShowSnackbar(refreshedMsg)
      } else {
        permissionLauncher.launch(requiredPermissions)
      }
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
                    text = stringResource(R.string.ble_header_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = stringResource(R.string.ble_header_subtitle, visibleDevices.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                  )
                  AnimatedVisibility(visible = state.scanning && hasPermission && state.bluetoothEnabled) {
                    Text(
                      text = stringResource(R.string.wifi_live_updating),
                      style = MaterialTheme.typography.labelSmall,
                      color = LocalGunzRadarColors.current.safe,
                    )
                  }
                }
              }

              if (state.scanning) {
                OutlinedButton(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.stopScan()
                  },
                  modifier = Modifier.testTag("ble_stop_button"),
                ) {
                  Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.action_stop_scan))
                }
              } else {
                Button(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (hasPermission) viewModel.startScan()
                    else permissionLauncher.launch(requiredPermissions)
                  },
                  modifier = Modifier.testTag("ble_scan_button"),
                ) {
                  Icon(
                    Icons.AutoMirrored.Filled.BluetoothSearching,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.action_scan))
                }
              }
            }

            DefensiveScopeBanner()

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              if (state.ignoredAddresses.isNotEmpty()) {
                AssistChip(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.restoreIgnoredDevices()
                    onShowSnackbar(restoredMsg)
                  },
                  leadingIcon = {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                  },
                  label = {
                    Text(stringResource(R.string.action_restore_ignored, state.ignoredAddresses.size))
                  },
                )
              }
              Text(
                text = stringResource(R.string.swipe_to_ignore_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      if (!hasPermission) {
        item {
          PermissionRationaleCard(
            title = stringResource(R.string.perm_ble_title),
            rationale = stringResource(R.string.perm_ble_rationale),
            permanentlyDenied = permanentlyDenied,
            onRequestPermission = { permissionLauncher.launch(requiredPermissions) },
            onOpenSettings = { PermissionHelper.openAppSettings(context) },
            testTagPrefix = "ble_perm",
          )
        }
      } else if (!state.bluetoothEnabled) {
        item {
          Surface(
            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  Icons.Filled.BluetoothDisabled,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.error,
                )
                Text(
                  text = stringResource(R.string.ble_disabled_warning),
                  style = MaterialTheme.typography.bodyMedium,
                )
              }
              Button(
                onClick = {
                  enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                }
              ) {
                Text(text = stringResource(R.string.action_enable_bluetooth))
              }
            }
          }
        }
      } else if (visibleDevices.isEmpty()) {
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
                imageVector = Icons.Filled.Bluetooth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(36.dp),
              )
              Text(
                text = stringResource(R.string.ble_empty_title),
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = stringResource(R.string.ble_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        items(visibleDevices, key = { it.address }) { device ->
          val expanded = expandedAddress == device.address
          val deviceLabel =
            if (device.unknownName) stringResource(R.string.ble_unknown_device) else device.name
          val ignoredToast = stringResource(R.string.snack_ignored_item, BidiUtils.ltrIsolate(deviceLabel))
          SwipeActionContainer(
            isDelete = false,
            onSwiped = {
              viewModel.ignoreDevice(device.address)
              onShowSnackbar(ignoredToast)
            },
          ) {
            BleDeviceCard(
              device = device,
              expanded = expanded,
              onToggleExpand = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                expandedAddress = if (expanded) null else device.address
              },
              onIgnore = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.ignoreDevice(device.address)
                onShowSnackbar(ignoredToast)
              },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun BleDeviceCard(
  device: BleDeviceItem,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onIgnore: () -> Unit,
) {
  val extended = LocalGunzRadarColors.current
  val proximityColor =
    when (device.proximityTier) {
      ProximityTier.IMMEDIATE -> extended.safe
      ProximityTier.NEAR -> MaterialTheme.colorScheme.primary
      ProximityTier.FAR -> extended.caution
    }
  val proximityLabel =
    when (device.proximityTier) {
      ProximityTier.IMMEDIATE -> stringResource(R.string.ble_proximity_immediate)
      ProximityTier.NEAR -> stringResource(R.string.ble_proximity_near)
      ProximityTier.FAR -> stringResource(R.string.ble_proximity_far)
    }

  val displayName =
    if (device.unknownName) stringResource(R.string.ble_unknown_device) else device.name

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
    shape = MaterialTheme.shapes.medium,
    modifier =
      Modifier.fillMaxWidth()
        .animateContentSize(animationSpec = spring())
        .clickable(onClick = onToggleExpand)
        .testTag("ble_device_card"),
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
            text = BidiUtils.ltrIsolate(displayName),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = BidiUtils.formatNetworkId(device.address),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          Column(horizontalAlignment = Alignment.End) {
            Text(
              text = BidiUtils.ltrIsolate(stringResource(R.string.ble_distance_meters, device.estimatedDistanceMeters)),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            AssistChip(
              onClick = onToggleExpand,
              label = {
                Text(
                  text = proximityLabel,
                  style = MaterialTheme.typography.labelSmall,
                  color = proximityColor,
                )
              },
              colors =
                AssistChipDefaults.assistChipColors(
                  containerColor = proximityColor.copy(alpha = 0.14f)
                ),
              border = BorderStroke(1.dp, proximityColor.copy(alpha = 0.5f)),
            )
          }
          Icon(
            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = stringResource(R.string.tap_for_details),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp),
          )
        }
      }

      LiveSignalMeter(
        signalPercent = device.signalPercent,
        signalDbm = device.rssiDbm,
        signalTier = WifiSignalAnalyzer.classifySignal(device.rssiDbm),
      )

      if (expanded) {
        Surface(
          color = MaterialTheme.colorScheme.surface,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = stringResource(R.string.ble_tx_power_detail, BidiUtils.formatDbm(device.txPowerDbm)),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(onClick = onIgnore) {
              Icon(Icons.Filled.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(text = stringResource(R.string.action_ignore))
            }
          }
        }
      }
    }
  }
}

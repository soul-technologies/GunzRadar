package com.example.ui.screens

import android.app.Activity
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.preferences.GUEST_USER_ID
import com.example.domain.model.EncryptionType
import com.example.domain.model.UiState
import com.example.domain.model.WifiNetworkItem
import com.example.domain.model.WifiSnapshotRecord
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.components.GuestModeBannerCard
import com.example.ui.components.LiveSignalMeter
import com.example.ui.components.PermissionRationaleCard
import com.example.ui.components.RadarSweepVisual
import com.example.ui.components.SwipeActionContainer
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.WifiFilterMode
import com.example.ui.viewmodel.WifiRadarViewModel
import com.example.util.BidiUtils
import com.example.util.PermissionHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
  val isGuest = userId == GUEST_USER_ID

  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val requiredPermissions = remember { PermissionHelper.wifiPermissions() }
  var hasPermission by remember {
    mutableStateOf(PermissionHelper.hasAllPermissions(context, requiredPermissions))
  }
  var permanentlyDenied by remember { mutableStateOf(false) }
  var expandedBssid by remember { mutableStateOf<String?>(null) }
  var pendingDeleteSnapshot by remember { mutableStateOf<WifiSnapshotRecord?>(null) }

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
  val refreshedMessage = stringResource(R.string.snack_scan_refreshed)
  val restoredMessage = stringResource(R.string.snack_restored_items)
  val deletedMessage = stringResource(R.string.snack_snapshot_deleted)
  LaunchedEffect(state.actionMessage) {
    val raw = state.actionMessage
    if (raw != null) {
      val msg =
        when (raw) {
          "SAVED" -> savedMessage
          "REFRESHED" -> refreshedMessage
          "RESTORED" -> restoredMessage
          "DELETED" -> deletedMessage
          else -> raw
        }
      onShowSnackbar(msg)
      viewModel.clearMessage()
    }
  }

  val visibleNetworks = viewModel.filteredNetworks(state)

  PullToRefreshBox(
    isRefreshing = state.isRefreshing,
    onRefresh = {
      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
      if (hasPermission) viewModel.pullToRefresh()
      else permissionLauncher.launch(requiredPermissions)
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
                    text = stringResource(R.string.wifi_header_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = stringResource(R.string.wifi_header_subtitle, visibleNetworks.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  AnimatedVisibility(visible = state.scanning && hasPermission && state.wifiEnabled) {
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
                    viewModel.stopScanning()
                  },
                  modifier = Modifier.testTag("wifi_stop_button"),
                ) {
                  Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(text = stringResource(R.string.action_stop_scan))
                }
              } else {
                Button(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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

            if (isGuest) {
              GuestModeBannerCard()
            } else {
              DefensiveScopeBanner()
            }

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FilterChip(
                selected = state.filterMode == WifiFilterMode.ALL,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  viewModel.setFilter(WifiFilterMode.ALL)
                },
                label = { Text(stringResource(R.string.wifi_filter_all)) },
              )
              FilterChip(
                selected = state.filterMode == WifiFilterMode.SECURE,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  viewModel.setFilter(WifiFilterMode.SECURE)
                },
                label = { Text(stringResource(R.string.wifi_filter_secure)) },
              )
              FilterChip(
                selected = state.filterMode == WifiFilterMode.OPEN_OR_LEGACY,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  viewModel.setFilter(WifiFilterMode.OPEN_OR_LEGACY)
                },
                label = { Text(stringResource(R.string.wifi_filter_open)) },
              )
              if (state.ignoredBssids.isNotEmpty()) {
                AssistChip(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.restoreIgnoredNetworks()
                  },
                  leadingIcon = {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                  },
                  label = {
                    Text(stringResource(R.string.action_restore_ignored, state.ignoredBssids.size))
                  },
                )
              }
            }

            Text(
              text = stringResource(R.string.swipe_to_ignore_hint),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
          val keyStr = "${network.bssid}_${network.frequencyMhz}"
          val expanded = expandedBssid == keyStr
          val hiddenLabel =
            if (network.hiddenSsid) stringResource(R.string.wifi_hidden_ssid) else network.ssid
          val ignoredToast = stringResource(R.string.snack_ignored_item, BidiUtils.ltrIsolate(hiddenLabel))
          SwipeActionContainer(
            isDelete = false,
            onSwiped = {
              viewModel.ignoreNetwork(network.bssid)
              onShowSnackbar(ignoredToast)
            },
          ) {
            WifiNetworkCard(
              item = network,
              expanded = expanded,
              onToggleExpand = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                expandedBssid = if (expanded) null else keyStr
              },
              onSave = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.saveSnapshot(network)
              },
              onIgnore = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.ignoreNetwork(network.bssid)
                onShowSnackbar(ignoredToast)
              },
            )
          }
        }
      }

      // Saved snapshots section (Firestore offline-cached when signed in, local JSON in Guest Mode)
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
                onDelete = { pendingDeleteSnapshot = saved },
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

  pendingDeleteSnapshot?.let { target ->
    ConfirmActionDialog(
      title = stringResource(R.string.action_delete),
      body = "${target.ssid} (${BidiUtils.ltrIsolate(target.bssid)})",
      confirmLabel = stringResource(R.string.action_delete),
      destructive = true,
      onConfirm = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.deleteSnapshot(target.id)
        pendingDeleteSnapshot = null
      },
      onDismiss = { pendingDeleteSnapshot = null },
    )
  }
}

@Composable
private fun WifiNetworkCard(
  item: WifiNetworkItem,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onSave: () -> Unit,
  onIgnore: () -> Unit,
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
  val bandLabel =
    when {
      item.frequencyMhz >= 5925 -> stringResource(R.string.wifi_band_6)
      item.frequencyMhz >= 4900 -> stringResource(R.string.wifi_band_5)
      else -> stringResource(R.string.wifi_band_24)
    }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
    shape = MaterialTheme.shapes.medium,
    modifier =
      Modifier.fillMaxWidth()
        .animateContentSize(animationSpec = spring())
        .clickable(onClick = onToggleExpand)
        .testTag("wifi_item_card"),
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
            text =
              "${BidiUtils.formatNetworkId(item.bssid)} • ${BidiUtils.ltrIsolate(stringResource(R.string.wifi_channel_label, item.channel, item.frequencyMhz))}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          AssistChip(
            onClick = onToggleExpand,
            label = {
              Text(
                text = BidiUtils.ltrIsolate(item.encryption.label),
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
          Icon(
            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = stringResource(R.string.tap_for_details),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp),
          )
        }
      }

      LiveSignalMeter(
        signalPercent = item.signalPercent,
        signalDbm = item.signalDbm,
        signalTier = item.signalTier,
      )

      if (expanded) {
        Surface(
          color = MaterialTheme.colorScheme.surface,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = BidiUtils.ltrIsolate(bandLabel),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text =
                if (item.encryption == EncryptionType.WPA3 || item.encryption == EncryptionType.WPA2)
                  stringResource(R.string.wifi_detail_advice_secure)
                else stringResource(R.string.wifi_detail_advice_open),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = onSave,
                modifier = Modifier.weight(1f).testTag("save_wifi_button"),
              ) {
                Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.wifi_save_snapshot))
              }
              OutlinedButton(
                onClick = onIgnore,
                modifier = Modifier.weight(1f),
              ) {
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
          text = BidiUtils.ltrIsolate(record.ssid),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            "${BidiUtils.ltrIsolate(record.encryption)} • ${BidiUtils.ltrIsolate(stringResource(R.string.wifi_channel_label, record.channel.toInt(), record.frequencyMhz.toInt()))} • ${BidiUtils.formatDbm(record.signalDbm.toInt())}",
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

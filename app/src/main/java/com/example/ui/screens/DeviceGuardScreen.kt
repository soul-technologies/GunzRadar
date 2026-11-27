package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.TheftSirenStatus
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.HonestLimitationBanner
import com.example.ui.components.PermissionRationaleCard
import com.example.ui.components.PinInputDialog
import com.example.ui.components.RiskBadgeChip
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.DeviceGuardViewModel
import com.example.util.BidiUtils
import com.example.util.PermissionHelper

private enum class PrivacyFilter { ALL, CAMERA, MIC, LOCATION }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DeviceGuardScreen(
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  val viewModel: DeviceGuardViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val sirenStatus by viewModel.sirenStatus.collectAsStateWithLifecycle()
  val sirenReason by viewModel.sirenReason.collectAsStateWithLifecycle()
  val usbAlerts by viewModel.usbAlerts.collectAsStateWithLifecycle()
  val cellHistory by viewModel.cellHistory.collectAsStateWithLifecycle()
  val guardRunning by viewModel.guardServiceRunning.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val extended = LocalGunzRadarColors.current
  val cellPermissions = remember { PermissionHelper.wifiPermissions() }
  var hasCellPerm by remember {
    mutableStateOf(PermissionHelper.hasAllPermissions(context, cellPermissions))
  }
  val cellPermLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
      hasCellPerm = res.values.all { it }
      if (hasCellPerm) viewModel.sampleCellTower()
    }

  var showGuardConfirm by remember { mutableStateOf(false) }
  var pendingGuardTarget by remember { mutableStateOf(false) }
  var showArmConfirm by remember { mutableStateOf(false) }
  var showPinSetup by remember { mutableStateOf(false) }
  var showDisarmPinDialog by remember { mutableStateOf(false) }
  var pinError by remember { mutableStateOf<String?>(null) }
  var privacyFilter by remember { mutableStateOf(PrivacyFilter.ALL) }
  var expandedPrivacyPkg by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(Unit) {
    viewModel.refreshAccessibility()
    viewModel.refreshPrivacyApps(false)
    if (hasCellPerm) viewModel.sampleCellTower()
  }

  val filteredPrivacyApps =
    remember(state.privacyApps, privacyFilter) {
      when (privacyFilter) {
        PrivacyFilter.ALL -> state.privacyApps
        PrivacyFilter.CAMERA -> state.privacyApps.filter { it.hasCamera }
        PrivacyFilter.MIC -> state.privacyApps.filter { it.hasMic }
        PrivacyFilter.LOCATION -> state.privacyApps.filter { it.hasLocation }
      }
    }

  val sirenStatusText =
    when (sirenStatus) {
      TheftSirenStatus.DISARMED -> stringResource(R.string.siren_status_disarmed)
      TheftSirenStatus.ARMING_GRACE -> stringResource(R.string.siren_status_grace)
      TheftSirenStatus.ARMED -> stringResource(R.string.siren_status_armed)
      TheftSirenStatus.ALARMING -> stringResource(R.string.siren_status_alarming)
    }

  PullToRefreshBox(
    isRefreshing = state.loadingAccessibility || state.loadingPrivacy || state.samplingCell,
    onRefresh = {
      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
      viewModel.refreshAccessibility()
      viewModel.refreshPrivacyApps(false)
      if (hasCellPerm) viewModel.sampleCellTower()
      onShowSnackbar(context.getString(R.string.snack_scan_refreshed))
    },
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("guard_back_button")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
          Text(
            text = stringResource(R.string.guard_title),
            style = MaterialTheme.typography.titleLarge,
          )
        }
      }

      // Feature 10: Anti-Theft Siren with Confirm & PIN
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border =
            BorderStroke(
              1.dp,
              if (sirenStatus == TheftSirenStatus.ALARMING) extended.risk
              else MaterialTheme.colorScheme.outline,
            ),
          shape = MaterialTheme.shapes.large,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.VolumeUp,
                contentDescription = null,
                tint = if (sirenStatus == TheftSirenStatus.DISARMED) MaterialTheme.colorScheme.primary else extended.risk,
              )
              Text(text = stringResource(R.string.siren_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
              text = stringResource(R.string.siren_desc),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text =
                stringResource(R.string.siren_status_line, sirenStatusText) +
                  if (sirenReason.isNotBlank()) " — $sirenReason" else "",
              style = MaterialTheme.typography.labelMedium,
              color = if (sirenStatus == TheftSirenStatus.DISARMED) extended.safe else extended.risk,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              if (sirenStatus == TheftSirenStatus.DISARMED) {
                Button(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showArmConfirm = true
                  },
                  modifier = Modifier.weight(1f).testTag("siren_arm_button"),
                ) {
                  Text(text = stringResource(R.string.siren_arm_btn))
                }
                OutlinedButton(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showPinSetup = true
                  }
                ) {
                  Text(text = stringResource(R.string.siren_pin_btn))
                }
              } else {
                Button(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    pinError = null
                    showDisarmPinDialog = true
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = extended.risk),
                  modifier = Modifier.fillMaxWidth().testTag("siren_disarm_button"),
                ) {
                  Text(text = stringResource(R.string.siren_disarm_btn))
                }
              }
            }
          }
        }
      }

      // Feature 3 & 11: Public Wi-Fi Auto-Prompt & USB Warning Guard Service
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                  Text(
                    text = stringResource(R.string.guard_bg_service_title),
                    style = MaterialTheme.typography.titleMedium,
                  )
                  Text(
                    text = stringResource(R.string.guard_bg_service_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Switch(
                checked = guardRunning,
                onCheckedChange = { target ->
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  pendingGuardTarget = target
                  showGuardConfirm = true
                },
                modifier = Modifier.testTag("guard_service_switch"),
              )
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(Icons.Filled.Usb, contentDescription = null, tint = extended.caution, modifier = Modifier.size(18.dp))
              Text(text = stringResource(R.string.usb_title), style = MaterialTheme.typography.titleSmall)
            }
            if (usbAlerts.isEmpty()) {
              Text(
                text = stringResource(R.string.usb_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              usbAlerts.take(5).forEach { event ->
                Surface(
                  color = MaterialTheme.colorScheme.surface,
                  shape = MaterialTheme.shapes.small,
                ) {
                  Text(
                    text = "${event.summary} (${BidiUtils.ltrIsolate(event.modeFlags)})",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                  )
                }
              }
            }
          }
        }
      }

      // Feature 13: Cell Tower Change Detector (Indicative Only)
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Filled.CellTower, contentDescription = null, tint = extended.caution)
                Text(text = stringResource(R.string.cell_title), style = MaterialTheme.typography.titleMedium)
              }
              OutlinedButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  if (hasCellPerm) viewModel.sampleCellTower()
                  else cellPermLauncher.launch(cellPermissions)
                },
                enabled = !state.samplingCell,
                modifier = Modifier.testTag("cell_sample_button"),
              ) {
                Text(text = stringResource(R.string.cell_sample_btn))
              }
            }

            HonestLimitationBanner(text = stringResource(R.string.cell_indicative_note))

            if (!hasCellPerm) {
              PermissionRationaleCard(
                title = stringResource(R.string.perm_cell_title),
                rationale = stringResource(R.string.perm_cell_rationale),
                permanentlyDenied = false,
                onRequestPermission = { cellPermLauncher.launch(cellPermissions) },
                onOpenSettings = { PermissionHelper.openAppSettings(context) },
                testTagPrefix = "cell_perm",
              )
            }

            state.cellError?.let { err ->
              Text(text = BidiUtils.ltrIsolate(err), style = MaterialTheme.typography.bodySmall, color = extended.caution)
            }

            cellHistory.take(6).forEach { cell ->
              Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.small,
              ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                  Text(
                    text =
                      stringResource(
                        R.string.cell_snapshot_line,
                        BidiUtils.ltrIsolate(cell.radioType),
                        BidiUtils.ltrIsolate("${cell.mcc}-${cell.mnc}"),
                        BidiUtils.ltrIsolate(cell.lacOrTac.toString()),
                        BidiUtils.ltrIsolate(cell.cellId.toString()),
                        BidiUtils.formatDbm(cell.dbm),
                      ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (cell.suspiciousChange) extended.risk else MaterialTheme.colorScheme.onSurface,
                  )
                  if (cell.suspiciousChange && cell.warningDetail.isNotBlank()) {
                    Text(
                      text = cell.warningDetail,
                      style = MaterialTheme.typography.bodySmall,
                      color = extended.risk,
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Feature 7: Accessibility Services Audit
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Filled.AccessibilityNew, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(text = stringResource(R.string.acc_title), style = MaterialTheme.typography.titleMedium)
              }
              OutlinedButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                modifier = Modifier.testTag("accessibility_settings_button"),
              ) {
                Text(text = stringResource(R.string.acc_open_settings))
              }
            }

            if (state.accessibilityServices.isEmpty()) {
              Text(
                text = stringResource(R.string.acc_none_enabled),
                style = MaterialTheme.typography.bodySmall,
                color = extended.safe,
              )
            } else {
              state.accessibilityServices.forEach { item ->
                Surface(
                  color = MaterialTheme.colorScheme.surface,
                  shape = MaterialTheme.shapes.small,
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(text = item.label, style = MaterialTheme.typography.titleSmall)
                      Text(
                        text = BidiUtils.ltrIsolate(item.packageName),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      Text(
                        text = item.reasonSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    RiskBadgeChip(riskLevel = item.riskLevel)
                  }
                }
              }
            }
          }
        }
      }

      // Feature 20: App Privacy Permissions Summary
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.PrivacyTip, contentDescription = null, tint = extended.neonPurple)
              Text(text = stringResource(R.string.priv_title), style = MaterialTheme.typography.titleMedium)
            }
            HonestLimitationBanner(text = stringResource(R.string.priv_honest_note))

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FilterChip(
                selected = privacyFilter == PrivacyFilter.ALL,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  privacyFilter = PrivacyFilter.ALL
                },
                label = { Text(stringResource(R.string.wifi_filter_all)) },
              )
              FilterChip(
                selected = privacyFilter == PrivacyFilter.CAMERA,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  privacyFilter = PrivacyFilter.CAMERA
                },
                label = { Text(stringResource(R.string.priv_filter_camera)) },
              )
              FilterChip(
                selected = privacyFilter == PrivacyFilter.MIC,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  privacyFilter = PrivacyFilter.MIC
                },
                label = { Text(stringResource(R.string.priv_filter_mic)) },
              )
              FilterChip(
                selected = privacyFilter == PrivacyFilter.LOCATION,
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  privacyFilter = PrivacyFilter.LOCATION
                },
                label = { Text(stringResource(R.string.priv_filter_gps)) },
              )
            }

            val camLabel = stringResource(R.string.priv_filter_camera)
            val micLabel = stringResource(R.string.priv_filter_mic)
            val gpsLabel = stringResource(R.string.priv_filter_gps)
            val contactsLabel = stringResource(R.string.priv_filter_contacts)

            filteredPrivacyApps.take(25).forEach { app ->
              val expanded = expandedPrivacyPkg == app.packageName
              Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.small,
                modifier =
                  Modifier.fillMaxWidth()
                    .animateContentSize(animationSpec = spring())
                    .clickable {
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      expandedPrivacyPkg = if (expanded) null else app.packageName
                    },
              ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(text = app.appName, style = MaterialTheme.typography.titleSmall)
                      val summary = buildList {
                        if (app.hasCamera) add(if (app.cameraGranted) "$camLabel ✓" else camLabel)
                        if (app.hasMic) add(if (app.micGranted) "$micLabel ✓" else micLabel)
                        if (app.hasLocation) add(if (app.locationGranted) "$gpsLabel ✓" else gpsLabel)
                        if (app.hasContacts) add(if (app.contactsGranted) "$contactsLabel ✓" else contactsLabel)
                      }.joinToString(" • ")
                      Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    OutlinedButton(
                      onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        context.startActivity(
                          Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", app.packageName, null),
                          )
                        )
                      }
                    ) {
                      Text(text = stringResource(R.string.priv_open_app_info))
                    }
                  }
                  AnimatedVisibility(visible = expanded) {
                    Text(
                      text = BidiUtils.ltrIsolate(app.packageName),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (showGuardConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.guard_confirm_service_title),
      body = stringResource(R.string.guard_confirm_service_body),
      onConfirm = {
        showGuardConfirm = false
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.toggleGuardService(context, pendingGuardTarget)
        onShowSnackbar(context.getString(R.string.snack_guard_updated))
      },
      onDismiss = { showGuardConfirm = false },
    )
  }

  if (showArmConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.siren_confirm_arm_title),
      body = stringResource(R.string.siren_confirm_arm_body),
      confirmLabel = stringResource(R.string.siren_arm_btn),
      onConfirm = {
        showArmConfirm = false
        if (prefs.theftPinHash.isBlank()) {
          showPinSetup = true
        } else {
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          viewModel.setAndArmTheftSiren(context)
          onShowSnackbar(context.getString(R.string.snack_pin_updated))
        }
      },
      onDismiss = { showArmConfirm = false },
    )
  }

  if (showPinSetup) {
    PinInputDialog(
      title = stringResource(R.string.siren_pin_setup_title),
      dismissible = true,
      onSubmitPin = { newPin ->
        showPinSetup = false
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.setAndArmTheftSiren(context, newPin = newPin)
        onShowSnackbar(context.getString(R.string.snack_pin_updated))
      },
      onDismiss = { showPinSetup = false },
    )
  }

  if (showDisarmPinDialog) {
    PinInputDialog(
      title = stringResource(R.string.siren_pin_enter_title),
      errorText = pinError,
      dismissible = sirenStatus != TheftSirenStatus.ALARMING,
      onSubmitPin = { entered ->
        if (viewModel.tryDisarmWithPin(context, entered)) {
          showDisarmPinDialog = false
          pinError = null
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          onShowSnackbar(context.getString(R.string.snack_siren_disarmed))
        } else {
          pinError = context.getString(R.string.siren_pin_wrong)
        }
      },
      onDismiss = { showDisarmPinDialog = false },
    )
  }
}

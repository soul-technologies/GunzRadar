package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.preferences.LocalPreferencesState
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.notifications.ReminderNotificationHelper
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.theme.LocalGunzRadarColors
import com.example.util.BidiUtils
import com.example.util.PermissionHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
  userDisplayName: String,
  isGuest: Boolean,
  preferences: LocalPreferencesState,
  onSelectLanguage: (AppLanguage) -> Unit,
  onSelectTheme: (AppThemeMode) -> Unit,
  onToggleDailyReminder: (Boolean, Int) -> Unit,
  onToggleGuardService: (Boolean) -> Unit,
  onSaveApiKeys: (String, String) -> Unit,
  onSwitchToGoogleSignIn: () -> Unit,
  onSignOut: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val extended = LocalGunzRadarColors.current
  val notifPerms = remember { PermissionHelper.notificationPermissions() }

  var sbKeyInput by remember(preferences.safeBrowsingApiKey) {
    mutableStateOf(preferences.safeBrowsingApiKey)
  }
  var vtKeyInput by remember(preferences.virusTotalApiKey) {
    mutableStateOf(preferences.virusTotalApiKey)
  }
  var showSaveKeysConfirm by remember { mutableStateOf(false) }
  var pendingGuardToggle by remember { mutableStateOf<Boolean?>(null) }

  val notifLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      result ->
      if (result.values.all { it }) {
        onToggleDailyReminder(true, preferences.reminderHour)
      }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text = stringResource(R.string.settings_title),
        style = MaterialTheme.typography.headlineSmall,
      )

      // Account & Offline Sync status
      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text =
              if (isGuest) stringResource(R.string.guest_mode_title)
              else stringResource(R.string.auth_signed_in_as, BidiUtils.ltrIsolate(userDisplayName)),
            style = MaterialTheme.typography.titleMedium,
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              if (isGuest) Icons.Filled.CloudOff else Icons.Filled.CloudDone,
              contentDescription = null,
              tint = if (isGuest) extended.neonPurple else extended.safe,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text =
                if (isGuest) stringResource(R.string.guest_user_label)
                else stringResource(R.string.settings_offline_cache),
              style = MaterialTheme.typography.labelLarge,
              color = if (isGuest) extended.neonPurple else extended.safe,
            )
          }
          Text(
            text =
              if (isGuest) stringResource(R.string.guest_cloud_disabled_note)
              else stringResource(R.string.settings_offline_cache_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (isGuest) {
            Button(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onSwitchToGoogleSignIn()
              },
              modifier = Modifier.fillMaxWidth().testTag("guest_upgrade_google_button"),
            ) {
              Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(text = stringResource(R.string.guest_sign_in_upgrade))
            }
          }
        }
      }

      // Language (LTR / RTL)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.settings_language),
          style = MaterialTheme.typography.titleMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = preferences.language == AppLanguage.SYSTEM,
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectLanguage(AppLanguage.SYSTEM)
            },
            label = { Text(stringResource(R.string.settings_lang_system)) },
          )
          FilterChip(
            selected = preferences.language == AppLanguage.ENGLISH,
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectLanguage(AppLanguage.ENGLISH)
            },
            label = { Text(stringResource(R.string.settings_lang_en)) },
            modifier = Modifier.testTag("settings_lang_en"),
          )
          FilterChip(
            selected = preferences.language == AppLanguage.ARABIC,
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectLanguage(AppLanguage.ARABIC)
            },
            label = { Text(stringResource(R.string.settings_lang_ar)) },
            modifier = Modifier.testTag("settings_lang_ar"),
          )
        }
      }

      // Theme Mode
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.settings_theme),
          style = MaterialTheme.typography.titleMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = preferences.themeMode == AppThemeMode.DARK,
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectTheme(AppThemeMode.DARK)
            },
            label = { Text(stringResource(R.string.settings_theme_dark)) },
          )
          FilterChip(
            selected = preferences.themeMode == AppThemeMode.LIGHT,
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectTheme(AppThemeMode.LIGHT)
            },
            label = { Text(stringResource(R.string.settings_theme_light)) },
          )
          FilterChip(
            selected = preferences.themeMode == AppThemeMode.SYSTEM,
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectTheme(AppThemeMode.SYSTEM)
            },
            label = { Text(stringResource(R.string.settings_theme_system)) },
          )
        }
      }

      HorizontalDivider()

      // Public Wi-Fi Auto-Prompt & USB Guard Service
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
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
        Switch(
          checked = preferences.autoPromptPublicWifi,
          onCheckedChange = { want -> pendingGuardToggle = want },
          modifier = Modifier.testTag("settings_guard_switch"),
        )
      }

      HorizontalDivider()

      // Optional API Keys (Safe Browsing + VirusTotal)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Filled.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text(
            text = stringResource(R.string.settings_api_keys_title),
            style = MaterialTheme.typography.titleMedium,
          )
        }
        OutlinedTextField(
          value = sbKeyInput,
          onValueChange = { sbKeyInput = it },
          label = { Text(stringResource(R.string.settings_safebrowsing_label)) },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = vtKeyInput,
          onValueChange = { vtKeyInput = it },
          label = { Text(stringResource(R.string.settings_virustotal_label)) },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
          onClick = { showSaveKeysConfirm = true },
          modifier = Modifier.fillMaxWidth().testTag("save_api_keys_button"),
        ) {
          Text(text = stringResource(R.string.action_save))
        }
      }

      HorizontalDivider()

      // Daily Reminders
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.settings_reminders_title),
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = stringResource(R.string.settings_reminders_desc),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = preferences.dailyRemindersEnabled,
            onCheckedChange = { wantEnabled ->
              if (wantEnabled &&
                notifPerms.isNotEmpty() &&
                !PermissionHelper.hasAllPermissions(context, notifPerms)
              ) {
                notifLauncher.launch(notifPerms)
              } else {
                onToggleDailyReminder(wantEnabled, preferences.reminderHour)
              }
            },
            modifier = Modifier.testTag("daily_reminder_switch"),
          )
        }

        if (preferences.dailyRemindersEnabled) {
          Text(
            text = stringResource(R.string.settings_reminder_hour, preferences.reminderHour),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          Slider(
            value = preferences.reminderHour.toFloat(),
            onValueChange = { value ->
              onToggleDailyReminder(true, value.toInt().coerceIn(0, 23))
            },
            valueRange = 0f..23f,
            steps = 22,
          )
        }

        OutlinedButton(
          onClick = {
            if (notifPerms.isNotEmpty() &&
              !PermissionHelper.hasAllPermissions(context, notifPerms)
            ) {
              notifLauncher.launch(notifPerms)
            } else {
              ReminderNotificationHelper.showDailyReminder(context)
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("test_notif_button"),
        ) {
          Icon(
            Icons.Filled.NotificationsActive,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(text = stringResource(R.string.settings_test_notification))
        }
      }

      HorizontalDivider()

      Button(
        onClick = {
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          onSignOut()
        },
        modifier = Modifier.fillMaxWidth().testTag("sign_out_button"),
      ) {
        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            if (isGuest) stringResource(R.string.auth_exit_guest)
            else stringResource(R.string.auth_sign_out)
        )
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }

  pendingGuardToggle?.let { want ->
    ConfirmActionDialog(
      title = stringResource(R.string.guard_confirm_service_title),
      body = stringResource(R.string.guard_confirm_service_body),
      onConfirm = {
        pendingGuardToggle = null
        onToggleGuardService(want)
      },
      onDismiss = { pendingGuardToggle = null },
    )
  }

  if (showSaveKeysConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.settings_save_keys_confirm_title),
      body = stringResource(R.string.settings_save_keys_confirm_body),
      onConfirm = {
        showSaveKeysConfirm = false
        onSaveApiKeys(sbKeyInput, vtKeyInput)
      },
      onDismiss = { showSaveKeysConfirm = false },
    )
  }
}

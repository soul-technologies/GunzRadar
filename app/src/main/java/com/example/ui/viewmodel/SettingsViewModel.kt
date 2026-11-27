package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.GunzRadarRepository
import com.example.data.preferences.LocalPreferencesState
import com.example.data.preferences.LocalSettingsRepository
import com.example.data.security.GuardEventsStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.notifications.ReminderNotificationHelper
import com.example.service.NetworkGuardService
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel
@Inject
constructor(
  private val localSettings: LocalSettingsRepository,
  private val repository: GunzRadarRepository,
  private val guardEventsStore: GuardEventsStore,
) : ViewModel() {

  val preferences: StateFlow<LocalPreferencesState> =
    localSettings.preferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = LocalPreferencesState(),
    )

  val guardServiceRunning: StateFlow<Boolean> = guardEventsStore.guardServiceRunning

  fun syncUserOnLogin(userId: String) {
    viewModelScope.launch {
      val current = preferences.value
      repository.ensureUserProfile(
        preferredLanguage = current.language.code,
        dailyRemindersEnabled = current.dailyRemindersEnabled,
        reminderHour = current.reminderHour,
      )
    }
  }

  fun setLanguage(language: AppLanguage, userId: String?) {
    viewModelScope.launch {
      localSettings.setLanguage(language)
      if (!userId.isNullOrBlank()) {
        val current = preferences.value
        repository.updateUserPreferences(
          userId = userId,
          preferredLanguage = language.code,
          dailyRemindersEnabled = current.dailyRemindersEnabled,
          reminderHour = current.reminderHour,
        )
      }
    }
  }

  fun setThemeMode(themeMode: AppThemeMode) {
    viewModelScope.launch {
      localSettings.setThemeMode(themeMode)
    }
  }

  fun setGuestMode(enabled: Boolean) {
    viewModelScope.launch {
      localSettings.setGuestMode(enabled)
    }
  }

  fun setDailyReminder(
    context: Context,
    enabled: Boolean,
    hour: Int,
    userId: String?,
  ) {
    viewModelScope.launch {
      localSettings.setDailyReminder(enabled, hour)
      ReminderNotificationHelper.scheduleDailyReminder(context, enabled, hour)
      if (!userId.isNullOrBlank()) {
        val current = preferences.value
        repository.updateUserPreferences(
          userId = userId,
          preferredLanguage = current.language.code,
          dailyRemindersEnabled = enabled,
          reminderHour = hour,
        )
      }
    }
  }

  fun setAutoPromptPublicWifi(context: Context, enabled: Boolean) {
    viewModelScope.launch {
      localSettings.setAutoPromptPublicWifi(enabled)
      if (enabled) {
        NetworkGuardService.start(context)
      } else {
        NetworkGuardService.stop(context)
      }
    }
  }

  fun saveApiKeys(safeBrowsingKey: String, virusTotalKey: String) {
    viewModelScope.launch {
      localSettings.setApiKeys(safeBrowsingKey, virusTotalKey)
    }
  }

  fun saveTheftPin(pin: String) {
    viewModelScope.launch {
      localSettings.setTheftPin(pin)
    }
  }

  fun setGuestMode(enabled: Boolean) {
    viewModelScope.launch {
      localSettings.setGuestMode(enabled)
    }
  }
}

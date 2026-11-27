package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.GunzRadarRepository
import com.example.data.preferences.LocalPreferencesState
import com.example.data.preferences.LocalSettingsRepository
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.notifications.ReminderNotificationHelper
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
) : ViewModel() {

  val preferences: StateFlow<LocalPreferencesState> =
    localSettings.preferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = LocalPreferencesState(),
    )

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
}

package com.example.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Local settings snapshot stored in Jetpack DataStore for instant cold-start
 * language (LTR/RTL), theme, and daily reminder state.
 */
data class LocalPreferencesState(
  val language: AppLanguage = AppLanguage.SYSTEM,
  val themeMode: AppThemeMode = AppThemeMode.DARK,
  val dailyRemindersEnabled: Boolean = false,
  val reminderHour: Int = 20,
  val guestMode: Boolean = false,
)

@Singleton
class LocalSettingsRepository
@Inject
constructor(
  private val dataStore: DataStore<Preferences>,
) {
  private object Keys {
    val LANGUAGE = stringPreferencesKey("preferred_language")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val DAILY_REMINDERS = booleanPreferencesKey("daily_reminders_enabled")
    val REMINDER_HOUR = intPreferencesKey("reminder_hour")
    val GUEST_MODE = booleanPreferencesKey("guest_mode")
  }

  val preferences: Flow<LocalPreferencesState> =
    dataStore.data.map { prefs ->
      LocalPreferencesState(
        language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
        themeMode = AppThemeMode.fromCode(prefs[Keys.THEME_MODE]),
        dailyRemindersEnabled = prefs[Keys.DAILY_REMINDERS] ?: false,
        reminderHour = (prefs[Keys.REMINDER_HOUR] ?: 20).coerceIn(0, 23),
        guestMode = prefs[Keys.GUEST_MODE] ?: false,
      )
    }

  suspend fun setLanguage(language: AppLanguage) {
    dataStore.edit { it[Keys.LANGUAGE] = language.code }
  }

  suspend fun setThemeMode(themeMode: AppThemeMode) {
    dataStore.edit { it[Keys.THEME_MODE] = themeMode.code }
  }

  suspend fun setDailyReminder(enabled: Boolean, hour: Int) {
    dataStore.edit {
      it[Keys.DAILY_REMINDERS] = enabled
      it[Keys.REMINDER_HOUR] = hour.coerceIn(0, 23)
    }
  }

  suspend fun setGuestMode(enabled: Boolean) {
    dataStore.edit { it[Keys.GUEST_MODE] = enabled }
  }
}

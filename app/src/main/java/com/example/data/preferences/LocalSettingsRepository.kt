package com.example.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.util.PinSecurityHelper
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

const val GUEST_USER_ID = "__guest_local__"

/**
 * Local settings snapshot stored in Jetpack DataStore for instant cold-start
 * language (LTR/RTL), theme, guest mode, daily reminder, optional user API keys,
 * Theft PIN, Public Wi-Fi auto-prompt guard toggle, and training checklist progress.
 */
data class LocalPreferencesState(
  val language: AppLanguage = AppLanguage.SYSTEM,
  val themeMode: AppThemeMode = AppThemeMode.DARK,
  val guestMode: Boolean = false,
  val dailyRemindersEnabled: Boolean = false,
  val reminderHour: Int = 20,
  val autoPromptPublicWifi: Boolean = false,
  val safeBrowsingApiKey: String = "",
  val virusTotalApiKey: String = "",
  val hasTheftPin: Boolean = false,
  val theftPinHash: String = "",
  val theftPinSalt: String = "",
  val completedIotSteps: Set<String> = emptySet(),
  val completedTrainerSteps: Set<String> = emptySet(),
  val labCompletedExercises: Set<String> = emptySet(),
  val labCorrectQuizzes: Set<String> = emptySet(),
  val labXp: Int = 0,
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
    val GUEST_MODE = booleanPreferencesKey("guest_mode_enabled")
    val DAILY_REMINDERS = booleanPreferencesKey("daily_reminders_enabled")
    val REMINDER_HOUR = intPreferencesKey("reminder_hour")
    val AUTO_PROMPT_PUBLIC_WIFI = booleanPreferencesKey("auto_prompt_public_wifi")
    val SAFE_BROWSING_KEY = stringPreferencesKey("safe_browsing_api_key")
    val VIRUSTOTAL_KEY = stringPreferencesKey("virustotal_api_key")
    val THEFT_PIN_HASH = stringPreferencesKey("theft_pin_hash")
    val THEFT_PIN_SALT = stringPreferencesKey("theft_pin_salt")
    val IOT_STEPS = stringSetPreferencesKey("completed_iot_steps")
    val TRAINER_STEPS = stringSetPreferencesKey("completed_trainer_steps")
    val LAB_COMPLETED_EXERCISES = stringSetPreferencesKey("lab_completed_exercises")
    val LAB_CORRECT_QUIZZES = stringSetPreferencesKey("lab_correct_quizzes")
    val LAB_XP = intPreferencesKey("lab_xp_points")
  }

  val preferences: Flow<LocalPreferencesState> =
    dataStore.data.map { prefs ->
      val pinHash = prefs[Keys.THEFT_PIN_HASH].orEmpty()
      val pinSalt = prefs[Keys.THEFT_PIN_SALT].orEmpty()
      LocalPreferencesState(
        language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
        themeMode = AppThemeMode.fromCode(prefs[Keys.THEME_MODE]),
        guestMode = prefs[Keys.GUEST_MODE] ?: false,
        dailyRemindersEnabled = prefs[Keys.DAILY_REMINDERS] ?: false,
        reminderHour = (prefs[Keys.REMINDER_HOUR] ?: 20).coerceIn(0, 23),
        autoPromptPublicWifi = prefs[Keys.AUTO_PROMPT_PUBLIC_WIFI] ?: false,
        safeBrowsingApiKey = prefs[Keys.SAFE_BROWSING_KEY].orEmpty(),
        virusTotalApiKey = prefs[Keys.VIRUSTOTAL_KEY].orEmpty(),
        hasTheftPin = pinHash.isNotEmpty() && pinSalt.isNotEmpty(),
        theftPinHash = pinHash,
        theftPinSalt = pinSalt,
        completedIotSteps = prefs[Keys.IOT_STEPS] ?: emptySet(),
        completedTrainerSteps = prefs[Keys.TRAINER_STEPS] ?: emptySet(),
        labCompletedExercises = prefs[Keys.LAB_COMPLETED_EXERCISES] ?: emptySet(),
        labCorrectQuizzes = prefs[Keys.LAB_CORRECT_QUIZZES] ?: emptySet(),
        labXp = prefs[Keys.LAB_XP] ?: 0,
      )
    }

  suspend fun setLanguage(language: AppLanguage) {
    dataStore.edit { it[Keys.LANGUAGE] = language.code }
  }

  suspend fun setThemeMode(themeMode: AppThemeMode) {
    dataStore.edit { it[Keys.THEME_MODE] = themeMode.code }
  }

  suspend fun setGuestMode(enabled: Boolean) {
    dataStore.edit { it[Keys.GUEST_MODE] = enabled }
  }

  suspend fun setDailyReminder(enabled: Boolean, hour: Int) {
    dataStore.edit {
      it[Keys.DAILY_REMINDERS] = enabled
      it[Keys.REMINDER_HOUR] = hour.coerceIn(0, 23)
    }
  }

  suspend fun setAutoPromptPublicWifi(enabled: Boolean) {
    dataStore.edit { it[Keys.AUTO_PROMPT_PUBLIC_WIFI] = enabled }
  }

  suspend fun setApiKeys(safeBrowsingKey: String, virusTotalKey: String) {
    dataStore.edit {
      it[Keys.SAFE_BROWSING_KEY] = safeBrowsingKey.trim()
      it[Keys.VIRUSTOTAL_KEY] = virusTotalKey.trim()
    }
  }

  suspend fun setTheftPin(pin: String) {
    val salt = PinSecurityHelper.generateSaltHex()
    val hash = PinSecurityHelper.hashPin(pin, salt)
    dataStore.edit {
      it[Keys.THEFT_PIN_SALT] = salt
      it[Keys.THEFT_PIN_HASH] = hash
    }
  }

  suspend fun toggleIotStep(stepId: String) {
    dataStore.edit { prefs ->
      val current = prefs[Keys.IOT_STEPS]?.toMutableSet() ?: mutableSetOf()
      if (!current.add(stepId)) current.remove(stepId)
      prefs[Keys.IOT_STEPS] = current
    }
  }

  suspend fun toggleTrainerStep(stepId: String) {
    dataStore.edit { prefs ->
      val current = prefs[Keys.TRAINER_STEPS]?.toMutableSet() ?: mutableSetOf()
      if (!current.add(stepId)) current.remove(stepId)
      prefs[Keys.TRAINER_STEPS] = current
    }
  }

  suspend fun recordLabExerciseCompletion(
    exerciseId: String,
    xpReward: Int,
    quizPassed: Boolean,
  ) {
    dataStore.edit { prefs ->
      val completed = prefs[Keys.LAB_COMPLETED_EXERCISES]?.toMutableSet() ?: mutableSetOf()
      val quizzes = prefs[Keys.LAB_CORRECT_QUIZZES]?.toMutableSet() ?: mutableSetOf()
      val isNewCompletion = completed.add(exerciseId)
      if (quizPassed) {
        quizzes.add(exerciseId)
      }
      prefs[Keys.LAB_COMPLETED_EXERCISES] = completed
      prefs[Keys.LAB_CORRECT_QUIZZES] = quizzes
      if (isNewCompletion) {
        prefs[Keys.LAB_XP] = (prefs[Keys.LAB_XP] ?: 0) + xpReward
      }
    }
  }

  suspend fun resetLabProgress() {
    dataStore.edit { prefs ->
      prefs[Keys.LAB_COMPLETED_EXERCISES] = emptySet()
      prefs[Keys.LAB_CORRECT_QUIZZES] = emptySet()
      prefs[Keys.LAB_XP] = 0
    }
  }
}

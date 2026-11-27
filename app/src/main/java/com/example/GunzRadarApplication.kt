package com.example

import android.app.Application
import androidx.work.Configuration
import com.example.notifications.ReminderNotificationHelper
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point for GunzRadar.
 *
 * Initializes Hilt dependency injection, WorkManager on-demand configuration,
 * local notification channels, and schedules the daily offline-resilient phishing/malware blocklist sync.
 */
@HiltAndroidApp
class GunzRadarApplication : Application(), Configuration.Provider {
  override val workManagerConfiguration: Configuration
    get() = Configuration.Builder().build()

  override fun onCreate() {
    super.onCreate()
    ReminderNotificationHelper.ensureNotificationChannel(this)
    ReminderNotificationHelper.scheduleDailyBlocklistSync(this)
  }
}

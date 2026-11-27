package com.example

import android.app.Application
import com.example.notifications.ReminderNotificationHelper
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point for GunzRadar.
 *
 * Initializes Hilt dependency injection, creates local notification channels,
 * and schedules the daily offline-resilient phishing/malware blocklist sync.
 */
@HiltAndroidApp
class GunzRadarApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    ReminderNotificationHelper.ensureNotificationChannel(this)
    ReminderNotificationHelper.scheduleDailyBlocklistSync(this)
  }
}

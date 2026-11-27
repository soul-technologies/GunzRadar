package com.example

import android.app.Application
import com.example.notifications.ReminderNotificationHelper
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point for GunzRadar.
 *
 * Initializes Hilt dependency injection and creates the local notification channel
 * used for daily defensive Wi-Fi security reminders.
 */
@HiltAndroidApp
class GunzRadarApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    ReminderNotificationHelper.ensureNotificationChannel(this)
  }
}

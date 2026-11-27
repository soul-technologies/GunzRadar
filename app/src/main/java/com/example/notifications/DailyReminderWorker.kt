package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.security.BlocklistRepository
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker that posts a daily local reminder encouraging the user
 * to audit their active Wi-Fi connection using Public Wi-Fi Shield.
 */
class DailyReminderWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    ReminderNotificationHelper.showDailyReminder(applicationContext)
    return Result.success()
  }
}

/**
 * Daily background WorkManager task to refresh the public OpenPhish-style phishing/malware
 * domain feed and fall back gracefully when offline.
 */
class BlocklistUpdateWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val repo = BlocklistRepository(applicationContext)
    repo.refreshFeedFromNetwork()
    return Result.success()
  }
}

/**
 * Notification channels, daily WorkManager schedulers, and defensive alerts
 * (Public Wi-Fi approval prompt, USB attachment warning, Cell tower anomaly, Theft Siren).
 */
object ReminderNotificationHelper {
  const val CHANNEL_ID = "gunzradar_daily_shield"
  const val CHANNEL_GUARD_ALERTS = "gunzradar_guard_alerts"
  const val CHANNEL_FOREGROUND_SERVICE = "gunzradar_foreground_guard"
  const val CHANNEL_ALARM = "gunzradar_theft_alarm"

  const val EXTRA_NAV_TARGET = "gunzradar_nav_target"
  const val EXTRA_AUTO_PROMPT_LOCKDOWN = "gunzradar_auto_prompt_lockdown"
  const val NAV_PUBLIC_WIFI_PROMPT = "wifi_shield_prompt"
  const val NAV_DEVICE_GUARD = "device_guard"
  const val NAV_SIREN_DISARM = "siren_disarm"

  private const val NOTIFICATION_ID_DAILY = 7001
  private const val NOTIFICATION_ID_PUBLIC_WIFI = 7002
  private const val NOTIFICATION_ID_USB = 7003
  private const val NOTIFICATION_ID_CELL = 7004
  private const val WORK_NAME_DAILY = "gunzradar_daily_reminder_work"
  private const val WORK_NAME_BLOCKLIST = "gunzradar_daily_blocklist_sync"

  fun ensureNotificationChannel(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    if (manager.getNotificationChannel(CHANNEL_ID) == null) {
      manager.createNotificationChannel(
        NotificationChannel(
          CHANNEL_ID,
          context.getString(R.string.notif_channel_name),
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.notif_channel_desc) }
      )
    }

    if (manager.getNotificationChannel(CHANNEL_GUARD_ALERTS) == null) {
      manager.createNotificationChannel(
        NotificationChannel(
          CHANNEL_GUARD_ALERTS,
          context.getString(R.string.notif_guard_channel_name),
          NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = context.getString(R.string.notif_guard_channel_desc) }
      )
    }

    if (manager.getNotificationChannel(CHANNEL_FOREGROUND_SERVICE) == null) {
      manager.createNotificationChannel(
        NotificationChannel(
          CHANNEL_FOREGROUND_SERVICE,
          context.getString(R.string.notif_fgs_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply { description = context.getString(R.string.notif_fgs_channel_desc) }
      )
    }

    if (manager.getNotificationChannel(CHANNEL_ALARM) == null) {
      manager.createNotificationChannel(
        NotificationChannel(
          CHANNEL_ALARM,
          context.getString(R.string.notif_alarm_channel_name),
          NotificationManager.IMPORTANCE_HIGH,
        ).apply {
          description = context.getString(R.string.notif_alarm_channel_desc)
          enableVibration(true)
        }
      )
    }
  }

  fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  fun buildForegroundNotification(
    context: Context,
    title: String,
    text: String,
    navTarget: String? = null,
    isAlarm: Boolean = false,
  ): Notification {
    ensureNotificationChannel(context)
    val channel = if (isAlarm) CHANNEL_ALARM else CHANNEL_FOREGROUND_SERVICE
    val pendingIntent = createMainActivityIntent(context, requestCode = 900 + (navTarget?.hashCode() ?: 0), navTarget = navTarget)
    return NotificationCompat.Builder(context, channel)
      .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
      .setContentTitle(title)
      .setContentText(text)
      .setStyle(NotificationCompat.BigTextStyle().bigText(text))
      .setOngoing(true)
      .setContentIntent(pendingIntent)
      .setPriority(if (isAlarm) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW)
      .build()
  }

  fun showDailyReminder(context: Context): Boolean {
    ensureNotificationChannel(context)
    if (!hasNotificationPermission(context)) return false
    val pendingIntent = createMainActivityIntent(context, requestCode = 7001, navTarget = NAV_PUBLIC_WIFI_PROMPT)
    val notification =
      NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
        .setContentTitle(context.getString(R.string.notif_daily_title))
        .setContentText(context.getString(R.string.notif_daily_body))
        .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notif_daily_body)))
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
        .build()
    NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_DAILY, notification)
    return true
  }

  /**
   * Posts an interactive notification asking whether to start Public Wi-Fi Shield
   * when joining an open or unknown network. Never activates VPN silently.
   */
  fun showPublicWifiPrompt(context: Context, ssid: String, reason: String): Boolean {
    ensureNotificationChannel(context)
    if (!hasNotificationPermission(context)) return false
    val openIntent =
      createMainActivityIntent(
        context = context,
        requestCode = 7002,
        navTarget = NAV_PUBLIC_WIFI_PROMPT,
        autoPromptLockdown = false,
      )
    val approveIntent =
      createMainActivityIntent(
        context = context,
        requestCode = 7012,
        navTarget = NAV_PUBLIC_WIFI_PROMPT,
        autoPromptLockdown = true,
      )
    val title = context.getString(R.string.notif_public_wifi_title, ssid)
    val body = context.getString(R.string.notif_public_wifi_body, reason)
    val notification =
      NotificationCompat.Builder(context, CHANNEL_GUARD_ALERTS)
        .setSmallIcon(android.R.drawable.ic_dialog_alert)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setContentIntent(openIntent)
        .addAction(
          android.R.drawable.ic_lock_lock,
          context.getString(R.string.notif_public_wifi_approve),
          approveIntent,
        )
        .setAutoCancel(true)
        .build()
    NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_PUBLIC_WIFI, notification)
    return true
  }

  fun showUsbWarning(context: Context, detail: String): Boolean {
    ensureNotificationChannel(context)
    if (!hasNotificationPermission(context)) return false
    val pendingIntent = createMainActivityIntent(context, requestCode = 7003, navTarget = NAV_DEVICE_GUARD)
    val notification =
      NotificationCompat.Builder(context, CHANNEL_GUARD_ALERTS)
        .setSmallIcon(android.R.drawable.ic_dialog_alert)
        .setContentTitle(context.getString(R.string.notif_usb_title))
        .setContentText(detail)
        .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
        .build()
    NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_USB, notification)
    return true
  }

  fun showCellAnomalyWarning(context: Context, detail: String): Boolean {
    ensureNotificationChannel(context)
    if (!hasNotificationPermission(context)) return false
    val pendingIntent = createMainActivityIntent(context, requestCode = 7004, navTarget = NAV_DEVICE_GUARD)
    val notification =
      NotificationCompat.Builder(context, CHANNEL_GUARD_ALERTS)
        .setSmallIcon(android.R.drawable.ic_dialog_alert)
        .setContentTitle(context.getString(R.string.notif_cell_title))
        .setContentText(detail)
        .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
        .build()
    NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_CELL, notification)
    return true
  }

  fun scheduleDailyReminder(context: Context, enabled: Boolean, hourOfDay: Int) {
    val workManager = WorkManager.getInstance(context.applicationContext)
    if (!enabled) {
      workManager.cancelUniqueWork(WORK_NAME_DAILY)
      return
    }
    val initialDelayMinutes = computeInitialDelayMinutes(hourOfDay)
    val request =
      PeriodicWorkRequestBuilder<DailyReminderWorker>(24, TimeUnit.HOURS)
        .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
        .build()
    workManager.enqueueUniquePeriodicWork(
      WORK_NAME_DAILY,
      ExistingPeriodicWorkPolicy.UPDATE,
      request,
    )
  }

  fun scheduleDailyBlocklistSync(context: Context) {
    val constraints =
      Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
    val request =
      PeriodicWorkRequestBuilder<BlocklistUpdateWorker>(24, TimeUnit.HOURS)
        .setConstraints(constraints)
        .build()
    WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
      WORK_NAME_BLOCKLIST,
      ExistingPeriodicWorkPolicy.KEEP,
      request,
    )
  }

  private fun createMainActivityIntent(
    context: Context,
    requestCode: Int,
    navTarget: String?,
    autoPromptLockdown: Boolean = false,
  ): PendingIntent {
    val launchIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        if (navTarget != null) putExtra(EXTRA_NAV_TARGET, navTarget)
        if (autoPromptLockdown) putExtra(EXTRA_AUTO_PROMPT_LOCKDOWN, true)
      }
    return PendingIntent.getActivity(
      context,
      requestCode,
      launchIntent,
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
  }

  internal fun computeInitialDelayMinutes(
    targetHour: Int,
    nowCalendar: Calendar = Calendar.getInstance(),
  ): Long {
    val safeHour = targetHour.coerceIn(0, 23)
    val target =
      (nowCalendar.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, safeHour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= nowCalendar.timeInMillis) {
          add(Calendar.DAY_OF_YEAR, 1)
        }
      }
    val diffMs = (target.timeInMillis - nowCalendar.timeInMillis).coerceAtLeast(60_000L)
    return TimeUnit.MILLISECONDS.toMinutes(diffMs)
  }
}

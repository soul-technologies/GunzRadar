package com.example.notifications

import android.Manifest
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
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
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
 * Notification channel creation, immediate test notification trigger,
 * and WorkManager daily reminder scheduler.
 */
object ReminderNotificationHelper {
  const val CHANNEL_ID = "gunzradar_daily_shield"
  private const val NOTIFICATION_ID = 7001
  private const val WORK_NAME = "gunzradar_daily_reminder_work"

  fun ensureNotificationChannel(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val existing = manager.getNotificationChannel(CHANNEL_ID)
    if (existing == null) {
      val channel =
        NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
          )
          .apply { description = context.getString(R.string.notif_channel_desc) }
      manager.createNotificationChannel(channel)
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

  fun showDailyReminder(context: Context): Boolean {
    ensureNotificationChannel(context)
    if (!hasNotificationPermission(context)) return false

    val launchIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val pendingIntent =
      PendingIntent.getActivity(
        context,
        0,
        launchIntent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val notification =
      NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
        .setContentTitle(context.getString(R.string.notif_daily_title))
        .setContentText(context.getString(R.string.notif_daily_body))
        .setStyle(
          NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notif_daily_body))
        )
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
        .build()

    NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    return true
  }

  fun scheduleDailyReminder(context: Context, enabled: Boolean, hourOfDay: Int) {
    val workManager = WorkManager.getInstance(context.applicationContext)
    if (!enabled) {
      workManager.cancelUniqueWork(WORK_NAME)
      return
    }

    val initialDelayMinutes = computeInitialDelayMinutes(hourOfDay)
    val request =
      PeriodicWorkRequestBuilder<DailyReminderWorker>(24, TimeUnit.HOURS)
        .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
        .build()

    workManager.enqueueUniquePeriodicWork(
      WORK_NAME,
      ExistingPeriodicWorkPolicy.UPDATE,
      request,
    )
  }

  internal fun computeInitialDelayMinutes(targetHour: Int, nowCalendar: Calendar = Calendar.getInstance()): Long {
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

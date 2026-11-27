package com.example.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.security.GuardEventsStore
import com.example.domain.model.TheftSirenStatus
import com.example.notifications.ReminderNotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground anti-theft alarm service (`specialUse`).
 *
 * When armed after user confirmation, waits a 3-second settle grace period, then
 * monitors accelerometer movement and charger unplug events. Triggering plays a
 * loud `USAGE_ALARM` dual-tone siren until disarmed via the user's PIN.
 */
@AndroidEntryPoint
class TheftSirenService : Service(), SensorEventListener {

  @Inject lateinit var guardEventsStore: GuardEventsStore

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var sensorManager: SensorManager? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var graceJob: Job? = null
  private var sirenJob: Job? = null
  private var baselineMag: Float? = null
  private var armed = false
  private var wasCharging = false

  private val powerReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_POWER_DISCONNECTED && armed && wasCharging) {
          triggerAlarm(getString(R.string.siren_reason_unplugged))
        }
      }
    }

  override fun onCreate() {
    super.onCreate()
    sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
    wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GunzRadar::TheftSirenLock")
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_DISARM -> {
        disarmAndStop()
        return START_NOT_STICKY
      }
      ACTION_ARM -> {
        armGuard()
      }
    }
    return START_STICKY
  }

  private fun armGuard() {
    if (guardEventsStore.sirenStatus.value == TheftSirenStatus.ALARMING) return

    val notif =
      ReminderNotificationHelper.buildForegroundNotification(
        context = this,
        title = getString(R.string.siren_notif_armed_title),
        text = getString(R.string.siren_notif_armed_body),
        navTarget = ReminderNotificationHelper.NAV_SIREN_DISARM,
      )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    } else {
      startForeground(NOTIF_ID, notif)
    }

    runCatching { wakeLock?.acquire(60 * 60 * 1000L) }
    wasCharging = isDeviceCharging()

    ContextCompat.registerReceiver(
      this,
      powerReceiver,
      IntentFilter(Intent.ACTION_POWER_DISCONNECTED),
      ContextCompat.RECEIVER_NOT_EXPORTED,
    )

    armed = false
    baselineMag = null
    guardEventsStore.setSirenState(TheftSirenStatus.ARMING_GRACE)

    val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    if (accel != null) {
      sensorManager?.registerListener(this, accel, SensorManager.SENSOR_DELAY_NORMAL)
    }

    graceJob?.cancel()
    graceJob =
      scope.launch {
        delay(3000L)
        armed = true
        if (guardEventsStore.sirenStatus.value == TheftSirenStatus.ARMING_GRACE) {
          guardEventsStore.setSirenState(TheftSirenStatus.ARMED)
        }
      }
  }

  override fun onSensorChanged(event: SensorEvent) {
    if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
    val x = event.values[0]
    val y = event.values[1]
    val z = event.values[2]
    val mag = sqrt(x * x + y * y + z * z)
    val base = baselineMag
    if (base == null) {
      baselineMag = mag
      return
    }
    if (!armed) {
      baselineMag = (base * 0.7f) + (mag * 0.3f)
      return
    }
    val delta = abs(mag - base)
    if (delta > 3.6f) {
      triggerAlarm(getString(R.string.siren_reason_moved))
    }
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

  private fun triggerAlarm(reason: String) {
    if (guardEventsStore.sirenStatus.value == TheftSirenStatus.ALARMING) return
    guardEventsStore.setSirenState(TheftSirenStatus.ALARMING, reason)

    val alarmNotif =
      ReminderNotificationHelper.buildForegroundNotification(
        context = this,
        title = getString(R.string.siren_notif_alarm_title),
        text = reason,
        navTarget = ReminderNotificationHelper.NAV_SIREN_DISARM,
        isAlarm = true,
      )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(NOTIF_ID, alarmNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    } else {
      startForeground(NOTIF_ID, alarmNotif)
    }

    startSirenAudioAndVibration()
  }

  private fun startSirenAudioAndVibration() {
    sirenJob?.cancel()
    sirenJob =
      scope.launch {
        val sampleRate = 22050
        val bufferSamples = sampleRate / 2
        val minBuf =
          AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
          )
        val track =
          AudioTrack.Builder()
            .setAudioAttributes(
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            )
            .setAudioFormat(
              AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, bufferSamples * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        val pcm = ShortArray(bufferSamples)
        var toggle = false
        try {
          track.play()
          while (isActive && guardEventsStore.sirenStatus.value == TheftSirenStatus.ALARMING) {
            val freq = if (toggle) 1680.0 else 1120.0
            toggle = !toggle
            for (i in pcm.indices) {
              val angle = 2.0 * Math.PI * i * freq / sampleRate
              pcm[i] = (sin(angle) * 28000.0).toInt().toShort()
            }
            track.write(pcm, 0, pcm.size)
            runCatching {
              vibrator?.vibrate(
                VibrationEffect.createOneShot(350L, VibrationEffect.DEFAULT_AMPLITUDE)
              )
            }
          }
        } finally {
          runCatching { track.stop() }
          runCatching { track.release() }
        }
      }
  }

  private fun isDeviceCharging(): Boolean {
    val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    return status == BatteryManager.BATTERY_STATUS_CHARGING ||
      status == BatteryManager.BATTERY_STATUS_FULL
  }

  private fun disarmAndStop() {
    armed = false
    graceJob?.cancel()
    sirenJob?.cancel()
    guardEventsStore.setSirenState(TheftSirenStatus.DISARMED, "")
    runCatching { sensorManager?.unregisterListener(this) }
    runCatching { unregisterReceiver(powerReceiver) }
    runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    armed = false
    graceJob?.cancel()
    sirenJob?.cancel()
    guardEventsStore.setSirenState(TheftSirenStatus.DISARMED, "")
    runCatching { sensorManager?.unregisterListener(this) }
    runCatching { unregisterReceiver(powerReceiver) }
    runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    scope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    private const val NOTIF_ID = 8103
    const val ACTION_ARM = "com.example.service.SIREN_ARM"
    const val ACTION_DISARM = "com.example.service.SIREN_DISARM"

    fun arm(context: Context) {
      val intent = Intent(context, TheftSirenService::class.java).setAction(ACTION_ARM)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun disarm(context: Context) {
      val intent = Intent(context, TheftSirenService::class.java).setAction(ACTION_DISARM)
      context.startService(intent)
    }
  }
}

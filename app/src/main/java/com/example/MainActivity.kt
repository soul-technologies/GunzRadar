package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.notifications.ReminderNotificationHelper
import com.example.ui.navigation.GunzRadarRoot
import dagger.hilt.android.AndroidEntryPoint

/**
 * Main launcher activity for GunzRadar.
 *
 * Annotated with [AndroidEntryPoint] for Hilt injection, edge-to-edge rendering,
 * adaptive WindowSizeClass calculation, and notification deep-link forwarding.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

  private var pendingNavTarget by mutableStateOf<String?>(null)
  private var pendingAutoLockdownPrompt by mutableStateOf(false)

  @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    pendingNavTarget = intent?.getStringExtra(ReminderNotificationHelper.EXTRA_NAV_TARGET)
    pendingAutoLockdownPrompt =
      intent?.getBooleanExtra(ReminderNotificationHelper.EXTRA_AUTO_PROMPT_LOCKDOWN, false) == true
    enableEdgeToEdge()
    setContent {
      val windowSizeClass = calculateWindowSizeClass(this)
      GunzRadarRoot(
        widthSizeClass = windowSizeClass.widthSizeClass,
        pendingNavTarget = pendingNavTarget,
        onConsumedNavTarget = { pendingNavTarget = null },
        pendingAutoLockdownPrompt = pendingAutoLockdownPrompt,
        onConsumedAutoLockdownPrompt = { pendingAutoLockdownPrompt = false },
      )
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    val target = intent.getStringExtra(ReminderNotificationHelper.EXTRA_NAV_TARGET)
    if (!target.isNullOrBlank()) {
      pendingNavTarget = target
    }
    if (intent.getBooleanExtra(ReminderNotificationHelper.EXTRA_AUTO_PROMPT_LOCKDOWN, false)) {
      pendingAutoLockdownPrompt = true
    }
  }
}

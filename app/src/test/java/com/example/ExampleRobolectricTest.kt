package com.example

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.domain.model.AppLanguage
import com.example.notifications.ReminderNotificationHelper
import com.example.util.LocaleHelper
import com.example.util.PermissionHelper
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app_name string matches GunzRadar`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("GunzRadar", appName)
  }

  @Test
  fun `arabic locale resolves RTL layout direction and translated resources`() {
    val base = ApplicationProvider.getApplicationContext<Context>()
    val arContext = LocaleHelper.localizedContext(base, AppLanguage.ARABIC)
    val layoutDir = LocaleHelper.layoutDirectionFor(base, AppLanguage.ARABIC)
    assertEquals(androidx.compose.ui.unit.LayoutDirection.Rtl, layoutDir)
    assertEquals("رادار الواي فاي", arContext.getString(R.string.nav_wifi_radar))

    val enConfig = Configuration(base.resources.configuration).apply { setLocale(Locale.ENGLISH) }
    val enContext = base.createConfigurationContext(enConfig)
    assertEquals("Wi-Fi Radar", enContext.getString(R.string.nav_wifi_radar))
  }

  @Test
  fun `permission helper adapts across Android 10 and Android 13`() {
    val wifiPerms = PermissionHelper.wifiPermissions()
    assertTrue(wifiPerms.contains(android.Manifest.permission.ACCESS_FINE_LOCATION))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      assertTrue(wifiPerms.contains(android.Manifest.permission.NEARBY_WIFI_DEVICES))
    }

    val blePerms = PermissionHelper.blePermissions()
    assertFalse(blePerms.isEmpty())
  }

  @Test
  fun `notification channel initializes cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    ReminderNotificationHelper.ensureNotificationChannel(context)
    val manager =
      context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val channel = manager.getNotificationChannel(ReminderNotificationHelper.CHANNEL_ID)
    assertEquals(ReminderNotificationHelper.CHANNEL_ID, channel?.id)
  }
}

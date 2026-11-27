package com.example.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import com.example.domain.model.AppLanguage
import java.util.Locale

/**
 * Runtime permission helpers tailored for Android 10 (API 29, Redmi Note 7)
 * through Android 16 (API 36), plus LTR/RTL localization helpers.
 */
object PermissionHelper {

  fun wifiPermissions(): Array<String> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.NEARBY_WIFI_DEVICES,
      )
    } else {
      arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
  }

  fun blePermissions(): Array<String> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
      )
    } else {
      arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
  }

  fun notificationPermissions(): Array<String> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      arrayOf(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      emptyArray()
    }
  }

  fun hasAllPermissions(context: Context, permissions: Array<String>): Boolean {
    return permissions.all { perm ->
      ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }
  }

  fun openAppSettings(context: Context) {
    val intent =
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
      }
    context.startActivity(intent)
  }
}

/**
 * Provides localized [Context] and [LayoutDirection] for English (LTR) and Arabic (RTL)
 * on API 29+ without requiring activity recreation.
 */
object LocaleHelper {

  fun localizedContext(baseContext: Context, language: AppLanguage): Context {
    if (language == AppLanguage.SYSTEM) return baseContext
    val locale = Locale.forLanguageTag(language.code)
    val config = Configuration(baseContext.resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return baseContext.createConfigurationContext(config)
  }

  fun layoutDirectionFor(context: Context, language: AppLanguage): LayoutDirection {
    val locale =
      when (language) {
        AppLanguage.ENGLISH -> Locale.ENGLISH
        AppLanguage.ARABIC -> Locale.forLanguageTag("ar")
        AppLanguage.SYSTEM -> context.resources.configuration.locales[0] ?: Locale.getDefault()
      }
    return if (locale.language.equals("ar", ignoreCase = true)) {
      LayoutDirection.Rtl
    } else {
      LayoutDirection.Ltr
    }
  }
}

package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.domain.model.AppThemeMode

@Immutable
data class GunzRadarExtendedColors(
  val safe: Color,
  val caution: Color,
  val risk: Color,
  val neonCyan: Color,
  val neonPurple: Color,
)

val LocalGunzRadarColors =
  staticCompositionLocalOf {
    GunzRadarExtendedColors(
      safe = StatusSafeDark,
      caution = StatusWarnDark,
      risk = StatusRiskDark,
      neonCyan = NeonCyan,
      neonPurple = ElectricPurple,
    )
  }

private val GunzDarkColorScheme =
  darkColorScheme(
    primary = NeonCyan,
    onPrimary = CyberBg,
    primaryContainer = Color(0xFF0A3346),
    onPrimaryContainer = NeonCyan,
    secondary = ElectricPurple,
    onSecondary = Color.White,
    secondaryContainer = ElectricPurpleDeep,
    onSecondaryContainer = Color(0xFFE9D5FF),
    tertiary = RadarTeal,
    onTertiary = CyberBg,
    background = CyberBg,
    onBackground = TextPrimaryDark,
    surface = CyberSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = CyberSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    outline = CyberOutline,
    error = StatusRiskDark,
    onError = Color.White,
  )

private val GunzLightColorScheme =
  lightColorScheme(
    primary = CyanLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFFAFE),
    onPrimaryContainer = Color(0xFF083344),
    secondary = PurpleLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF3B0764),
    tertiary = Color(0xFF0D9488),
    onTertiary = Color.White,
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightOutline,
    error = StatusRiskLight,
    onError = Color.White,
  )

private val GunzShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
  )

@Composable
fun GunzRadarTheme(
  themeMode: AppThemeMode = AppThemeMode.DARK,
  content: @Composable () -> Unit,
) {
  val useDark =
    when (themeMode) {
      AppThemeMode.DARK -> true
      AppThemeMode.LIGHT -> false
      AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

  val colorScheme = if (useDark) GunzDarkColorScheme else GunzLightColorScheme
  val extended =
    if (useDark) {
      GunzRadarExtendedColors(
        safe = StatusSafeDark,
        caution = StatusWarnDark,
        risk = StatusRiskDark,
        neonCyan = NeonCyan,
        neonPurple = ElectricPurple,
      )
    } else {
      GunzRadarExtendedColors(
        safe = StatusSafeLight,
        caution = StatusWarnLight,
        risk = StatusRiskLight,
        neonCyan = CyanLightPrimary,
        neonPurple = PurpleLightSecondary,
      )
    }

  CompositionLocalProvider(LocalGunzRadarColors provides extended) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = GunzRadarTypography,
      shapes = GunzShapes,
      content = content,
    )
  }
}

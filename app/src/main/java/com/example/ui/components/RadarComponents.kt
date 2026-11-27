package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.RiskLevel
import com.example.domain.model.SignalTier
import com.example.ui.theme.LocalGunzRadarColors
import com.example.util.BidiUtils
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated concentric radar sweep graphic drawn via Compose Canvas.
 */
@Composable
fun RadarSweepVisual(
  modifier: Modifier = Modifier,
  active: Boolean = true,
) {
  val extended = LocalGunzRadarColors.current
  val primary = MaterialTheme.colorScheme.primary
  val secondary = extended.neonPurple

  val transition = rememberInfiniteTransition(label = "radar_sweep")
  val angle by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 3200, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "sweep_angle",
    )
  val pulseFraction by
    transition.animateFloat(
      initialValue = 0.2f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1900, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "pulse_ring",
    )

  Canvas(modifier = modifier) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val maxR = size.minDimension / 2f * 0.92f

    if (active) {
      drawCircle(
        color = primary.copy(alpha = (1f - pulseFraction) * 0.45f),
        radius = maxR * (0.2f + 0.8f * pulseFraction),
        center = Offset(cx, cy),
        style = Stroke(width = 2.dp.toPx()),
      )
    }

    listOf(1f, 0.72f, 0.45f).forEachIndexed { idx, factor ->
      drawCircle(
        color = (if (idx % 2 == 0) primary else secondary).copy(alpha = 0.35f),
        radius = maxR * factor,
        center = Offset(cx, cy),
        style = Stroke(width = 2.dp.toPx()),
      )
    }

    drawLine(
      color = primary.copy(alpha = 0.22f),
      start = Offset(cx - maxR, cy),
      end = Offset(cx + maxR, cy),
      strokeWidth = 1.dp.toPx(),
    )
    drawLine(
      color = primary.copy(alpha = 0.22f),
      start = Offset(cx, cy - maxR),
      end = Offset(cx, cy + maxR),
      strokeWidth = 1.dp.toPx(),
    )

    if (active) {
      drawArc(
        brush =
          Brush.sweepGradient(
            0f to Color.Transparent,
            0.78f to Color.Transparent,
            1f to primary.copy(alpha = 0.48f),
            center = Offset(cx, cy),
          ),
        startAngle = angle - 80f,
        sweepAngle = 80f,
        useCenter = true,
        topLeft = Offset(cx - maxR, cy - maxR),
        size = Size(maxR * 2, maxR * 2),
      )

      val rad = Math.toRadians(angle.toDouble())
      val tipX = cx + (maxR * cos(rad)).toFloat()
      val tipY = cy + (maxR * sin(rad)).toFloat()
      drawLine(
        color = primary,
        start = Offset(cx, cy),
        end = Offset(tipX, tipY),
        strokeWidth = 2.5.dp.toPx(),
        cap = StrokeCap.Round,
      )
    }

    drawCircle(
      color = secondary,
      radius = 5.dp.toPx(),
      center = Offset(cx, cy),
    )
  }
}

/**
 * Live signal strength meter rendering animated stepped bars + smooth fill bar
 * with explicit LTR numeric dBm display so Arabic RTL never reverses "-62 dBm".
 */
@Composable
fun LiveSignalMeter(
  signalPercent: Int,
  signalDbm: Int,
  signalTier: SignalTier,
  modifier: Modifier = Modifier,
) {
  val extended = LocalGunzRadarColors.current
  val barColor =
    when (signalTier) {
      SignalTier.EXCELLENT -> extended.safe
      SignalTier.GOOD -> MaterialTheme.colorScheme.primary
      SignalTier.FAIR -> extended.caution
      SignalTier.WEAK -> extended.risk
    }
  val animatedFraction by
    animateFloatAsState(
      targetValue = (signalPercent / 100f).coerceIn(0.05f, 1f),
      animationSpec = spring(),
      label = "signal_bar",
    )

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        val activeBars =
          when {
            signalPercent >= 75 -> 4
            signalPercent >= 50 -> 3
            signalPercent >= 25 -> 2
            else -> 1
          }
        for (i in 1..4) {
          Box(
            modifier =
              Modifier.width(5.dp)
                .height((6 + i * 4).dp)
                .clip(RoundedCornerShape(2.dp))
                .background(
                  if (i <= activeBars) barColor
                  else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                )
          )
        }
      }
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
          text = BidiUtils.formatDbm(signalDbm),
          style = MaterialTheme.typography.labelMedium,
          color = barColor,
        )
      }
    }

    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(6.dp)
          .clip(RoundedCornerShape(3.dp))
          .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
      Box(
        modifier =
          Modifier.fillMaxWidth(animatedFraction)
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(
              Brush.horizontalGradient(listOf(barColor.copy(alpha = 0.7f), barColor))
            )
      )
    }
  }
}

/**
 * Circular 0-100 Safety Score gauge for Public Wi-Fi Shield.
 * Enforces explicit LTR layout direction on the numeric score ratio ("88 / 100")
 * so numbers and slash never reverse inside Arabic RTL layouts.
 */
@Composable
fun SafetyScoreGauge(
  score: Int,
  verdict: String,
  modifier: Modifier = Modifier,
) {
  val extended = LocalGunzRadarColors.current
  val scoreColor =
    when {
      score >= 80 -> extended.safe
      score >= 50 -> extended.caution
      else -> extended.risk
    }
  val animatedSweep by
    animateFloatAsState(
      targetValue = (score.coerceIn(0, 100) / 100f) * 260f,
      animationSpec = tween(durationMillis = 700),
      label = "shield_gauge",
    )
  val animatedScore by
    animateIntAsState(
      targetValue = score.coerceIn(0, 100),
      animationSpec = tween(durationMillis = 700),
      label = "shield_score_counter",
    )

  Box(modifier = modifier.size(188.dp), contentAlignment = Alignment.Center) {
    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
      val strokeWidth = 14.dp.toPx()
      drawArc(
        color = trackColor,
        startAngle = 140f,
        sweepAngle = 260f,
        useCenter = false,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
      )
      drawArc(
        brush =
          Brush.sweepGradient(
            listOf(extended.neonPurple, scoreColor, scoreColor)
          ),
        startAngle = 140f,
        sweepAngle = animatedSweep,
        useCenter = false,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
      )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
          text = animatedScore.toString(),
          style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
          color = scoreColor,
        )
        Text(
          text = BidiUtils.formatScoreRatio(animatedScore, 100),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = verdict,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

/**
 * Pre-permission rationale card explaining WHY GunzRadar requests Location, Cell, or Nearby Devices
 * before triggering the Android system permission prompt.
 */
@Composable
fun PermissionRationaleCard(
  title: String,
  rationale: String,
  permanentlyDenied: Boolean,
  onRequestPermission: () -> Unit,
  onOpenSettings: () -> Unit,
  testTagPrefix: String,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
    shape = MaterialTheme.shapes.large,
    modifier = Modifier.fillMaxWidth().testTag("${testTagPrefix}_rationale_card"),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.PrivacyTip,
          contentDescription = title,
          tint = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Text(
        text = rationale,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (permanentlyDenied) {
        Text(
          text = stringResource(R.string.perm_denied_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
          onClick = onRequestPermission,
          modifier = Modifier.weight(1f).testTag("${testTagPrefix}_grant_button"),
        ) {
          Text(text = stringResource(R.string.action_grant_permission))
        }
        if (permanentlyDenied) {
          OutlinedButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag("${testTagPrefix}_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Settings,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(R.string.action_open_settings))
          }
        }
      }
    }
  }
}

/**
 * Compact defensive scope notice shown consistently so users understand
 * GunzRadar is strictly for their own device and home network.
 */
@Composable
fun DefensiveScopeBanner(modifier: Modifier = Modifier) {
  Surface(
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.Lock,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = stringResource(R.string.defensive_scope_banner),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

/**
 * Honest limitation banner explaining Android 10+ non-root platform constraints transparently.
 */
@Composable
fun HonestLimitationBanner(
  text: String,
  modifier: Modifier = Modifier,
) {
  val extended = LocalGunzRadarColors.current
  Surface(
    color = extended.caution.copy(alpha = 0.12f),
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, extended.caution.copy(alpha = 0.45f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.Info,
        contentDescription = null,
        tint = extended.caution,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

/**
 * Color-coded risk level badge chip.
 */
@Composable
fun RiskBadgeChip(riskLevel: RiskLevel) {
  val extended = LocalGunzRadarColors.current
  val color =
    when (riskLevel) {
      RiskLevel.HIGH -> extended.risk
      RiskLevel.MEDIUM -> extended.caution
      RiskLevel.LOW -> extended.safe
    }
  val label =
    when (riskLevel) {
      RiskLevel.HIGH -> stringResource(R.string.risk_high)
      RiskLevel.MEDIUM -> stringResource(R.string.risk_medium)
      RiskLevel.LOW -> stringResource(R.string.risk_low)
    }
  Surface(
    color = color.copy(alpha = 0.14f),
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = color,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
    )
  }
}

/**
 * Reusable confirmation dialog required before EVERY state-changing defensive action.
 */
@Composable
fun ConfirmActionDialog(
  title: String,
  body: String,
  confirmLabel: String = stringResource(R.string.action_confirm),
  destructive: Boolean = false,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Filled.Warning,
        contentDescription = null,
        tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
      )
    },
    title = { Text(text = title) },
    text = { Text(text = body, style = MaterialTheme.typography.bodyMedium) },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors =
          if (destructive) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
          else ButtonDefaults.buttonColors(),
        modifier = Modifier.testTag("confirm_dialog_ok"),
      ) {
        Text(text = confirmLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(text = stringResource(R.string.action_cancel))
      }
    },
  )
}

/**
 * PIN entry dialog for setting up or verifying the Anti-Theft Siren disarm PIN.
 */
@Composable
fun PinInputDialog(
  title: String,
  errorText: String? = null,
  dismissible: Boolean = true,
  onSubmitPin: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var pin by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = { if (dismissible) onDismiss() },
    title = { Text(text = title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = pin,
          onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pin = it },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
          label = { Text(stringResource(R.string.siren_pin_field_label)) },
          modifier = Modifier.fillMaxWidth().testTag("siren_pin_input"),
        )
        if (!errorText.isNullOrBlank()) {
          Text(
            text = errorText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSubmitPin(pin) },
        enabled = pin.length in 4..8,
        modifier = Modifier.testTag("siren_pin_submit"),
      ) {
        Text(text = stringResource(R.string.action_confirm))
      }
    },
    dismissButton = {
      if (dismissible) {
        TextButton(onClick = onDismiss) {
          Text(text = stringResource(R.string.action_cancel))
        }
      }
    },
  )
}

/**
 * Swipe-to-dismiss wrapper used for ignoring scan items or prompting removal of saved entries.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeActionContainer(
  isDelete: Boolean = false,
  onSwiped: () -> Unit,
  content: @Composable () -> Unit,
) {
  val extended = LocalGunzRadarColors.current
  val haptic = LocalHapticFeedback.current
  val dismissState =
    rememberSwipeToDismissBoxState(
      confirmValueChange = { value ->
        if (value == SwipeToDismissBoxValue.StartToEnd || value == SwipeToDismissBoxValue.EndToStart) {
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          onSwiped()
        }
        false
      }
    )

  SwipeToDismissBox(
    state = dismissState,
    backgroundContent = {
      val bgColor =
        if (isDelete) MaterialTheme.colorScheme.error.copy(alpha = 0.2f)
        else extended.caution.copy(alpha = 0.2f)
      val tint = if (isDelete) MaterialTheme.colorScheme.error else extended.caution
      Surface(
        color = bgColor,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxSize(),
      ) {
        Row(
          modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = if (isDelete) Icons.Filled.DeleteOutline else Icons.Filled.VisibilityOff,
              contentDescription = null,
              tint = tint,
            )
            Text(
              text =
                if (isDelete) stringResource(R.string.action_delete)
                else stringResource(R.string.action_ignore),
              style = MaterialTheme.typography.labelLarge,
              color = tint,
            )
          }
          Icon(
            imageVector = if (isDelete) Icons.Filled.DeleteOutline else Icons.Filled.VisibilityOff,
            contentDescription = null,
            tint = tint,
          )
        }
      }
    },
    content = { content() },
  )
}

/**
 * Informative local-only guest mode banner displayed when cloud sync is disabled.
 */
@Composable
fun GuestModeBannerCard(modifier: Modifier = Modifier) {
  val extended = LocalGunzRadarColors.current
  Surface(
    color = extended.neonPurple.copy(alpha = 0.12f),
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(1.dp, extended.neonPurple.copy(alpha = 0.45f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.CloudOff,
        contentDescription = null,
        tint = extended.neonPurple,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = stringResource(R.string.guest_cloud_disabled_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

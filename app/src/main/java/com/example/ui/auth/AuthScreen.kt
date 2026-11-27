package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.domain.model.AppLanguage
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.components.RadarSweepVisual
import com.example.ui.theme.LocalGunzRadarColors

/**
 * Branded authentication screen offering Google Sign-In via Jetpack Credential Manager
 * with cloud sync, plus an explicit local-only Guest Mode.
 */
@Composable
fun AuthScreen(
  currentLanguage: AppLanguage,
  onSelectLanguage: (AppLanguage) -> Unit,
  onAuthSuccess: () -> Unit,
  onContinueAsGuest: () -> Unit,
) {
  val context = LocalContext.current
  val activityContext: Context =
    remember(context) {
      var ctx = context
      while (ctx is ContextWrapper && ctx !is Activity) {
        ctx = ctx.baseContext
      }
      ctx
    }
  val scope = rememberCoroutineScope()
  val haptic = LocalHapticFeedback.current
  val credentialManager = remember(activityContext) { CredentialManager.create(activityContext) }
  var isLoading by remember { mutableStateOf(false) }
  var errorMessage by remember { mutableStateOf<String?>(null) }
  var visible by remember { mutableStateOf(false) }
  val extended = LocalGunzRadarColors.current

  LaunchedEffect(Unit) {
    visible = true
    attemptAutoSignIn(
      context = context,
      activityContext = activityContext,
      credentialManager = credentialManager,
      onAuthSuccess = onAuthSuccess,
      onUnauthenticated = {},
      scope = scope,
    )
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(
              MaterialTheme.colorScheme.background,
              MaterialTheme.colorScheme.surface,
              MaterialTheme.colorScheme.background,
            )
          )
        )
        .systemBarsPadding()
        .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    AnimatedVisibility(
      visible = visible,
      enter = fadeIn() + slideInVertically { it / 10 },
    ) {
      Column(
        modifier =
          Modifier.widthIn(max = 480.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Language selector right on sign-in for immediate Arabic/English RTL/LTR switching
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.Language,
            contentDescription = stringResource(R.string.settings_language),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          FilterChip(
            selected = currentLanguage == AppLanguage.ENGLISH,
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectLanguage(AppLanguage.ENGLISH)
            },
            label = { Text("English") },
            modifier = Modifier.testTag("auth_lang_en"),
          )
          FilterChip(
            selected = currentLanguage == AppLanguage.ARABIC,
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectLanguage(AppLanguage.ARABIC)
            },
            label = { Text("العربية") },
            modifier = Modifier.testTag("auth_lang_ar"),
          )
        }

        RadarSweepVisual(
          modifier = Modifier.size(150.dp),
          active = true,
        )

        Text(
          text = stringResource(R.string.auth_title),
          style = MaterialTheme.typography.displaySmall,
          color = MaterialTheme.colorScheme.primary,
          textAlign = TextAlign.Center,
        )

        Text(
          text = stringResource(R.string.auth_subtitle),
          style = MaterialTheme.typography.titleMedium,
          color = extended.neonPurple,
          textAlign = TextAlign.Center,
        )

        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = MaterialTheme.shapes.large,
          modifier = Modifier.fillMaxWidth(),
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
                imageVector = Icons.Filled.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = stringResource(R.string.auth_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }

            DefensiveScopeBanner()
          }
        }

        if (errorMessage != null) {
          Text(
            text = errorMessage!!,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("auth_error_text"),
          )
        }

        Spacer(modifier = Modifier.height(4.dp))

        val cancelledText = stringResource(R.string.auth_cancelled)
        Button(
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            errorMessage = null
            isLoading = true
            onGoogleSignInClicked(
              context = context,
              activityContext = activityContext,
              credentialManager = credentialManager,
              onAuthSuccess = {
                isLoading = false
                onAuthSuccess()
              },
              onAuthError = { msg ->
                isLoading = false
                errorMessage = msg
              },
              scope = scope,
              onAuthCancelled = {
                isLoading = false
                errorMessage = cancelledText
              },
            )
          },
          enabled = !isLoading,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
          modifier =
            Modifier.fillMaxWidth()
              .height(54.dp)
              .testTag("google_sign_in_button"),
        ) {
          if (isLoading) {
            CircularProgressIndicator(
              modifier = Modifier.size(22.dp),
              color = MaterialTheme.colorScheme.onPrimary,
              strokeWidth = 2.dp,
            )
            Spacer(modifier = Modifier.size(10.dp))
            Text(text = stringResource(R.string.auth_signing_in))
          } else {
            Icon(
              imageVector = Icons.Filled.Radar,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.size(10.dp))
            Text(
              text = stringResource(R.string.auth_sign_in_google),
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }

        OutlinedButton(
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onContinueAsGuest()
          },
          enabled = !isLoading,
          border = BorderStroke(1.dp, extended.neonPurple.copy(alpha = 0.7f)),
          modifier =
            Modifier.fillMaxWidth()
              .height(50.dp)
              .testTag("guest_sign_in_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.PersonOutline,
            contentDescription = null,
            tint = extended.neonPurple,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.size(10.dp))
          Text(
            text = stringResource(R.string.auth_continue_guest),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        Text(
          text = stringResource(R.string.auth_guest_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

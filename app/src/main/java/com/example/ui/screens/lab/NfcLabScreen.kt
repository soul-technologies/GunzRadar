package com.example.ui.screens.lab

import android.app.Activity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.NfcLabViewModel
import com.example.util.BidiUtils

@Composable
fun NfcLabScreen(onBack: () -> Unit, onShowSnackbar: (String) -> Unit) {
  val vm: NfcLabViewModel = hiltViewModel()
  val state by vm.state.collectAsStateWithLifecycle()
  val colors = LocalGunzRadarColors.current
  val act = LocalContext.current as? Activity

  LaunchedEffect(Unit) { act?.let(vm::bind) }
  DisposableEffect(Unit) { onDispose { act?.let(vm::stopScan) } }

  LabToolScaffold(
    title = stringResource(R.string.nfc_title),
    explanationText = stringResource(R.string.nfc_explain),
    shareText = state.dump?.uidHex,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      LabSectionCard {
        Text(
          text = when {
            !state.available -> stringResource(R.string.nfc_unavailable)
            !state.enabled -> stringResource(R.string.nfc_disabled)
            else -> stringResource(R.string.nfc_ready)
          },
          color = if (state.available && state.enabled) colors.safe else colors.caution,
          style = MaterialTheme.typography.titleSmall)
        Button(onClick = { act?.let { if (state.scanning) vm.stopScan(it) else vm.startScan(it) } },
          enabled = state.available && state.enabled,
          modifier = Modifier.fillMaxWidth().testTag("nfc_scan_toggle")) {
          Text(if (state.scanning) stringResource(R.string.nfc_stop) else stringResource(R.string.nfc_start))
        }
      }
    }
    item {
      LabSectionCard {
        Text(stringResource(R.string.nfc_write), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(state.writeUrl, vm::setWriteUrl, label = { Text(stringResource(R.string.nfc_url)) },
          singleLine = true, modifier = Modifier.fillMaxWidth().testTag("nfc_url"))
        OutlinedButton(vm::armUrl, modifier = Modifier.fillMaxWidth().testTag("nfc_arm_url")) {
          Text(stringResource(R.string.nfc_arm))
        }
        OutlinedTextField(state.writeText, vm::setWriteText, label = { Text(stringResource(R.string.nfc_text)) },
          singleLine = true, modifier = Modifier.fillMaxWidth().testTag("nfc_text"))
        OutlinedButton(vm::armText, modifier = Modifier.fillMaxWidth().testTag("nfc_arm_text")) {
          Text(stringResource(R.string.nfc_arm))
        }
      }
    }
    state.dump?.let { d ->
      item {
        LabSectionCard {
          Text(stringResource(R.string.nfc_dump), style = MaterialTheme.typography.titleMedium)
          Text(BidiUtils.ltrIsolate("UID ${d.uidHex}"), style = MaterialTheme.typography.bodySmall)
          Text(BidiUtils.ltrIsolate("max ${d.maxTransceiveBytes} writable=${d.writable}"),
            style = MaterialTheme.typography.bodySmall)
          d.technologies.forEach { Text("• ${it.tech}", style = MaterialTheme.typography.bodySmall) }
          d.ndefRecords.forEach { Text(BidiUtils.ltrIsolate(it), style = MaterialTheme.typography.bodySmall) }
        }
      }
    }
    item {
      LabSectionCard {
        Text(stringResource(R.string.ir_log), style = MaterialTheme.typography.titleMedium)
        state.log.forEach { Text(BidiUtils.ltrIsolate(it), style = MaterialTheme.typography.bodySmall) }
      }
    }
  }
}

package com.example.ui.screens.lab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.IrProtocol
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.IrForgeViewModel
import com.example.util.BidiUtils

@Composable
fun IrForgeScreen(onBack: () -> Unit, onShowSnackbar: (String) -> Unit) {
  val vm: IrForgeViewModel = hiltViewModel()
  val state by vm.state.collectAsStateWithLifecycle()
  val colors = LocalGunzRadarColors.current

  LabToolScaffold(
    title = stringResource(R.string.ir_title),
    explanationText = stringResource(R.string.ir_explain),
    shareText = state.log.firstOrNull(),
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      LabSectionCard {
        Text(if (state.hasEmitter) stringResource(R.string.ir_emitter_ok) else stringResource(R.string.ir_no_emitter),
          color = if (state.hasEmitter) colors.safe else colors.risk,
          style = MaterialTheme.typography.titleSmall)
      }
    }
    item {
      LabSectionCard {
        Text(stringResource(R.string.ir_protocol), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          IrProtocol.entries.forEach { p ->
            FilterChip(selected = state.protocol == p, onClick = { vm.setProtocol(p) },
              label = { Text(p.name) }, modifier = Modifier.testTag("ir_proto_${p.name}"))
          }
        }
        OutlinedTextField(state.address, vm::setAddress, label = { Text(stringResource(R.string.ir_address)) },
          singleLine = true, modifier = Modifier.fillMaxWidth().testTag("ir_addr"))
        OutlinedTextField(state.command, vm::setCommand, label = { Text(stringResource(R.string.ir_command)) },
          singleLine = true, modifier = Modifier.fillMaxWidth().testTag("ir_cmd"))
        OutlinedTextField(state.freqOverride, vm::setFreq, label = { Text(stringResource(R.string.ir_freq)) },
          singleLine = true, modifier = Modifier.fillMaxWidth().testTag("ir_freq"))
        Button(vm::sendOnce, enabled = state.hasEmitter && !state.sweep.running,
          modifier = Modifier.fillMaxWidth().testTag("ir_send")) { Text(stringResource(R.string.ir_send)) }
      }
    }
    item {
      LabSectionCard {
        Text(stringResource(R.string.ir_sweep), style = MaterialTheme.typography.titleMedium)
        Text("${state.sweep.current}/${state.sweep.total}", style = MaterialTheme.typography.bodySmall, color = colors.caution)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          Button(vm::startSweep, enabled = state.hasEmitter && !state.sweep.running,
            modifier = Modifier.weight(1f).testTag("ir_sweep_start")) { Text(stringResource(R.string.ir_sweep_start)) }
          OutlinedButton(vm::stopSweep, enabled = state.sweep.running,
            modifier = Modifier.weight(1f).testTag("ir_sweep_stop")) { Text(stringResource(R.string.ir_sweep_stop)) }
        }
      }
    }
    item {
      LabSectionCard {
        Text(stringResource(R.string.ir_log), style = MaterialTheme.typography.titleMedium)
        if (state.log.isEmpty()) Text(stringResource(R.string.ir_log_empty), style = MaterialTheme.typography.bodySmall)
        state.log.forEach { Text(BidiUtils.ltrIsolate(it), style = MaterialTheme.typography.bodySmall) }
      }
    }
  }
}

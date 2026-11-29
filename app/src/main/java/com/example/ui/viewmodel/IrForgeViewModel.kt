package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ir.IrProtocolEncoder
import com.example.data.ir.IrTransmitter
import com.example.domain.model.IrProtocol
import com.example.domain.model.IrSweepState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class IrUiState(
  val hasEmitter: Boolean = false, val protocol: IrProtocol = IrProtocol.NEC,
  val address: String = "0x04", val command: String = "0x08", val freqOverride: String = "",
  val log: List<String> = emptyList(), val sweep: IrSweepState = IrSweepState(),
)

@HiltViewModel
class IrForgeViewModel @Inject constructor(private val tx: IrTransmitter) : ViewModel() {

  private val _state = MutableStateFlow(IrUiState())
  val state: StateFlow<IrUiState> = _state.asStateFlow()
  private var job: Job? = null

  init { _state.update { it.copy(hasEmitter = tx.hasEmitter) } }

  fun setProtocol(p: IrProtocol) = _state.update { it.copy(protocol = p) }
  fun setAddress(v: String) = _state.update { it.copy(address = v.take(10)) }
  fun setCommand(v: String) = _state.update { it.copy(command = v.take(10)) }
  fun setFreq(v: String) = _state.update { it.copy(freqOverride = v.take(6)) }

  private fun num(raw: String): Int? {
    val t = raw.trim()
    return runCatching { if (t.startsWith("0x")) t.removePrefix("0x").toInt(16) else t.toInt() }.getOrNull()
  }

  fun sendOnce() {
    val a = num(_state.value.address) ?: return
    val c = num(_state.value.command) ?: return
    var f = IrProtocolEncoder.encode(_state.value.protocol, a, c)
    _state.value.freqOverride.toIntOrNull()?.let { f = f.copy(frequencyHz = it) }
    val r = tx.send(f)
    _state.update { it.copy(log = (listOf("${if (r.ok) "OK" else "ERR"} ${r.detail}") + it.log).take(60)) }
  }

  fun startSweep() {
    if (_state.value.sweep.running) return
    val a = num(_state.value.address) ?: return
    val p = _state.value.protocol
    job = viewModelScope.launch {
      _state.update { it.copy(sweep = IrSweepState(true, p, a, 0, 256)) }
      for (c in 0 until 256) {
        if (!_state.value.sweep.running) break
        tx.send(IrProtocolEncoder.encode(p, a, c))
        _state.update { it.copy(sweep = it.sweep.copy(current = c, lastSent = c)) }
        delay(180)
      }
      _state.update { it.copy(sweep = it.sweep.copy(running = false)) }
    }
  }

  fun stopSweep() { _state.update { it.copy(sweep = it.sweep.copy(running = false)) }; job?.cancel() }
}

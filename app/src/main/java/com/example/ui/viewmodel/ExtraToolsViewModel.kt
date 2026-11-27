package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.lab.ExtraToolsEngine
import com.example.data.lab.SubnetCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object XtKeys {
  const val SWEEP = "Host sweep"
  const val SSDP = "UPnP/SSDP discovery"
  const val MDNS = "mDNS discovery"
  const val WOL = "Wake-on-LAN"
  const val CALC = "Subnet calculator"
  const val DNS = "DNS leak check"
  const val CVE = "CVE lookup"
  const val HARDENING = "Hardening score"
}

data class ExtraToolsUiState(
  val wifiPrefix: String? = null,
  val gateway: String? = null,
  val running: String? = null,
  val results: Map<String, List<String>> = emptyMap(),
  val errors: Map<String, String> = emptyMap(),
  val calcInput: String = "192.168.1.0/24",
  val cveInput: String = "",
  val macInput: String = "",
  val history: List<String> = emptyList(),
)

@HiltViewModel
class ExtraToolsViewModel @Inject constructor(private val engine: ExtraToolsEngine) : ViewModel() {

  private val _uiState = MutableStateFlow(ExtraToolsUiState())
  val uiState: StateFlow<ExtraToolsUiState> = _uiState.asStateFlow()

  fun refreshContext() {
    val (prefix, gateway) = engine.wifiContext()
    _uiState.update { it.copy(wifiPrefix = prefix, gateway = gateway, history = engine.history()) }
  }

  fun setCalcInput(value: String) = _uiState.update { it.copy(calcInput = value.take(32)) }

  fun setCveInput(value: String) = _uiState.update { it.copy(cveInput = value.take(80)) }

  fun setMacInput(value: String) = _uiState.update { it.copy(macInput = value.take(24)) }

  private fun launchTool(key: String, block: suspend () -> List<String>) {
    if (_uiState.value.running != null) return
    _uiState.update { it.copy(running = key, errors = it.errors - key) }
    viewModelScope.launch {
      try {
        val lines = block()
        engine.addHistory(key, lines.firstOrNull().orEmpty())
        _uiState.update {
          it.copy(running = null, results = it.results + (key to lines), history = engine.history())
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _uiState.update {
          it.copy(running = null, errors = it.errors + (key to (e.message ?: e.javaClass.simpleName)))
        }
      }
    }
  }

  private fun requirePrefix(key: String): String? {
    val prefix = engine.wifiContext().first
    if (prefix == null) {
      _uiState.update { it.copy(errors = it.errors + (key to "NOT_CONNECTED_TO_WIFI")) }
    }
    return prefix
  }

  fun runSweep() {
    val prefix = requirePrefix(XtKeys.SWEEP) ?: return
    launchTool(XtKeys.SWEEP) { engine.sweepSubnet(prefix) }
  }

  fun runSsdp() {
    requirePrefix(XtKeys.SSDP) ?: return
    launchTool(XtKeys.SSDP) { engine.ssdpDiscover() }
  }

  fun runMdns() {
    requirePrefix(XtKeys.MDNS) ?: return
    launchTool(XtKeys.MDNS) { engine.mdnsDiscover() }
  }

  fun macIsValid(): Boolean = engine.parseMac(_uiState.value.macInput) != null

  fun runWakeOnLan() {
    val prefix = requirePrefix(XtKeys.WOL) ?: return
    val mac = engine.parseMac(_uiState.value.macInput)
    if (mac == null) {
      _uiState.update { it.copy(errors = it.errors + (XtKeys.WOL to "INVALID_MAC")) }
      return
    }
    launchTool(XtKeys.WOL) { engine.sendWakeOnLan(mac, prefix) }
  }

  fun runCalc() {
    val lines = SubnetCalculator.calculate(_uiState.value.calcInput)
    _uiState.update {
      if (lines == null) {
        it.copy(errors = it.errors + (XtKeys.CALC to "INVALID_CIDR"))
      } else {
        it.copy(results = it.results + (XtKeys.CALC to lines), errors = it.errors - XtKeys.CALC)
      }
    }
  }

  fun runDns() = launchTool(XtKeys.DNS) { engine.dnsResolverCheck() }

  fun runCve() {
    val kw = _uiState.value.cveInput
    launchTool(XtKeys.CVE) { engine.cveSearch(kw) }
  }

  fun runHardening() = launchTool(XtKeys.HARDENING) { engine.hardeningLines() }

  fun clearHistory() {
    engine.clearHistory()
    _uiState.update { it.copy(history = emptyList()) }
  }
}

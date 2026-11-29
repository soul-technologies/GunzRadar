package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.lab.OffenseEngine
import com.example.domain.model.ArpWatchReport
import com.example.domain.model.BaselineReport
import com.example.domain.model.DeauthRiskReport
import com.example.domain.model.FeedImportResult
import com.example.domain.model.HomoglyphReport
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object OfKeys {
  const val HOMOGLYPH = "homoglyph"
  const val ARP = "arp"
  const val DEAUTH = "deauth"
  const val BASELINE = "baseline"
  const val FEED = "feed"
}

data class OffenseUiState(
  val running: String? = null,
  val errors: Map<String, String> = emptyMap(),
  val hostInput: String = "",
  val homoglyph: HomoglyphReport? = null,
  val arp: ArpWatchReport? = null,
  val deauth: DeauthRiskReport? = null,
  val baseline: BaselineReport? = null,
  val feedExport: String? = null,
  val feedImport: FeedImportResult? = null,
)

@HiltViewModel
class OffenseLabViewModel @Inject constructor(private val engine: OffenseEngine) : ViewModel() {

  private val _uiState = MutableStateFlow(OffenseUiState())
  val uiState: StateFlow<OffenseUiState> = _uiState.asStateFlow()

  fun setHostInput(v: String) = _uiState.update { it.copy(hostInput = v.take(200)) }

  private fun launch(key: String, block: suspend () -> Unit) {
    if (_uiState.value.running != null) return
    _uiState.update { it.copy(running = key, errors = it.errors - key) }
    viewModelScope.launch {
      try { block(); _uiState.update { it.copy(running = null) } }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { _uiState.update { it.copy(running = null, errors = it.errors + (key to (e.message ?: "ERR"))) } }
    }
  }

  fun runHomoglyph() {
    val h = _uiState.value.hostInput
    if (h.isBlank()) return
    launch(OfKeys.HOMOGLYPH) { val r = engine.analyzeHomoglyph(h); _uiState.update { it.copy(homoglyph = r) } }
  }

  fun runArp() = launch(OfKeys.ARP) { val r = engine.analyzeArp(); _uiState.update { it.copy(arp = r) } }
  fun runDeauth() = launch(OfKeys.DEAUTH) { val r = engine.analyzeDeauthRisk(); _uiState.update { it.copy(deauth = r) } }
  fun runBaselineSnapshot() = launch(OfKeys.BASELINE) { val r = engine.takeBaseline(); _uiState.update { it.copy(baseline = r) } }
  fun runBaselineCompare() = launch(OfKeys.BASELINE) { val r = engine.compareBaseline(); _uiState.update { it.copy(baseline = r) } }
  fun runExport() = launch(OfKeys.FEED) { val r = engine.exportFeed(); _uiState.update { it.copy(feedExport = r.content) } }
  fun runImport(text: String) = launch(OfKeys.FEED) { val r = engine.importFeed(text); _uiState.update { it.copy(feedImport = r) } }
}

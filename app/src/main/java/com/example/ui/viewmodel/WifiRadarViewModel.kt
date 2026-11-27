package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.GunzRadarRepository
import com.example.data.scanner.WifiRadarScanner
import com.example.domain.model.EncryptionType
import com.example.domain.model.UiState
import com.example.domain.model.WifiNetworkItem
import com.example.domain.model.WifiSnapshotRecord
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WifiFilterMode {
  ALL,
  SECURE,
  OPEN_OR_LEGACY,
}

data class WifiRadarUiState(
  val networks: List<WifiNetworkItem> = emptyList(),
  val scanning: Boolean = false,
  val wifiEnabled: Boolean = true,
  val filterMode: WifiFilterMode = WifiFilterMode.ALL,
  val actionMessage: String? = null,
)

@HiltViewModel(assistedFactory = WifiRadarViewModel.Factory::class)
class WifiRadarViewModel
@AssistedInject
constructor(
  @Assisted private val userId: String,
  private val scanner: WifiRadarScanner,
  private val repository: GunzRadarRepository,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(userId: String): WifiRadarViewModel
  }

  private val _uiState = MutableStateFlow(WifiRadarUiState(wifiEnabled = scanner.isWifiEnabled()))
  val uiState: StateFlow<WifiRadarUiState> = _uiState.asStateFlow()

  val savedSnapshots: StateFlow<UiState<List<WifiSnapshotRecord>>> =
    repository
      .observeWifiSnapshots(userId)
      .map<List<WifiSnapshotRecord>, UiState<List<WifiSnapshotRecord>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing Wi-Fi snapshots", rootError)
        emit(UiState.Error(rootError.localizedMessage ?: "Failed to load saved snapshots"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UiState.Loading,
      )

  private var scanJob: Job? = null

  fun startScanning() {
    val enabled = scanner.isWifiEnabled()
    _uiState.update { it.copy(wifiEnabled = enabled, scanning = enabled) }
    if (!enabled) return

    if (scanJob?.isActive == true) {
      val refreshed = scanner.triggerRefresh()
      _uiState.update { it.copy(networks = refreshed, wifiEnabled = scanner.isWifiEnabled()) }
      return
    }

    scanJob =
      viewModelScope.launch {
        scanner.observeWifiScans().collect { list ->
          _uiState.update {
            it.copy(
              networks = list,
              wifiEnabled = scanner.isWifiEnabled(),
              scanning = true,
            )
          }
        }
      }
  }

  fun stopScanning() {
    scanJob?.cancel()
    scanJob = null
    _uiState.update { it.copy(scanning = false) }
  }

  fun setFilter(mode: WifiFilterMode) {
    _uiState.update { it.copy(filterMode = mode) }
  }

  fun saveSnapshot(item: WifiNetworkItem) {
    viewModelScope.launch {
      repository
        .saveWifiSnapshot(userId, item)
        .onSuccess { _uiState.update { it.copy(actionMessage = "SAVED") } }
        .onFailure { err ->
          _uiState.update { it.copy(actionMessage = err.localizedMessage ?: "Save failed") }
        }
    }
  }

  fun deleteSnapshot(snapshotId: String) {
    viewModelScope.launch {
      repository.deleteWifiSnapshot(userId, snapshotId)
    }
  }

  fun clearMessage() {
    _uiState.update { it.copy(actionMessage = null) }
  }

  fun filteredNetworks(state: WifiRadarUiState): List<WifiNetworkItem> {
    return when (state.filterMode) {
      WifiFilterMode.ALL -> state.networks
      WifiFilterMode.SECURE ->
        state.networks.filter {
          it.encryption == EncryptionType.WPA3 || it.encryption == EncryptionType.WPA2
        }
      WifiFilterMode.OPEN_OR_LEGACY ->
        state.networks.filter {
          it.encryption == EncryptionType.OPEN ||
            it.encryption == EncryptionType.WEP ||
            it.encryption == EncryptionType.WPA
        }
    }
  }

  override fun onCleared() {
    super.onCleared()
    scanJob?.cancel()
  }

  private companion object {
    const val TAG = "WifiRadarVM"
  }
}

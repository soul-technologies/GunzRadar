package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.scanner.BleRadarScanner
import com.example.domain.model.BleDeviceItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BleRadarUiState(
  val devices: List<BleDeviceItem> = emptyList(),
  val ignoredAddresses: Set<String> = emptySet(),
  val scanning: Boolean = false,
  val isRefreshing: Boolean = false,
  val bluetoothSupported: Boolean = true,
  val bluetoothEnabled: Boolean = true,
  val errorMessage: String? = null,
)

@HiltViewModel
class BleRadarViewModel
@Inject
constructor(
  private val bleScanner: BleRadarScanner,
) : ViewModel() {

  private val _uiState =
    MutableStateFlow(
      BleRadarUiState(
        bluetoothSupported = bleScanner.isBluetoothSupported(),
        bluetoothEnabled = bleScanner.isBluetoothEnabled(),
      )
    )
  val uiState: StateFlow<BleRadarUiState> = _uiState.asStateFlow()

  private var scanJob: Job? = null

  fun refreshAdapterState() {
    _uiState.update {
      it.copy(
        bluetoothSupported = bleScanner.isBluetoothSupported(),
        bluetoothEnabled = bleScanner.isBluetoothEnabled(),
      )
    }
  }

  fun startScan() {
    val supported = bleScanner.isBluetoothSupported()
    val enabled = bleScanner.isBluetoothEnabled()
    _uiState.update {
      it.copy(
        bluetoothSupported = supported,
        bluetoothEnabled = enabled,
        errorMessage = null,
      )
    }
    if (!supported || !enabled) return

    scanJob?.cancel()
    _uiState.update { it.copy(scanning = true) }
    scanJob =
      viewModelScope.launch {
        bleScanner
          .observeBleDevices()
          .catch { err ->
            _uiState.update {
              it.copy(
                scanning = false,
                errorMessage = err.localizedMessage ?: "BLE scan failed",
              )
            }
          }
          .collect { devices ->
            _uiState.update { it.copy(devices = devices, scanning = true) }
          }
      }
  }

  fun pullToRefresh() {
    _uiState.update { it.copy(isRefreshing = true) }
    startScan()
    _uiState.update { it.copy(isRefreshing = false) }
  }

  fun ignoreDevice(address: String) {
    _uiState.update { it.copy(ignoredAddresses = it.ignoredAddresses + address) }
  }

  fun restoreIgnoredDevices() {
    _uiState.update { it.copy(ignoredAddresses = emptySet()) }
  }

  fun visibleDevices(state: BleRadarUiState): List<BleDeviceItem> =
    state.devices.filterNot { it.address in state.ignoredAddresses }

  fun stopScan() {
    scanJob?.cancel()
    scanJob = null
    _uiState.update { it.copy(scanning = false) }
  }

  override fun onCleared() {
    super.onCleared()
    scanJob?.cancel()
  }
}

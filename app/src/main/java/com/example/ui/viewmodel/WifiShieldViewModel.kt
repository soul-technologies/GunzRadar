package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.GunzRadarRepository
import com.example.data.scanner.PublicWifiShieldScanner
import com.example.domain.model.ShieldAuditResult
import com.example.domain.model.ShieldReportRecord
import com.example.domain.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WifiShieldUiState(
  val auditing: Boolean = false,
  val latestResult: ShieldAuditResult? = null,
  val actionMessage: String? = null,
)

@HiltViewModel(assistedFactory = WifiShieldViewModel.Factory::class)
class WifiShieldViewModel
@AssistedInject
constructor(
  @Assisted private val userId: String,
  private val shieldScanner: PublicWifiShieldScanner,
  private val repository: GunzRadarRepository,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(userId: String): WifiShieldViewModel
  }

  private val _uiState = MutableStateFlow(WifiShieldUiState())
  val uiState: StateFlow<WifiShieldUiState> = _uiState.asStateFlow()

  val reportHistory: StateFlow<UiState<List<ShieldReportRecord>>> =
    repository
      .observeShieldReports(userId)
      .map<List<ShieldReportRecord>, UiState<List<ShieldReportRecord>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing shield reports", rootError)
        emit(UiState.Error(rootError.localizedMessage ?: "Failed to load audit history"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UiState.Loading,
      )

  fun runAudit(localizedContext: Context) {
    if (_uiState.value.auditing) return
    _uiState.update { it.copy(auditing = true, actionMessage = null) }
    viewModelScope.launch {
      val result = shieldScanner.runAudit(localizedContext)
      _uiState.update { it.copy(auditing = false, latestResult = result) }
    }
  }

  fun saveLatestReport() {
    val result = _uiState.value.latestResult ?: return
    if (!result.connectedToWifi) return
    viewModelScope.launch {
      repository
        .saveShieldReport(userId, result)
        .onSuccess { _uiState.update { it.copy(actionMessage = "SAVED") } }
        .onFailure { err ->
          _uiState.update { it.copy(actionMessage = err.localizedMessage ?: "Failed to save") }
        }
    }
  }

  fun deleteReport(reportId: String) {
    viewModelScope.launch {
      repository.deleteShieldReport(userId, reportId)
    }
  }

  fun clearMessage() {
    _uiState.update { it.copy(actionMessage = null) }
  }

  private companion object {
    const val TAG = "WifiShieldVM"
  }
}

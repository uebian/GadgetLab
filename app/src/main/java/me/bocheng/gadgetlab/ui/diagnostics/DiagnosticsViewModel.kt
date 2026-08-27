package me.bocheng.gadgetlab.ui.diagnostics

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.bocheng.gadgetlab.GadgetLabApplication
import me.bocheng.gadgetlab.diagnostics.DiagnosticSnapshot
import me.bocheng.gadgetlab.diagnostics.toDiagnosticSnapshot

class DiagnosticsViewModel(application: Application) : AndroidViewModel(application) {

    private val rootSessionManager =
        (application as GadgetLabApplication).rootSessionManager
    private val mutableUiState =
        MutableStateFlow<DiagnosticsUiState>(DiagnosticsUiState.Loading)
    val uiState = mutableUiState.asStateFlow()

    private var collectionJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        val service = rootSessionManager.diagnosticsService
        if (service == null) {
            mutableUiState.value = DiagnosticsUiState.Error(
                "The root service is not connected.",
            )
            return
        }

        val previousSnapshot = (mutableUiState.value as? DiagnosticsUiState.Ready)?.snapshot
        mutableUiState.value = if (previousSnapshot == null) {
            DiagnosticsUiState.Loading
        } else {
            DiagnosticsUiState.Ready(previousSnapshot, isRefreshing = true)
        }

        collectionJob?.cancel()
        collectionJob = viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    service.collectDiagnostics().toDiagnosticSnapshot()
                }
            }.onSuccess { snapshot ->
                mutableUiState.value = DiagnosticsUiState.Ready(snapshot)
            }.onFailure { error ->
                mutableUiState.value = DiagnosticsUiState.Error(
                    error.message ?: "Diagnostics collection failed.",
                )
            }
        }
    }

    override fun onCleared() {
        collectionJob?.cancel()
    }
}

sealed interface DiagnosticsUiState {
    data object Loading : DiagnosticsUiState
    data class Ready(
        val snapshot: DiagnosticSnapshot,
        val isRefreshing: Boolean = false,
    ) : DiagnosticsUiState
    data class Error(val message: String) : DiagnosticsUiState
}

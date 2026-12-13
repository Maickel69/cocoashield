package com.cocoashield.app.ui.viewmodel

import com.cocoashield.app.data.local.DiagnosisEntity
import com.cocoashield.app.updater.UpdateUiState

data class MainUiState(
    val farmerName: String = "Maicol Alberto",
    val farmName: String = "Finca Cacaotera Lote 1",
    val region: String = "Napo",
    val isOnline: Boolean = false,
    val isAnalyzing: Boolean = false,
    val isSyncing: Boolean = false,
    val isRefreshing: Boolean = false,
    val totalScans: Int = 0,
    val diseasedScans: Int = 0,
    val healthyScans: Int = 0,
    val recentDiagnoses: List<DiagnosisEntity> = emptyList(),
    val allDiagnoses: List<DiagnosisEntity> = emptyList(),
    val updateState: UpdateUiState = UpdateUiState(),
    val snackbarMessage: String? = null
)

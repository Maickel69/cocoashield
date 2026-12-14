package com.cocoashield.app.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.cocoashield.app.data.local.AppDatabase
import com.cocoashield.app.data.local.DiagnosisEntity
import com.cocoashield.app.data.local.UserPreferences
import com.cocoashield.app.data.local.UserProfile
import com.cocoashield.app.data.remote.AppVersionInfo
import com.cocoashield.app.data.repository.DiagnosisRepository
import com.cocoashield.app.updater.AppUpdateManager
import com.cocoashield.app.updater.UpdateUiState
import com.cocoashield.app.utils.LocationHelper
import com.cocoashield.app.workers.SyncWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

private data class LocalViewState(
    val isOnline: Boolean = false,
    val isAnalyzing: Boolean = false,
    val isSyncing: Boolean = false,
    val isRefreshing: Boolean = false,
    val snackbarMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getDatabase(application)
    private val repository = DiagnosisRepository(database.diagnosisDao(), context = application)
    private val updateManager = AppUpdateManager(application)
    private val userPreferences = UserPreferences(application)

    private val connectivityManager = application.getSystemService(ConnectivityManager::class.java)
    private val localState = MutableStateFlow(LocalViewState())

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            localState.update { it.copy(isOnline = true) }
            syncBidirectionalInBackground()
            checkForAppUpdates(isManual = false, force = false)
        }

        override fun onLost(network: Network) {
            localState.update { it.copy(isOnline = false) }
        }
    }

    private val dbStatsFlow = combine(
        repository.totalCount,
        repository.diseasedCount,
        repository.healthyCount,
        repository.recentDiagnoses,
        repository.allDiagnoses
    ) { total, diseased, healthy, recent, all ->
        DbSnapshot(total, diseased, healthy, recent, all)
    }

    val uiState: StateFlow<MainUiState> = combine(
        userPreferences.profile,
        localState,
        dbStatsFlow,
        updateManager.state
    ) { profile: UserProfile, local: LocalViewState, db: DbSnapshot, upd: UpdateUiState ->
        MainUiState(
            farmerName = profile.farmerName,
            farmName = profile.farmName,
            region = profile.region,
            isOnline = local.isOnline,
            isAnalyzing = local.isAnalyzing,
            isSyncing = local.isSyncing,
            isRefreshing = local.isRefreshing,
            totalScans = db.total,
            diseasedScans = db.diseased,
            healthyScans = db.healthy,
            recentDiagnoses = db.recent,
            allDiagnoses = db.all,
            updateState = upd,
            snackbarMessage = local.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState()
    )

    init {
        registerNetworkMonitor()
        checkForAppUpdates(isManual = false)
        if (localState.value.isOnline) {
            syncBidirectionalInBackground()
        }
    }

    private fun registerNetworkMonitor() {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            connectivityManager?.registerNetworkCallback(request, networkCallback)
        }
        val active = connectivityManager?.activeNetwork
        val caps = connectivityManager?.getNetworkCapabilities(active)
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        localState.update { it.copy(isOnline = online) }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        }
    }

    fun processScannedBitmap(bitmap: Bitmap) {
        if (localState.value.isAnalyzing) return
        viewModelScope.launch {
            localState.update { it.copy(isAnalyzing = true) }
            try {
                val context = getApplication<Application>()
                val profile = userPreferences.profile.value
                val coords = LocationHelper.getBestLastKnownLocation(context)
                val outcome = repository.analyzeAndSave(
                    bitmap = bitmap,
                    filesDir = context.filesDir,
                    farmerName = profile.farmerName,
                    farmName = profile.farmName,
                    region = profile.region,
                    latitude = coords.latitude,
                    longitude = coords.longitude,
                    isOnline = localState.value.isOnline
                )

                if (outcome.rejectedNotCocoa) {
                    localState.update {
                        it.copy(
                            isAnalyzing = false,
                            snackbarMessage = "No es cacao — no se registró. Enfoca una mazorca o rama."
                        )
                    }
                    return@launch
                }

                if (!outcome.usedCloudAi) {
                    enqueueImmediateSyncWhenConnected()
                }

                val modeLabel = if (outcome.usedCloudAi) "IA Nube (Gemini)" else "IA Local Offline"
                val gpsLabel = if (coords.isRealGps) "GPS real" else "GPS por defecto"
                localState.update {
                    it.copy(
                        isAnalyzing = false,
                        snackbarMessage = "${outcome.entity.disease} (${outcome.entity.certainty}%) • $modeLabel • $gpsLabel"
                    )
                }
            } catch (e: Exception) {
                localState.update {
                    it.copy(
                        isAnalyzing = false,
                        snackbarMessage = "Error al analizar imagen: ${e.message ?: "desconocido"}"
                    )
                }
            }
        }
    }

    fun triggerManualSync() {
        if (localState.value.isSyncing) return
        viewModelScope.launch {
            localState.update { it.copy(isSyncing = true) }
            val count = repository.syncPendingCases()
            localState.update {
                it.copy(
                    isSyncing = false,
                    snackbarMessage = if (count > 0) {
                        "Sincronizados $count diagnósticos con la nube"
                    } else {
                        "No hay diagnósticos pendientes o no hay conexión"
                    }
                )
            }
        }
    }

    fun deleteDiagnosis(entity: DiagnosisEntity) {
        viewModelScope.launch {
            repository.deleteDiagnosis(entity)
            localState.update {
                it.copy(snackbarMessage = "Registro de ${entity.disease} eliminado")
            }
        }
    }

    fun updateProfile(farmerName: String, farmName: String, region: String) {
        userPreferences.updateProfile(farmerName, farmName, region)
        localState.update {
            it.copy(snackbarMessage = "Perfil del técnico actualizado")
        }
    }

    fun onAppResumed() {
        if (localState.value.isOnline) {
            checkForAppUpdates(isManual = false, force = false)
            syncBidirectionalInBackground()
        }
    }

    private fun syncBidirectionalInBackground() {
        viewModelScope.launch {
            repository.syncPendingCases()
            repository.fetchRemoteCases()
        }
    }

    fun refreshAll() {
        if (localState.value.isRefreshing) return
        viewModelScope.launch {
            localState.update { it.copy(isRefreshing = true) }
            val synced = repository.syncPendingCases()
            repository.fetchRemoteCases()
            updateManager.checkForUpdates(autoDownloadInBackground = true, force = true)
            localState.update {
                it.copy(
                    isRefreshing = false,
                    snackbarMessage = if (synced > 0) {
                        "Actualizado • $synced casos sincronizados"
                    } else {
                        "Datos actualizados"
                    }
                )
            }
        }
    }

    fun checkForAppUpdates(isManual: Boolean = false, force: Boolean = isManual) {
        viewModelScope.launch {
            val update = updateManager.checkForUpdates(
                autoDownloadInBackground = true,
                force = force
            )
            if (isManual && update == null) {
                localState.update {
                    it.copy(snackbarMessage = "CocoaShield AI está actualizado a la última versión")
                }
            }
        }
    }

    fun triggerAppUpdate() {
        val state = uiState.value.updateState
        val info = state.versionInfo ?: return
        if (state.isReadyToInstall) {
            updateManager.installReadyApk()
        } else {
            updateManager.startBackgroundDownload(info)
        }
    }

    fun minimizeUpdateDialog() {
        updateManager.minimizeDialog()
    }

    fun showUpdateDialog() {
        updateManager.showDialog()
    }

    fun cancelUpdateDownload() {
        updateManager.cancelDownloadAndDismiss()
    }

    fun clearSnackbar() {
        localState.update { it.copy(snackbarMessage = null) }
    }

    private fun enqueueImmediateSyncWhenConnected() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(getApplication()).enqueueUniqueWork(
            "CocoaShieldImmediateSync",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private data class DbSnapshot(
        val total: Int,
        val diseased: Int,
        val healthy: Int,
        val recent: List<DiagnosisEntity>,
        val all: List<DiagnosisEntity>
    )
}

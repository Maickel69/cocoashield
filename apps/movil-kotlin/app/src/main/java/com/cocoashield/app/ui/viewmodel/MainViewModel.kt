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
    private val repository = DiagnosisRepository(database.diagnosisDao())
    private val updateManager = AppUpdateManager(application)
    private val userPreferences = UserPreferences(application)

    private val connectivityManager = application.getSystemService(ConnectivityManager::class.java)
    private val localState = MutableStateFlow(LocalViewState())

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            localState.update { it.copy(isOnline = true) }
            viewModelScope.launch {
                repository.syncPendingCases()
            }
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

    fun simulateFieldDiagnosis(diseaseType: String) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val profile = userPreferences.profile.value
            val coords = LocationHelper.getBestLastKnownLocation(context)

            val entity = when (diseaseType) {
                "Monilia" -> DiagnosisEntity(
                    disease = "Monilia",
                    scientificName = "Moniliophthora roreri",
                    certainty = 93,
                    severity = "Crítica",
                    photoPath = "sample_monilia",
                    latitude = coords.latitude,
                    longitude = coords.longitude,
                    farmerName = profile.farmerName,
                    farmName = profile.farmName,
                    treatment = "Retira la mazorca enferma de inmediato. Cúbrela con hojarasca en el suelo para evitar dispersión.",
                    isSynced = false
                )
                "Mazorca Negra" -> DiagnosisEntity(
                    disease = "Mazorca Negra",
                    scientificName = "Phytophthora spp.",
                    certainty = 89,
                    severity = "Alta",
                    photoPath = "sample_black_pod",
                    latitude = coords.latitude,
                    longitude = coords.longitude,
                    farmerName = profile.farmerName,
                    farmName = profile.farmName,
                    treatment = "Poda ramas bajas para drenar humedad. Retira y entierra las mazorcas con podredumbre.",
                    isSynced = false
                )
                "Escoba de Bruja" -> DiagnosisEntity(
                    disease = "Escoba de Bruja",
                    scientificName = "Moniliophthora perniciosa",
                    certainty = 87,
                    severity = "Alta",
                    photoPath = "sample_witches_broom",
                    latitude = coords.latitude,
                    longitude = coords.longitude,
                    farmerName = profile.farmerName,
                    farmName = profile.farmName,
                    treatment = "Corta la rama afectada 30 cm por debajo de la zona enferma y desinfecta herramientas con alcohol al 70%.",
                    isSynced = false
                )
                else -> DiagnosisEntity(
                    disease = "Sano",
                    scientificName = "Theobroma cacao (Saludable)",
                    certainty = 98,
                    severity = "Ninguna",
                    photoPath = "sample_healthy",
                    latitude = coords.latitude,
                    longitude = coords.longitude,
                    farmerName = profile.farmerName,
                    farmName = profile.farmName,
                    treatment = "Lote vigoroso. Mantener labores culturales y deshierbe preventivo.",
                    isSynced = false
                )
            }

            repository.insertDiagnosis(entity)
            if (localState.value.isOnline) {
                repository.syncPendingCases()
            } else {
                enqueueImmediateSyncWhenConnected()
            }
            localState.update {
                it.copy(snackbarMessage = "Muestra registrada: ${entity.disease} guardada localmente")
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
            viewModelScope.launch {
                repository.syncPendingCases()
            }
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

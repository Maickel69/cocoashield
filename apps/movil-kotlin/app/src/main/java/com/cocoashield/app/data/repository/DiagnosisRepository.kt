package com.cocoashield.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.cocoashield.app.classifier.LocalBotanicalClassifier
import com.cocoashield.app.data.local.DiagnosisDao
import com.cocoashield.app.data.local.DiagnosisEntity
import com.cocoashield.app.data.remote.CocoaShieldApi
import com.cocoashield.app.data.remote.PredictRequest
import com.cocoashield.app.data.remote.SyncCasePayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.roundToInt

data class AnalysisOutcome(
    val entity: DiagnosisEntity,
    val usedCloudAi: Boolean,
    val rejectedNotCocoa: Boolean = false
)

class DiagnosisRepository(
    private val dao: DiagnosisDao,
    private val api: CocoaShieldApi = CocoaShieldApi.create(),
    context: Context? = null
) {
    private val pendingDeletePrefs = context?.applicationContext?.getSharedPreferences("cocoashield_pending_deletes", Context.MODE_PRIVATE)
    val allDiagnoses: Flow<List<DiagnosisEntity>> = dao.getAll()
    val recentDiagnoses: Flow<List<DiagnosisEntity>> = dao.getRecent(10)
    val totalCount: Flow<Int> = dao.getTotalCount()
    val diseasedCount: Flow<Int> = dao.getDiseasedCount()
    val healthyCount: Flow<Int> = dao.getHealthyCount()

    suspend fun insertDiagnosis(diagnosis: DiagnosisEntity) {
        dao.insert(diagnosis)
    }

    suspend fun deleteDiagnosis(diagnosis: DiagnosisEntity) = withContext(Dispatchers.IO) {
        dao.delete(diagnosis)
        if (diagnosis.photoPath.startsWith("/")) {
            runCatching { File(diagnosis.photoPath).delete() }
        }
        try {
            val response = api.deleteCase(diagnosis.id)
            if (!response.isSuccessful && response.code() != 404) {
                addPendingDelete(diagnosis.id)
            } else {
                removePendingDelete(diagnosis.id)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Delete queued offline for ${diagnosis.id}: ${e.message}")
            addPendingDelete(diagnosis.id)
        }
    }

    private fun getPendingDeletes(): Set<String> {
        return pendingDeletePrefs?.getStringSet(KEY_PENDING_DELETES, emptySet())?.toSet() ?: emptySet()
    }

    private fun addPendingDelete(id: String) {
        val current = getPendingDeletes().toMutableSet()
        current.add(id)
        pendingDeletePrefs?.edit()?.putStringSet(KEY_PENDING_DELETES, current)?.apply()
    }

    private fun removePendingDelete(id: String) {
        val current = getPendingDeletes().toMutableSet()
        if (current.remove(id)) {
            pendingDeletePrefs?.edit()?.putStringSet(KEY_PENDING_DELETES, current)?.apply()
        }
    }

    suspend fun flushPendingDeletes() = withContext(Dispatchers.IO) {
        for (id in getPendingDeletes()) {
            try {
                val res = api.deleteCase(id)
                if (res.isSuccessful || res.code() == 404) {
                    removePendingDelete(id)
                }
            } catch (_: Exception) {
                // Se reintentará en el próximo sync
            }
        }
    }

    suspend fun getUnsyncedCases(): List<DiagnosisEntity> = dao.getUnsynced()

    suspend fun markAsSynced(id: String) = dao.markSynced(id)

    suspend fun analyzeAndSave(
        bitmap: Bitmap,
        filesDir: File,
        farmerName: String,
        farmName: String,
        region: String,
        latitude: Double,
        longitude: Double,
        isOnline: Boolean
    ): AnalysisOutcome = withContext(Dispatchers.IO) {
        val displayBitmap = scaleForUpload(bitmap, maxDimension = 1024)
        val photoFile = File(filesDir, "diag_${System.currentTimeMillis()}.jpg")
        FileOutputStream(photoFile).use { out ->
            displayBitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }

        val uploadBitmap = scaleForUpload(displayBitmap, maxDimension = 512)
        val jpegBytes = ByteArrayOutputStream().use { baos ->
            uploadBitmap.compress(Bitmap.CompressFormat.JPEG, 72, baos)
            baos.toByteArray()
        }

        val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

        if (isOnline) {
            try {
                val response = api.predict(
                    PredictRequest(
                        image = dataUri,
                        location = farmName,
                        region = region,
                        farmer = farmerName,
                        lat = latitude,
                        lng = longitude
                    )
                )
                val predictedDisease = response.caseData?.diagnosis?.takeIf { it.isNotBlank() }
                if (response.success == true && predictedDisease != null) {
                    val certainty = (response.caseData.confidence ?: 90.0).roundToInt().coerceIn(0, 100)
                    val fallbackDetails = LocalBotanicalClassifier.buildResult(predictedDisease, certainty)
                    val severity = response.details?.severity
                        ?.takeIf { it.isNotBlank() }
                        ?: normalizeSeverity(response.caseData.severity, fallbackDetails.severity)
                    val treatment = response.details?.treatment
                        ?.takeIf { it.isNotBlank() }
                        ?: response.caseData.prescription?.takeIf { it.isNotBlank() }
                        ?: fallbackDetails.treatment
                    val scientificName = response.details?.scientificName
                        ?.takeIf { it.isNotBlank() }
                        ?: fallbackDetails.scientificName

                    if (predictedDisease == "No es cacao") {
                        photoFile.delete()
                        val rejectedEntity = DiagnosisEntity(
                            id = UUID.randomUUID().toString(),
                            disease = predictedDisease,
                            scientificName = scientificName,
                            certainty = certainty,
                            severity = severity,
                            photoPath = "",
                            latitude = latitude,
                            longitude = longitude,
                            farmerName = farmerName,
                            farmName = farmName,
                            treatment = treatment,
                            isSynced = true,
                            createdAt = System.currentTimeMillis()
                        )
                        return@withContext AnalysisOutcome(
                            entity = rejectedEntity,
                            usedCloudAi = true,
                            rejectedNotCocoa = true
                        )
                    }

                    val cloudEntity = DiagnosisEntity(
                        id = response.caseData.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                        disease = predictedDisease,
                        scientificName = scientificName,
                        certainty = certainty,
                        severity = severity,
                        photoPath = photoFile.absolutePath,
                        latitude = latitude,
                        longitude = longitude,
                        farmerName = farmerName,
                        farmName = farmName,
                        treatment = treatment,
                        isSynced = true,
                        createdAt = System.currentTimeMillis()
                    )
                    dao.insert(cloudEntity)
                    return@withContext AnalysisOutcome(entity = cloudEntity, usedCloudAi = true)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Cloud predict failed, falling back to local classifier: ${e.message}")
            }
        }

        val localResult = LocalBotanicalClassifier.analyze(uploadBitmap)
        if (localResult.disease == "No es cacao") {
            photoFile.delete()
            val rejectedEntity = DiagnosisEntity(
                id = UUID.randomUUID().toString(),
                disease = localResult.disease,
                scientificName = localResult.scientificName,
                certainty = localResult.certainty,
                severity = localResult.severity,
                photoPath = "",
                latitude = latitude,
                longitude = longitude,
                farmerName = farmerName,
                farmName = farmName,
                treatment = localResult.treatment,
                isSynced = false,
                createdAt = System.currentTimeMillis()
            )
            return@withContext AnalysisOutcome(
                entity = rejectedEntity,
                usedCloudAi = false,
                rejectedNotCocoa = true
            )
        }

        val localEntity = DiagnosisEntity(
            id = UUID.randomUUID().toString(),
            disease = localResult.disease,
            scientificName = localResult.scientificName,
            certainty = localResult.certainty,
            severity = localResult.severity,
            photoPath = photoFile.absolutePath,
            latitude = latitude,
            longitude = longitude,
            farmerName = farmerName,
            farmName = farmName,
            treatment = localResult.treatment,
            isSynced = false,
            createdAt = System.currentTimeMillis()
        )
        dao.insert(localEntity)
        AnalysisOutcome(entity = localEntity, usedCloudAi = false)
    }

    suspend fun syncPendingCases(): Int = withContext(Dispatchers.IO) {
        flushPendingDeletes()
        val pending = dao.getUnsynced()
        var syncedCount = 0

        for (item in pending) {
            try {
                val encodedImage = encodePhotoForSync(item.photoPath)
                val payload = SyncCasePayload(
                    id = item.id,
                    disease = item.disease,
                    diagnosis = item.disease,
                    certainty = item.certainty,
                    confidence = item.certainty,
                    severity = item.severity,
                    location = item.farmName,
                    farmer = item.farmerName,
                    lat = item.latitude,
                    lng = item.longitude,
                    treatment = item.treatment,
                    prescription = item.treatment,
                    image = encodedImage,
                    photo = encodedImage
                )
                val response = api.createCase(payload)
                if (response.isSuccessful || response.code() == 409) {
                    dao.markSynced(item.id)
                    syncedCount++
                } else {
                    Log.e(TAG, "Sync error ${response.code()}: ${response.errorBody()?.string()}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Sync failed for ${item.id}: ${e.message}")
            }
        }
        syncedCount
    }

    suspend fun fetchRemoteCases(): Boolean = withContext(Dispatchers.IO) {
        return@withContext try {
            flushPendingDeletes()
            val remoteCases = api.getCases()
            val pendingDeletes = getPendingDeletes()
            val validRemote = remoteCases.filter { it.id == null || it.id !in pendingDeletes }
            if (validRemote.isNotEmpty()) {
                val existingLocal = dao.getAllOnce().associateBy { it.id }
                val remoteIds = validRemote.mapNotNull { it.id }.toSet()
                // Eliminar localmente casos que ya fueron borrados en el servidor (solo los que ya estaban sincronizados)
                existingLocal.values
                    .filter { it.isSynced && it.id !in remoteIds }
                    .forEach { localDeleted ->
                        dao.delete(localDeleted)
                        if (localDeleted.photoPath.startsWith("/")) {
                            runCatching { File(localDeleted.photoPath).delete() }
                        }
                    }

                val entities = validRemote.map { r ->
                    val id = r.id ?: UUID.randomUUID().toString()
                    val existing = existingLocal[id]
                    val diseaseName = r.diagnosis ?: r.disease ?: "Monilia"
                    val certaintyVal = (r.confidence ?: r.certainty ?: 85.0).roundToInt().coerceIn(0, 100)
                    val sev = r.severity ?: if (diseaseName == "Sano") "Ninguna" else "Media"
                    val localPhoto = existing?.photoPath?.takeIf { it.startsWith("/") && File(it).exists() }

                    DiagnosisEntity(
                        id = id,
                        disease = diseaseName,
                        scientificName = when (diseaseName) {
                            "Monilia" -> "Moniliophthora roreri"
                            "Mazorca Negra" -> "Phytophthora spp."
                            "Escoba de Bruja" -> "Moniliophthora perniciosa"
                            "No es cacao" -> "Imagen fuera de dominio botánico"
                            else -> "Theobroma cacao"
                        },
                        certainty = certaintyVal,
                        severity = sev,
                        photoPath = localPhoto ?: (r.image ?: ""),
                        latitude = r.lat ?: -1.0234,
                        longitude = r.lng ?: -77.5432,
                        farmerName = r.farmer ?: "Técnico Agrónomo",
                        farmName = r.location ?: "Finca Cacaotera",
                        treatment = r.prescription ?: existing?.treatment ?: "",
                        isSynced = true,
                        createdAt = existing?.createdAt ?: parseTimestamp(r.createdAt ?: r.date)
                    )
                }
                dao.insertAll(entities)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Fetch remote cases failed: ${e.message}")
            false
        }
    }

    private fun encodePhotoForSync(photoPath: String): String {
        if (photoPath.startsWith("data:image/") || photoPath.startsWith("http")) {
            return photoPath
        }
        val file = File(photoPath)
        if (!file.exists() || !file.isFile) {
            return photoPath
        }
        return runCatching {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return photoPath
            val scaled = scaleForUpload(bitmap, maxDimension = 800)
            val bytes = ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
                out.toByteArray()
            }
            "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrDefault(photoPath)
    }

    private fun scaleForUpload(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDimension && height <= maxDimension) return bitmap
        val ratio = minOf(maxDimension.toFloat() / width, maxDimension.toFloat() / height)
        val targetW = (width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun normalizeSeverity(raw: String?, fallback: String): String {
        return when (raw?.lowercase(Locale.getDefault())) {
            "alta", "high" -> "Alta"
            "critica", "crítica", "critical" -> "Crítica"
            "media", "medium" -> "Media"
            "ninguna", "none" -> "Ninguna"
            else -> fallback
        }
    }

    private fun parseTimestamp(raw: String?): Long {
        if (raw.isNullOrBlank()) return System.currentTimeMillis()
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd"
        )
        for (pattern in formats) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.parse(raw)?.time?.let { return it }
            }
        }
        return System.currentTimeMillis()
    }

    companion object {
        private const val TAG = "DiagnosisRepo"
        private const val KEY_PENDING_DELETES = "pending_delete_ids"
    }
}

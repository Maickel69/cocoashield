package com.cocoashield.app.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.cocoashield.app.BuildConfig
import com.cocoashield.app.data.remote.AppVersionInfo
import com.cocoashield.app.data.remote.UpdateApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class UpdateUiState(
    val versionInfo: AppVersionInfo? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val isReadyToInstall: Boolean = false,
    val isDialogVisible: Boolean = false
)

class AppUpdateManager(
    private val context: Context,
    private val api: UpdateApi = UpdateApi.create()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null
    private var downloadedApkFile: File? = null

    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()
    private var lastCheckTimeMs: Long = 0L

    suspend fun checkForUpdates(
        autoDownloadInBackground: Boolean = true,
        force: Boolean = false
    ): AppVersionInfo? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && lastCheckTimeMs > 0L && now - lastCheckTimeMs < 30_000L) {
            return@withContext _state.value.versionInfo
        }

        try {
            val remote = fetchLatestVersionReliable() ?: return@withContext null
            lastCheckTimeMs = now
            val currentCode = BuildConfig.VERSION_CODE
            if (remote.versionCode > currentCode && remote.apkUrl.isNotBlank()) {
                val cachedApk = File(File(context.cacheDir, "updates"), "cocoashield-v${remote.versionName}.apk")
                if (cachedApk.exists() && cachedApk.length() > 1_000_000L) {
                    downloadedApkFile = cachedApk
                    _state.update {
                        UpdateUiState(
                            versionInfo = remote,
                            isDownloading = false,
                            downloadProgress = 1f,
                            downloadedBytes = cachedApk.length(),
                            totalBytes = cachedApk.length(),
                            isReadyToInstall = true,
                            isDialogVisible = true
                        )
                    }
                    return@withContext remote
                }

                _state.update {
                    UpdateUiState(
                        versionInfo = remote,
                        isDownloading = false,
                        downloadProgress = 0f,
                        isReadyToInstall = false,
                        isDialogVisible = true
                    )
                }

                if (autoDownloadInBackground) {
                    startBackgroundDownload(remote)
                }
                remote
            } else {
                _state.value = UpdateUiState()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchLatestVersionReliable(): AppVersionInfo? {
        val candidates = mutableListOf<AppVersionInfo>()

        runCatching {
            val releaseInfo = api.checkLatestVersion(System.currentTimeMillis())
            if (releaseInfo.apkUrl.isNotBlank()) candidates.add(releaseInfo)
        }

        runCatching {
            val release = api.getLatestRelease(System.currentTimeMillis())
            val versionName = release.tagName.removePrefix("v").trim()
            val apkAsset = release.assets.firstOrNull { it.name.endsWith(".apk") }
            if (versionName.isNotBlank() && apkAsset != null && apkAsset.browserDownloadUrl.isNotBlank()) {
                val parsedCode = parseVersionNameToFallbackCode(versionName)
                candidates.add(
                    AppVersionInfo(
                        versionCode = parsedCode,
                        versionName = versionName,
                        apkUrl = apkAsset.browserDownloadUrl,
                        releaseNotes = release.body,
                        publishedAt = release.publishedAt
                    )
                )
            }
        }

        return candidates.maxByOrNull { it.versionCode }
    }

    private fun parseVersionNameToFallbackCode(versionName: String): Int {
        // Solo respaldo si version.json falló; ej. 1.2.5 -> asegura > BuildConfig.VERSION_CODE si es versión mayor
        val parts = versionName.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size < 3) return 0
        val currentParts = BuildConfig.VERSION_NAME.split(".").mapNotNull { it.toIntOrNull() }
        if (currentParts.size < 3) return BuildConfig.VERSION_CODE + 1
        val isNewer = (parts[0] > currentParts[0]) ||
            (parts[0] == currentParts[0] && parts[1] > currentParts[1]) ||
            (parts[0] == currentParts[0] && parts[1] == currentParts[1] && parts[2] > currentParts[2])
        return if (isNewer) BuildConfig.VERSION_CODE + 1 else BuildConfig.VERSION_CODE
    }

    fun startBackgroundDownload(versionInfo: AppVersionInfo) {
        if (_state.value.isDownloading) return
        val existing = downloadedApkFile
        if (_state.value.isReadyToInstall && existing != null && existing.exists()) {
            installApk(existing)
            return
        }

        downloadJob?.cancel()
        downloadJob = scope.launch {
            downloadApkInternal(versionInfo)
        }
    }

    private suspend fun downloadApkInternal(versionInfo: AppVersionInfo) {
        try {
            _state.update {
                it.copy(
                    versionInfo = versionInfo,
                    isDownloading = true,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = 0L,
                    isReadyToInstall = false
                )
            }

            val client = OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .build()

            val request = Request.Builder().url(versionInfo.apkUrl).build()
            val response = client.newCall(request).execute()

            if (!response.isSuccessful) {
                _state.update { it.copy(isDownloading = false) }
                return
            }

            val body = response.body ?: run {
                _state.update { it.copy(isDownloading = false) }
                return
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val tempFile = File(updatesDir, "cocoashield-v${versionInfo.versionName}.apk.tmp")
            val finalFile = File(updatesDir, "cocoashield-v${versionInfo.versionName}.apk")

            val totalBytes = body.contentLength().coerceAtLeast(0L)
            var bytesReadTotal = 0L

            body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var bytesRead: Int
                    var lastEmitTime = 0L
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        bytesReadTotal += bytesRead
                        val now = System.currentTimeMillis()
                        if (now - lastEmitTime >= 120L || (totalBytes > 0 && bytesReadTotal >= totalBytes)) {
                            lastEmitTime = now
                            val progress = if (totalBytes > 0) {
                                (bytesReadTotal.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            _state.update {
                                it.copy(
                                    downloadProgress = progress,
                                    downloadedBytes = bytesReadTotal,
                                    totalBytes = totalBytes
                                )
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (finalFile.exists()) finalFile.delete()
            tempFile.renameTo(finalFile)
            downloadedApkFile = finalFile

            val finalSize = finalFile.length()
            _state.update {
                it.copy(
                    isDownloading = false,
                    downloadProgress = 1f,
                    downloadedBytes = finalSize,
                    totalBytes = if (totalBytes > 0) totalBytes else finalSize,
                    isReadyToInstall = true
                )
            }

            withContext(Dispatchers.Main) {
                installApk(finalFile)
            }
        } catch (_: CancellationException) {
            _state.update { it.copy(isDownloading = false, downloadProgress = 0f) }
        } catch (_: Exception) {
            _state.update { it.copy(isDownloading = false) }
        }
    }

    fun installReadyApk() {
        val file = downloadedApkFile ?: return
        if (file.exists()) {
            installApk(file)
        }
    }

    private fun installApk(file: File) {
        if (!file.exists()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(settingsIntent)
            return
        }

        val apkUri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    fun minimizeDialog() {
        _state.update { it.copy(isDialogVisible = false) }
    }

    fun showDialog() {
        _state.update { it.copy(isDialogVisible = true) }
    }

    fun cancelDownloadAndDismiss() {
        downloadJob?.cancel()
        _state.update {
            it.copy(
                isDownloading = false,
                isDialogVisible = false
            )
        }
    }
}

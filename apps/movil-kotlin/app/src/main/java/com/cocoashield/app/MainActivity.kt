package com.cocoashield.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.cocoashield.app.data.local.DiagnosisEntity
import com.cocoashield.app.ui.screens.MainScreen
import com.cocoashield.app.ui.theme.AmberWarning
import com.cocoashield.app.ui.theme.CardNavy
import com.cocoashield.app.ui.theme.CocoaShieldTheme
import com.cocoashield.app.ui.theme.DangerRed
import com.cocoashield.app.ui.theme.DeepNavy
import com.cocoashield.app.ui.theme.EmeraldPrimary
import com.cocoashield.app.ui.theme.HealthyGreen
import com.cocoashield.app.ui.theme.TextGray
import com.cocoashield.app.ui.theme.TextWhite
import com.cocoashield.app.ui.viewmodel.MainViewModel
import com.cocoashield.app.utils.LocationHelper
import java.io.File
import java.util.Locale
import kotlin.math.max

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val showScanSourceDialog = mutableStateOf(false)
    private var pendingCameraFile: File? = null
    private var pendingCameraUri: Uri? = null

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { decodeUriToBitmap(it)?.let(viewModel::processScannedBitmap) }
    }

    private val takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists()) {
            decodeFileToBitmap(file)?.let(viewModel::processScannedBitmap)
        }
        file?.delete()
        pendingCameraFile = null
        pendingCameraUri = null
    }

    private val requestCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchHighResCamera()
        } else {
            Toast.makeText(
                this,
                "Se requiere permiso de cámara para escanear frutos en campo",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val requestLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        // LocationHelper leerá automáticamente el permiso si fue concedido
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        requestLocationPermissionIfNeeded()

        setContent {
            val uiState by viewModel.uiState.collectAsState()

            CocoaShieldTheme {
                MainScreen(
                    uiState = uiState,
                    onStartScan = { showScanSourceDialog.value = true },
                    onSyncNow = viewModel::triggerManualSync,
                    onRefresh = viewModel::refreshAll,
                    onDeleteDiagnosis = viewModel::deleteDiagnosis,
                    onShareDiagnosis = ::shareDiagnosis,
                    onUpdateProfile = viewModel::updateProfile,
                    onUpdateClick = viewModel::triggerAppUpdate,
                    onMinimizeUpdate = viewModel::minimizeUpdateDialog,
                    onCancelUpdate = viewModel::cancelUpdateDownload,
                    onExpandUpdate = viewModel::showUpdateDialog,
                    onCheckUpdateManual = { viewModel.checkForAppUpdates(isManual = true) },
                    onSnackbarShown = viewModel::clearSnackbar
                )

                if (showScanSourceDialog.value) {
                    ScanSourceDialog(
                        onDismiss = { showScanSourceDialog.value = false },
                        onCamera = {
                            showScanSourceDialog.value = false
                            ensureCameraAndLaunch()
                        },
                        onGallery = {
                            showScanSourceDialog.value = false
                            pickImageLauncher.launch("image/*")
                        },
                        onSimulate = { diseaseType ->
                            showScanSourceDialog.value = false
                            viewModel.simulateFieldDiagnosis(diseaseType)
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    private fun shareDiagnosis(diagnosis: DiagnosisEntity) {
        val reportText = buildString {
            appendLine("🍫 *Reporte Fitosanitario CocoaShield AI*")
            appendLine("• Diagnóstico: ${diagnosis.disease} (${diagnosis.certainty}%)")
            appendLine("• Patógeno: ${diagnosis.scientificName}")
            appendLine("• Severidad: ${diagnosis.severity}")
            appendLine("• Finca: ${diagnosis.farmName}")
            appendLine("• Técnico: ${diagnosis.farmerName}")
            appendLine("• GPS: ${String.format(Locale.US, "%.4f, %.4f", diagnosis.latitude, diagnosis.longitude)}")
            if (diagnosis.treatment.isNotBlank()) {
                appendLine()
                appendLine("📋 Protocolo recomendado:")
                appendLine(diagnosis.treatment)
            }
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, reportText)
            val photoFile = File(diagnosis.photoPath)
            if (diagnosis.photoPath.startsWith("/") && photoFile.exists()) {
                val uri = FileProvider.getUriForFile(this@MainActivity, "${packageName}.fileprovider", photoFile)
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                type = "text/plain"
            }
        }
        startActivity(Intent.createChooser(shareIntent, "Compartir reporte fitosanitario"))
    }

    private fun requestLocationPermissionIfNeeded() {
        if (!LocationHelper.hasLocationPermission(this)) {
            requestLocationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun ensureCameraAndLaunch() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            launchHighResCamera()
        } else {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchHighResCamera() {
        val tempFile = File.createTempFile("capture_", ".jpg", cacheDir)
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", tempFile)
        pendingCameraFile = tempFile
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun decodeUriToBitmap(uri: Uri): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 1280, 1280)
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }

    private fun decodeFileToBitmap(file: File): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 1280, 1280)
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return max(1, inSampleSize)
    }
}

@Composable
fun ScanSourceDialog(
    onDismiss: () -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onSimulate: (String) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CardNavy,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Nuevo Escaneo",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextWhite
                )

                Button(
                    onClick = onCamera,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = DeepNavy, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Cámara de Campo", color = DeepNavy, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onGallery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = TextWhite, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Elegir de Galería", color = TextWhite)
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Simular muestra de prueba:",
                    fontSize = 12.sp,
                    color = TextGray
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onSimulate("Monilia") },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = AmberWarning),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(text = "Monilia", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = DeepNavy)
                    }

                    Button(
                        onClick = { onSimulate("Mazorca Negra") },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(text = "M. Negra", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextWhite)
                    }

                    Button(
                        onClick = { onSimulate("Sano") },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = HealthyGreen),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(text = "Sano", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = DeepNavy)
                    }
                }
            }
        }
    }
}

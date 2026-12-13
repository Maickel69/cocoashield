package com.cocoashield.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cocoashield.app.data.local.DiagnosisEntity
import com.cocoashield.app.ui.components.AutoUpdateBanner
import com.cocoashield.app.ui.components.DiagnosisPhoto
import com.cocoashield.app.ui.components.ExecutiveHeader
import com.cocoashield.app.ui.components.HistoryCarousel
import com.cocoashield.app.ui.components.KpiStatsRow
import com.cocoashield.app.ui.components.ScannerCard
import com.cocoashield.app.ui.theme.AmberWarning
import com.cocoashield.app.ui.theme.BlueAccent
import com.cocoashield.app.ui.theme.BorderNavy
import com.cocoashield.app.ui.theme.CardNavy
import com.cocoashield.app.ui.theme.DangerRed
import com.cocoashield.app.ui.theme.DarkNavy
import com.cocoashield.app.ui.theme.DeepNavy
import com.cocoashield.app.ui.theme.EmeraldPrimary
import com.cocoashield.app.ui.theme.TextGray
import com.cocoashield.app.ui.theme.TextMuted
import com.cocoashield.app.ui.theme.TextWhite
import com.cocoashield.app.ui.theme.VioletPurple
import com.cocoashield.app.ui.viewmodel.MainUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppTab {
    HOME, HISTORY, ACCOUNT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    uiState: MainUiState,
    onStartScan: () -> Unit,
    onSyncNow: () -> Unit,
    onRefresh: () -> Unit,
    onDeleteDiagnosis: (DiagnosisEntity) -> Unit,
    onShareDiagnosis: (DiagnosisEntity) -> Unit,
    onUpdateProfile: (String, String, String) -> Unit,
    onUpdateClick: () -> Unit,
    onMinimizeUpdate: () -> Unit,
    onCancelUpdate: () -> Unit,
    onExpandUpdate: () -> Unit,
    onCheckUpdateManual: () -> Unit,
    onSnackbarShown: () -> Unit,
    modifier: Modifier = Modifier
) {
    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var selectedDiagnosis by remember { mutableStateOf<DiagnosisEntity?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onSnackbarShown()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(DarkNavy)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = DarkNavy,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 78.dp)
            )
        },
        bottomBar = {
            Column {
                AutoUpdateBanner(
                    updateState = uiState.updateState,
                    onInstallClick = onUpdateClick,
                    onMinimizeClick = onMinimizeUpdate,
                    onCancelClick = onCancelUpdate,
                    onExpandClick = onExpandUpdate,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                FloatingBottomNav(
                    currentTab = currentTab,
                    onTabSelected = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentTab = it
                    },
                    onCenterScanClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onStartScan()
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                ExecutiveHeader(
                    farmerName = uiState.farmerName,
                    farmName = uiState.farmName,
                    isOnline = uiState.isOnline
                )

                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(120))
                    },
                    label = "tabTransition"
                ) { tab ->
                    when (tab) {
                        AppTab.HOME -> {
                            PullToRefreshBox(
                                isRefreshing = uiState.isRefreshing,
                                onRefresh = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onRefresh()
                                },
                                modifier = Modifier.fillMaxSize()
                            ) {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    contentPadding = PaddingValues(bottom = 20.dp)
                                ) {
                                    item {
                                        KpiStatsRow(
                                            totalScans = uiState.totalScans,
                                            diseasedScans = uiState.diseasedScans,
                                            healthyScans = uiState.healthyScans
                                        )
                                    }

                                    item {
                                        ScannerCard(
                                            onScanClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onStartScan()
                                            }
                                        )
                                    }

                                    item {
                                        HistoryCarousel(
                                            diagnoses = uiState.recentDiagnoses,
                                            onItemClick = { selectedDiagnosis = it },
                                            onSeeAllClick = { currentTab = AppTab.HISTORY }
                                        )
                                    }
                                }
                            }
                        }

                        AppTab.HISTORY -> {
                            PullToRefreshBox(
                                isRefreshing = uiState.isRefreshing,
                                onRefresh = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onRefresh()
                                },
                                modifier = Modifier.fillMaxSize()
                            ) {
                                HistoryTabScreen(
                                    diagnoses = uiState.allDiagnoses,
                                    isSyncing = uiState.isSyncing,
                                    onSyncNow = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSyncNow()
                                    },
                                    onDeleteDiagnosis = onDeleteDiagnosis,
                                    onItemClick = { selectedDiagnosis = it }
                                )
                            }
                        }

                        AppTab.ACCOUNT -> {
                            AccountTabScreen(
                                farmerName = uiState.farmerName,
                                farmName = uiState.farmName,
                                region = uiState.region,
                                totalLocalRecords = uiState.allDiagnoses.size,
                                onSaveProfile = onUpdateProfile,
                                onCheckUpdate = onCheckUpdateManual
                            )
                        }
                    }
                }
            }

            if (uiState.isAnalyzing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = CardNavy),
                        border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(BorderNavy))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = EmeraldPrimary)
                            Text(
                                text = if (uiState.isOnline) {
                                    "Analizando con Gemini Vision..."
                                } else {
                                    "Analizando en modo offline..."
                                },
                                color = TextWhite,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }

    DiagnosisDetailDialog(
        diagnosis = selectedDiagnosis,
        onShare = onShareDiagnosis,
        onDismiss = { selectedDiagnosis = null }
    )
}

@Composable
private fun HistoryTabScreen(
    diagnoses: List<DiagnosisEntity>,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onDeleteDiagnosis: (DiagnosisEntity) -> Unit,
    onItemClick: (DiagnosisEntity) -> Unit
) {
    val unsyncedCount = diagnoses.count { !it.isSynced }
    val filters = listOf("Todos", "Monilia", "Mazorca Negra", "Escoba de Bruja", "Sano", "No es cacao")
    var selectedFilter by remember { mutableStateOf("Todos") }
    var searchQuery by remember { mutableStateOf("") }

    val filteredDiagnoses = remember(diagnoses, selectedFilter, searchQuery) {
        diagnoses.filter { item ->
            val matchesFilter = selectedFilter == "Todos" || item.disease == selectedFilter
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                item.disease.contains(q, ignoreCase = true) ||
                item.scientificName.contains(q, ignoreCase = true) ||
                item.farmName.contains(q, ignoreCase = true) ||
                item.farmerName.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Historial en SQLite Local",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextWhite
                )
                Text(
                    text = "$unsyncedCount diagnósticos pendientes de sincronizar",
                    fontSize = 11.sp,
                    color = if (unsyncedCount > 0) AmberWarning else TextGray
                )
            }

            if (unsyncedCount > 0) {
                Button(
                    onClick = onSyncNow,
                    enabled = !isSyncing,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = DeepNavy
                        )
                    } else {
                        Text(
                            text = "Sincronizar",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepNavy
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Buscar por enfermedad, finca o técnico...", fontSize = 13.sp, color = TextMuted) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TextGray) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Limpiar", tint = TextGray)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextWhite,
                unfocusedTextColor = TextWhite,
                focusedBorderColor = EmeraldPrimary,
                unfocusedBorderColor = BorderNavy,
                focusedContainerColor = CardNavy,
                unfocusedContainerColor = CardNavy
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.forEach { filter ->
                val selected = selectedFilter == filter
                FilterChip(
                    selected = selected,
                    onClick = { selectedFilter = filter },
                    label = {
                        Text(
                            text = filter,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldPrimary.copy(alpha = 0.22f),
                        selectedLabelColor = EmeraldPrimary,
                        containerColor = CardNavy,
                        labelColor = TextGray
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (filteredDiagnoses.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(40.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No hay registros para tu búsqueda.",
                    color = TextGray,
                    fontSize = 13.sp
                )
            }
        } else {
            val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(filteredDiagnoses, key = { it.id }) { item ->
                    val diseaseColor = when (item.disease) {
                        "Monilia" -> AmberWarning
                        "Mazorca Negra" -> DangerRed
                        "Escoba de Bruja" -> VioletPurple
                        "No es cacao" -> TextGray
                        else -> EmeraldPrimary
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onItemClick(item) },
                        shape = RoundedCornerShape(16.dp),
                        color = CardNavy
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DiagnosisPhoto(
                                photoPath = item.photoPath,
                                contentDescription = "Foto de ${item.disease}",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = item.disease,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextWhite
                                )
                                Text(
                                    text = item.scientificName,
                                    fontSize = 11.sp,
                                    color = TextGray
                                )
                                Text(
                                    text = "${dateFormat.format(Date(item.createdAt))} • ${item.farmName}",
                                    fontSize = 10.sp,
                                    color = TextMuted
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(diseaseColor.copy(alpha = 0.16f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "${item.certainty}%",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = diseaseColor
                                        )
                                    }
                                    Icon(
                                        imageVector = if (item.isSynced) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                                        contentDescription = if (item.isSynced) "Nube" else "Local",
                                        tint = if (item.isSynced) EmeraldPrimary else AmberWarning,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                IconButton(onClick = { onDeleteDiagnosis(item) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Eliminar diagnóstico",
                                        tint = TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountTabScreen(
    farmerName: String,
    farmName: String,
    region: String,
    totalLocalRecords: Int,
    onSaveProfile: (String, String, String) -> Unit,
    onCheckUpdate: () -> Unit
) {
    var editFarmer by remember(farmerName) { mutableStateOf(farmerName) }
    var editFarm by remember(farmName) { mutableStateOf(farmName) }
    var editRegion by remember(region) { mutableStateOf(region) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TextWhite,
        unfocusedTextColor = TextWhite,
        focusedBorderColor = EmeraldPrimary,
        unfocusedBorderColor = BorderNavy,
        focusedLabelColor = EmeraldPrimary,
        unfocusedLabelColor = TextGray
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Configuración y Dispositivo",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = TextWhite
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CardNavy)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Perfil del Técnico / Finca",
                    color = TextWhite,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )

                OutlinedTextField(
                    value = editFarmer,
                    onValueChange = { editFarmer = it },
                    label = { Text("Nombre del Técnico") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = editFarm,
                    onValueChange = { editFarm = it },
                    label = { Text("Finca / Lote Asignado") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = editRegion,
                    onValueChange = { editRegion = it },
                    label = { Text("Provincia / Región") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onSaveProfile(editFarmer, editFarm, editRegion) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, tint = DeepNavy)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Guardar Perfil",
                        color = DeepNavy,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CardNavy)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Base de Datos: Room SQLite ($totalLocalRecords registros persistidos)",
                    color = EmeraldPrimary,
                    fontSize = 12.sp
                )
                Text(
                    text = "Motor de IA: Híbrido (Gemini Vision Cloud + Clasificador Botánico HSV Offline)",
                    color = TextGray,
                    fontSize = 12.sp
                )
            }
        }

        Button(
            onClick = onCheckUpdate,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = BlueAccent),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = TextWhite)
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Buscar Actualizaciones del Sistema", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun FloatingBottomNav(
    currentTab: AppTab,
    onTabSelected: (AppTab) -> Unit,
    onCenterScanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = DeepNavy
    ) {
        Column {
            HorizontalDivider(color = BorderNavy.copy(alpha = 0.55f), thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavItem(
                    icon = Icons.Rounded.Home,
                    label = "Inicio",
                    isSelected = currentTab == AppTab.HOME,
                    onClick = { onTabSelected(AppTab.HOME) }
                )

                Surface(
                    modifier = Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onCenterScanClick() },
                    shape = RoundedCornerShape(14.dp),
                    color = EmeraldPrimary
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = "Escanear",
                            tint = DarkNavy,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Escanear",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkNavy
                        )
                    }
                }

                BottomNavItem(
                    icon = Icons.Rounded.History,
                    label = "Historial",
                    isSelected = currentTab == AppTab.HISTORY,
                    onClick = { onTabSelected(AppTab.HISTORY) }
                )

                BottomNavItem(
                    icon = Icons.Rounded.Person,
                    label = "Cuenta",
                    isSelected = currentTab == AppTab.ACCOUNT,
                    onClick = { onTabSelected(AppTab.ACCOUNT) }
                )
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clickable { onClick() }
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isSelected) EmeraldPrimary else TextMuted,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) EmeraldPrimary else TextMuted
        )
    }
}

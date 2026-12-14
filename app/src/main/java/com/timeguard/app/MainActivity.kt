package com.timeguard.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timeguard.app.ui.TimeGuardViewModel
import com.timeguard.app.ui.components.SoundPickerBottomSheet
import com.timeguard.app.ui.screens.AppPickerBottomSheet
import com.timeguard.app.ui.screens.DashboardScreen
import com.timeguard.app.ui.screens.SettingsScreen
import com.timeguard.app.ui.screens.StatisticsScreen
import com.timeguard.app.ui.theme.TimeGuardTheme

class MainActivity : ComponentActivity() {

    private val viewModel: TimeGuardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TimeGuardTheme {
                TimeGuardAppRoot(viewModel = viewModel)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.stopPreviewIfPlaying()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeGuardAppRoot(viewModel: TimeGuardViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showSoundPicker by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissionsAndUsage(granted)
    }

    val audioFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importCustomAudio(uri)
        }
    }

    fun checkNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndUsage(checkNotificationPermission())
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    val openUsageSettings = {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    @SuppressLint("BatteryLife")
    val openBatteryOptimization = {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
        Unit
    }

    val requestNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = "TimeGuard",
                        fontWeight = FontWeight.Bold
                    )
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                    label = { Text("Panel") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                    label = { Text("Estadísticas") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Ajustes") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> DashboardScreen(
                    uiState = uiState,
                    onOpenUsageAccessSettings = openUsageSettings,
                    onRequestNotificationPermission = requestNotifications,
                    onToggleMonitoring = viewModel::setMonitoringEnabled,
                    onToggleSoundEnabled = viewModel::setSoundEnabled,
                    onOpenSoundPicker = { showSoundPicker = true },
                    onTogglePreviewSound = viewModel::togglePreviewSound,
                    onCancelSoundSnooze = { viewModel.cancelActiveSoundAndSnooze(15) },
                    onCancelSoundForActiveAppToday = viewModel::cancelSoundForActiveAppToday,
                    onClearSnooze = viewModel::clearSnooze,
                    onOpenAppPicker = {
                        viewModel.loadInstalledApps()
                        showAppPicker = true
                    },
                    onAdjustLimit = viewModel::adjustLimitBy,
                    onUpdateLimit = viewModel::updateLimitMinutes,
                    onToggleAppEnabled = viewModel::setAppEnabled,
                    onToggleAppMutedToday = viewModel::toggleAppMutedToday,
                    onRemoveApp = viewModel::removeApp
                )
                1 -> StatisticsScreen(uiState = uiState)
                2 -> SettingsScreen(
                    uiState = uiState,
                    onOpenSoundPicker = { showSoundPicker = true },
                    onToggleForceMaxVolume = viewModel::setForceMaxVolume,
                    onToggleRestoreVolume = viewModel::setRestoreVolumeOnStop,
                    onToggleAutoStart = viewModel::setAutoStartOnBoot,
                    onOpenUsageAccess = openUsageSettings,
                    onRequestBatteryOptimization = openBatteryOptimization,
                    onClearTodayCounters = viewModel::clearTodayCounters,
                    onClearHistory = viewModel::clearAllHistory
                )
            }
        }
    }

    if (showAppPicker) {
        AppPickerBottomSheet(
            installedApps = uiState.installedApps,
            monitoredPackages = uiState.monitoredApps.map { it.packageName }.toSet(),
            isLoading = uiState.isLoadingInstalledApps,
            onSelectAppWithLimit = viewModel::addOrUpdateApp,
            onDismiss = { showAppPicker = false }
        )
    }

    if (showSoundPicker) {
        SoundPickerBottomSheet(
            soundConfig = uiState.settings.soundConfig,
            isPreviewPlaying = uiState.isPreviewPlaying,
            onSelectBuiltIn = viewModel::selectBuiltInSound,
            onPickCustomAudio = { audioFileLauncher.launch(arrayOf("audio/*")) },
            onTogglePreview = viewModel::togglePreviewSound,
            onDismiss = {
                viewModel.stopPreviewIfPlaying()
                showSoundPicker = false
            }
        )
    }
}

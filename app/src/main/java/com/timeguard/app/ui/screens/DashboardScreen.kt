package com.timeguard.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.timeguard.app.data.model.MonitoredAppWithUsage
import com.timeguard.app.ui.DashboardUiState
import com.timeguard.app.ui.components.AppIconImage
import com.timeguard.app.ui.components.LimitEditorDialog
import com.timeguard.app.ui.components.formatDuration
import com.timeguard.app.ui.components.formatMinutesShort
import com.timeguard.app.ui.theme.AmberWarning
import com.timeguard.app.ui.theme.CrimsonAlert
import com.timeguard.app.ui.theme.EmeraldSafe

@Composable
fun DashboardScreen(
    uiState: DashboardUiState,
    onOpenUsageAccessSettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onToggleMonitoring: (Boolean) -> Unit,
    onToggleSoundEnabled: (Boolean) -> Unit,
    onOpenSoundPicker: () -> Unit,
    onTogglePreviewSound: () -> Unit,
    onCancelSoundSnooze: () -> Unit,
    onCancelSoundForActiveAppToday: () -> Unit,
    onClearSnooze: () -> Unit,
    onOpenAppPicker: () -> Unit,
    onAdjustLimit: (packageName: String, delta: Int, current: Int) -> Unit,
    onUpdateLimit: (packageName: String, newMinutes: Int) -> Unit,
    onToggleAppEnabled: (packageName: String, enabled: Boolean) -> Unit,
    onToggleAppMutedToday: (packageName: String, muted: Boolean) -> Unit,
    onRemoveApp: (packageName: String) -> Unit
) {
    var editingApp by remember { mutableStateOf<MonitoredAppWithUsage?>(null) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenAppPicker,
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Agregar aplicación")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!uiState.permissions.hasUsageAccess || !uiState.permissions.hasNotifications) {
                item {
                    PermissionsAlertCard(
                        hasUsageAccess = uiState.permissions.hasUsageAccess,
                        hasNotifications = uiState.permissions.hasNotifications,
                        onOpenUsageAccess = onOpenUsageAccessSettings,
                        onRequestNotifications = onRequestNotificationPermission
                    )
                }
            }

            if (uiState.liveState.isPenaltyAudioPlaying) {
                item {
                    ActivePenaltyBanner(
                        appName = uiState.liveState.activePenaltyAppName ?: "Aplicación excedida",
                        onSnooze15Min = onCancelSoundSnooze,
                        onCancelToday = onCancelSoundForActiveAppToday
                    )
                }
            } else if (uiState.isSnoozedNow) {
                item {
                    SnoozeActiveBanner(onResumeSound = onClearSnooze)
                }
            }

            item {
                ServiceOverviewCard(
                    uiState = uiState,
                    onToggleMonitoring = onToggleMonitoring
                )
            }

            item {
                SoundControlDashboardCard(
                    soundName = uiState.settings.soundConfig.activeSoundDisplayName,
                    isSoundEnabled = uiState.settings.soundConfig.isSoundEnabled,
                    isPreviewPlaying = uiState.isPreviewPlaying,
                    isPenaltyPlaying = uiState.liveState.isPenaltyAudioPlaying,
                    onToggleSoundEnabled = onToggleSoundEnabled,
                    onOpenSoundPicker = onOpenSoundPicker,
                    onTogglePreview = onTogglePreviewSound,
                    onCancelSound = onCancelSoundSnooze
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Aplicaciones vigiladas (${uiState.monitoredApps.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = onOpenAppPicker) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Agregar")
                    }
                }
            }

            if (uiState.monitoredApps.isEmpty()) {
                item {
                    EmptyAppsCard(onAddClick = onOpenAppPicker)
                }
            } else {
                items(
                    items = uiState.monitoredApps,
                    key = { it.packageName }
                ) { app ->
                    MonitoredAppDashboardCard(
                        app = app,
                        onAdjustLimit = { delta -> onAdjustLimit(app.packageName, delta, app.dailyLimitMinutes) },
                        onEditLimitClick = { editingApp = app },
                        onToggleEnabled = { enabled -> onToggleAppEnabled(app.packageName, enabled) },
                        onToggleMutedToday = { muted -> onToggleAppMutedToday(app.packageName, muted) },
                        onRemove = { onRemoveApp(app.packageName) }
                    )
                }
            }
        }
    }

    editingApp?.let { target ->
        LimitEditorDialog(
            appName = target.appName,
            initialMinutes = target.dailyLimitMinutes,
            onDismiss = { editingApp = null },
            onConfirm = { newMinutes ->
                onUpdateLimit(target.packageName, newMinutes)
                editingApp = null
            }
        )
    }
}

@Composable
private fun PermissionsAlertCard(
    hasUsageAccess: Boolean,
    hasNotifications: Boolean,
    onOpenUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Permisos requeridos",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Text(
                text = "TimeGuard necesita acceso al historial de uso para medir el tiempo diario localmente sin conexión.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasUsageAccess) {
                    Button(
                        onClick = onOpenUsageAccess,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                    ) {
                        Text("Permitir acceso de uso")
                    }
                }
                if (!hasNotifications) {
                    OutlinedButton(onClick = onRequestNotifications) {
                        Text("Notificaciones")
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivePenaltyBanner(
    appName: String,
    onSnooze15Min: () -> Unit,
    onCancelToday: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CrimsonAlert),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Penalización activa: $appName",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
            Text(
                text = "Cierra $appName o cambia de aplicación para detener la canción, o cancélala desde aquí.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.92f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onSnooze15Min) {
                    Text("Cancelar sonido (15m)")
                }
                OutlinedButton(
                    onClick = onCancelToday,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Text("Silenciar hoy")
                }
            }
        }
    }
}

@Composable
private fun SnoozeActiveBanner(onResumeSound: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = AmberWarning.copy(alpha = 0.18f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.NotificationsOff, contentDescription = null, tint = AmberWarning)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Sonido de penalización silenciado temporalmente",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            TextButton(onClick = onResumeSound) {
                Text("Reactivar")
            }
        }
    }
}

@Composable
private fun ServiceOverviewCard(
    uiState: DashboardUiState,
    onToggleMonitoring: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = if (uiState.settings.monitoringEnabled) EmeraldSafe else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (uiState.settings.monitoringEnabled) "Control activo" else "Control en pausa",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Reinicio automático a medianoche • 100% local",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = uiState.settings.monitoringEnabled,
                    onCheckedChange = onToggleMonitoring
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryMetricTile(
                    label = "Uso hoy",
                    value = formatDuration(uiState.totalUsedMillisToday),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                SummaryMetricTile(
                    label = "Vigiladas",
                    value = uiState.monitoredApps.count { it.isEnabled }.toString(),
                    accent = EmeraldSafe,
                    modifier = Modifier.weight(1f)
                )
                SummaryMetricTile(
                    label = "Excedidas",
                    value = uiState.exceededAppsCount.toString(),
                    accent = if (uiState.exceededAppsCount > 0) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SummaryMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SoundControlDashboardCard(
    soundName: String,
    isSoundEnabled: Boolean,
    isPreviewPlaying: Boolean,
    isPenaltyPlaying: Boolean,
    onToggleSoundEnabled: (Boolean) -> Unit,
    onOpenSoundPicker: () -> Unit,
    onTogglePreview: () -> Unit,
    onCancelSound: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Audio de penalización",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = soundName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Switch(
                    checked = isSoundEnabled,
                    onCheckedChange = onToggleSoundEnabled
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenSoundPicker,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cambiar sonido")
                }

                OutlinedButton(onClick = onTogglePreview) {
                    Icon(
                        imageVector = if (isPreviewPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPreviewPlaying) "Detener" else "Probar")
                }

                if (isPenaltyPlaying) {
                    Button(
                        onClick = onCancelSound,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                    ) {
                        Text("Cancelar")
                    }
                }
            }
        }
    }
}

@Composable
private fun MonitoredAppDashboardCard(
    app: MonitoredAppWithUsage,
    onAdjustLimit: (Int) -> Unit,
    onEditLimitClick: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleMutedToday: (Boolean) -> Unit,
    onRemove: () -> Unit
) {
    val barColor = when {
        !app.isEnabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        app.isExceeded -> CrimsonAlert
        app.progressFraction >= 0.8f -> AmberWarning
        else -> EmeraldSafe
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconImage(packageName = app.packageName, appName = app.appName)
                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = app.appName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (app.isExceeded && app.isEnabled) {
                            AssistChip(
                                onClick = onEditLimitClick,
                                label = { Text("Excedido", style = MaterialTheme.typography.labelSmall) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = CrimsonAlert.copy(alpha = 0.16f),
                                    labelColor = CrimsonAlert
                                ),
                                border = null,
                                modifier = Modifier.height(24.dp)
                            )
                        }
                    }

                    Text(
                        text = "Uso hoy: ${formatDuration(app.usedMillisToday)} / Límite: ${formatMinutesShort(app.dailyLimitMinutes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (app.isExceeded) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Switch(
                    checked = app.isEnabled,
                    onCheckedChange = onToggleEnabled
                )
            }

            LinearProgressIndicator(
                progress = { app.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            // Dashboard quick actions: -5m, +5m, Editar, Mute hoy, Quitar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { onAdjustLimit(-5) },
                        enabled = app.dailyLimitMinutes > 1,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("-5m")
                    }
                    OutlinedButton(
                        onClick = { onAdjustLimit(5) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("+5m")
                    }
                    FilledTonalButton(
                        onClick = onEditLimitClick,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Límite")
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onToggleMutedToday(!app.isMutedToday) }) {
                        Icon(
                            imageVector = if (app.isMutedToday) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (app.isMutedToday) "Reactivar sonido hoy" else "Silenciar sonido hoy",
                            tint = if (app.isMutedToday) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onRemove) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Eliminar aplicación",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAppsCard(onAddClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Aún no hay aplicaciones vigiladas",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Elige aplicaciones como TikTok, Instagram o YouTube y establece su límite diario.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onAddClick) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Seleccionar aplicaciones")
            }
        }
    }
}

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.timeguard.app.data.model.MonitoredAppWithUsage
import com.timeguard.app.ui.DashboardUiState
import com.timeguard.app.ui.components.AppIconImage
import com.timeguard.app.ui.components.formatDuration
import com.timeguard.app.ui.components.formatMinutesShort
import com.timeguard.app.ui.theme.AmberWarning
import com.timeguard.app.ui.theme.CrimsonAlert
import com.timeguard.app.ui.theme.EmeraldSafe

@Composable
fun StatisticsScreen(uiState: DashboardUiState) {
    val sortedToday = remember(uiState.monitoredApps) {
        uiState.monitoredApps.sortedByDescending { it.usedMillisToday }
    }
    val exceededToday = remember(sortedToday) {
        sortedToday.filter { it.isExceeded }
    }
    val groupedHistory = remember(uiState.historyRecords) {
        uiState.historyRecords.groupBy { it.dateKey }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Estadísticas diarias",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Resumen acumulado hoy (${uiState.liveState.currentDateKey})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Superaron el límite hoy (${exceededToday.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (exceededToday.isNotEmpty()) CrimsonAlert else EmeraldSafe
                    )
                    if (exceededToday.isEmpty()) {
                        Text(
                            text = "Ninguna aplicación ha superado su límite diario todavía.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        exceededToday.forEach { app ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AppIconImage(app.packageName, app.appName, size = 30.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(app.appName, fontWeight = FontWeight.Medium)
                                }
                                Text(
                                    text = "+${formatDuration(app.exceededByMillis)} extra",
                                    color = CrimsonAlert,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Comparativa de uso vs. límite",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (sortedToday.isEmpty()) {
                        Text(
                            text = "Agrega aplicaciones en el Panel para ver gráficas de uso.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        sortedToday.forEach { app ->
                            UsageComparisonBar(app = app)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Historial últimos 7 días",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (groupedHistory.isEmpty()) {
            item {
                Text(
                    text = "Todavía no hay registros diarios almacenados.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(groupedHistory.entries.toList(), key = { it.key }) { (dateKey, records) ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val totalDay = records.sumOf { it.usedMillis }
                        val exceededCount = records.count { it.usedMillis >= it.limitMillis }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(dateKey, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${formatDuration(totalDay)} • $exceededCount excedidas",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (exceededCount > 0) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider()
                        records.forEach { rec ->
                            val exceeded = rec.usedMillis >= rec.limitMillis
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(rec.appName, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = "${formatDuration(rec.usedMillis)} / ${formatMinutesShort((rec.limitMillis / 60_000L).toInt())}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (exceeded) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (exceeded) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageComparisonBar(app: MonitoredAppWithUsage) {
    val barColor = when {
        app.isExceeded -> CrimsonAlert
        app.progressFraction >= 0.8f -> AmberWarning
        else -> EmeraldSafe
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = app.appName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${formatDuration(app.usedMillisToday)} / ${formatMinutesShort(app.dailyLimitMinutes)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (app.isExceeded) CrimsonAlert else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(app.progressFraction.coerceIn(0.02f, 1f))
                    .height(10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(barColor)
            )
        }
    }
}

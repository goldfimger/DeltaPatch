package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ChannelStatus
import com.example.data.DeltaPreferences
import com.example.data.DeviceStorageInfo
import com.example.data.PatchLog
import com.example.data.PatchOutcome
import com.example.data.RootStatus
import com.example.data.UiState
import com.example.data.UpdateChannel
import com.example.service.BackgroundServiceStatus
import com.example.ui.components.DeltaCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.formatBytes

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    userDisplayName: String,
    userEmail: String,
    storageInfo: DeviceStorageInfo?,
    rootStatus: RootStatus,
    preferences: DeltaPreferences,
    serviceStatus: BackgroundServiceStatus,
    channelsState: UiState<List<UpdateChannel>>,
    patchLogsState: UiState<List<PatchLog>>,
    canInstallUnknownApps: Boolean,
    notificationsGranted: Boolean,
    onRequestInstallPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onReclaimStorage: () -> Unit,
    onRefreshTelemetry: () -> Unit,
    onToggleRootSilent: (Boolean) -> Unit,
    onToggleAutoTrim: (Boolean) -> Unit,
    onScheduleBackground: (Long, Boolean) -> Unit,
    onRunBackgroundNow: () -> Unit,
    onStopBackground: () -> Unit,
    onCheckChannel: (UpdateChannel) -> Unit,
    onApplyChannel: (UpdateChannel) -> Unit,
    onDeleteChannel: (String) -> Unit,
    onSignOut: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DeltaPatch Engine",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "$userDisplayName • $userEmail",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onRefreshTelemetry,
                    modifier = Modifier.testTag("refresh_telemetry_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Perbarui status perangkat"
                    )
                }
                IconButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = "Keluar dari akun Google"
                    )
                }
            }
        }

        if (!canInstallUnknownApps || !notificationsGranted) {
            item {
                DeltaCard(
                    containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f),
                    borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Izin Diperlukan untuk Update Tanpa Play Store",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!canInstallUnknownApps) {
                            Button(
                                onClick = onRequestInstallPermission,
                                modifier = Modifier.testTag("grant_install_perm_button")
                            ) {
                                Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Izinkan Pasang Paket")
                            }
                        }
                        if (!notificationsGranted) {
                            OutlinedButton(
                                onClick = onRequestNotificationPermission,
                                modifier = Modifier.testTag("grant_notif_perm_button")
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Aktifkan Notifikasi Latar")
                            }
                        }
                    }
                }
            }
        }

        // Storage Guard Card (Anti-Storage-Full)
        item {
            DeltaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Pelindung Storage Streaming",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    StatusBadge(
                        label = if (storageInfo?.lowStorageRisk == true) "KETAT" else "AMAN",
                        containerColor = if (storageInfo?.lowStorageRisk == true) {
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f)
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = if (storageInfo?.lowStorageRisk == true) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                }

                Spacer(Modifier.height(10.dp))

                if (storageInfo != null) {
                    LinearProgressIndicator(
                        progress = { storageInfo.usedFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = if (storageInfo.lowStorageRisk) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Ruang Tersedia", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatBytes(storageInfo.availableBytes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Dapat Dialokasi Cache", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatBytes(storageInfo.allocatableCacheBytes), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Auto-trim cache sebelum patch",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = preferences.autoTrimCacheBeforePatch,
                        onCheckedChange = onToggleAutoTrim,
                        modifier = Modifier.testTag("auto_trim_switch")
                    )
                }

                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onReclaimStorage,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reclaim_storage_button")
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Bersihkan Staging & Alokasi Stream")
                }
            }
        }

        // Root & Background Sync Card
        item {
            DeltaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Root & Latar Belakang", style = MaterialTheme.typography.titleLarge)
                    }
                    StatusBadge(
                        label = when {
                            rootStatus.rootGranted -> "ROOT AKTIF"
                            rootStatus.suAvailable -> "SU TERDETEKSI"
                            else -> "NON-ROOT"
                        },
                        containerColor = if (rootStatus.rootGranted) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (rootStatus.rootGranted) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (rootStatus.rootGranted) {
                        "${rootStatus.suBinaryPath} (${rootStatus.uidOutput}) • SELinux: ${rootStatus.selinuxMode}"
                    } else {
                        "Mode non-root memakai PackageInstaller.Session streaming • SELinux: ${rootStatus.selinuxMode}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Instalasi senyap via root (pm install-commit)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = preferences.preferRootSilentInstall,
                        onCheckedChange = onToggleRootSilent,
                        modifier = Modifier.testTag("root_silent_switch")
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Jadwal WorkManager Latar Belakang",
                    style = MaterialTheme.typography.labelLarge
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1L, 6L, 12L, 24L).forEach { hours ->
                        FilterChip(
                            selected = preferences.backgroundIntervalHours == hours,
                            onClick = { onScheduleBackground(hours, preferences.wifiOnly) },
                            label = { Text("${hours}j") },
                            leadingIcon = if (preferences.backgroundIntervalHours == hours) {
                                { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.testTag("schedule_${hours}h_chip")
                        )
                    }
                    FilterChip(
                        selected = preferences.wifiOnly,
                        onClick = { onScheduleBackground(preferences.backgroundIntervalHours, !preferences.wifiOnly) },
                        label = { Text("Wi-Fi Saja") },
                        modifier = Modifier.testTag("wifi_only_chip")
                    )
                }

                Spacer(Modifier.height(10.dp))
                if (serviceStatus.running) {
                    LinearProgressIndicator(
                        progress = { serviceStatus.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    text = serviceStatus.statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRunBackgroundNow,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("run_bg_sync_button")
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sinkron Latar")
                    }
                    if (serviceStatus.running) {
                        OutlinedButton(
                            onClick = onStopBackground,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("stop_bg_sync_button")
                        ) {
                            Text("Hentikan")
                        }
                    }
                }
            }
        }

        // Tracked Delta Channels Header
        item {
            Text(
                text = "Kanal Update Delta Terpantau",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        when (channelsState) {
            is UiState.Loading -> {
                item {
                    DeltaCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Memuat kanal delta dari cloud...")
                        }
                    }
                }
            }

            is UiState.Error -> {
                item {
                    DeltaCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                        Text(channelsState.message, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }

            is UiState.Success -> {
                if (channelsState.data.isEmpty()) {
                    item {
                        DeltaCard {
                            Text(
                                text = "Belum ada kanal terpantau. Buka tab Aplikasi untuk menambahkan APK terpasang atau menerapkan patch .dpatch lokal.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(channelsState.data, key = { it.id }) { channel ->
                        val statusEnum = ChannelStatus.safeValueOf(channel.status)
                        DeltaCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(channel.appLabel, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${channel.packageName} • v${channel.lastInstalledVersionCode} → v${channel.latestVersionCode}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusBadge(
                                    label = statusEnum.name,
                                    containerColor = when (statusEnum) {
                                        ChannelStatus.AVAILABLE -> MaterialTheme.colorScheme.primaryContainer
                                        ChannelStatus.UPDATED -> MaterialTheme.colorScheme.secondaryContainer
                                        ChannelStatus.ERROR -> MaterialTheme.colorScheme.errorContainer
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    contentColor = when (statusEnum) {
                                        ChannelStatus.AVAILABLE -> MaterialTheme.colorScheme.onPrimaryContainer
                                        ChannelStatus.UPDATED -> MaterialTheme.colorScheme.onSecondaryContainer
                                        ChannelStatus.ERROR -> MaterialTheme.colorScheme.onErrorContainer
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            if (channel.lastDeltaSavedBytes > 0L) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Hemat kuota & ruang: ${formatBytes(channel.lastDeltaSavedBytes)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { onCheckChannel(channel) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Cek Manifest")
                                }
                                Button(
                                    onClick = { onApplyChannel(channel) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.DownloadForOffline, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Patch")
                                }
                                IconButton(onClick = { onDeleteChannel(channel.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Hapus kanal ${channel.appLabel}"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent Patch Logs
        item {
            Text(
                text = "Riwayat Patch & Penghematan Ruang",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        when (patchLogsState) {
            is UiState.Loading -> {
                item {
                    DeltaCard { Text("Memuat riwayat patch...") }
                }
            }

            is UiState.Error -> {
                item {
                    DeltaCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                        Text(patchLogsState.message, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }

            is UiState.Success -> {
                if (patchLogsState.data.isEmpty()) {
                    item {
                        DeltaCard {
                            Text(
                                text = "Belum ada eksekusi patch delta.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(patchLogsState.data, key = { it.id }) { log ->
                        val outcome = PatchOutcome.safeValueOf(log.outcome)
                        DeltaCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(log.appLabel, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "Delta ${formatBytes(log.deltaBytes)} vs Full ${formatBytes(log.fullApkBytes)} • Hemat ${formatBytes(log.savedBytes)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    if (log.note.isNotBlank()) {
                                        Text(
                                            text = log.note,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                StatusBadge(
                                    label = outcome.name,
                                    icon = when (outcome) {
                                        PatchOutcome.SUCCESS -> Icons.Rounded.CheckCircle
                                        PatchOutcome.PENDING_USER -> Icons.Rounded.CloudDone
                                        PatchOutcome.FAILED -> Icons.Rounded.ErrorOutline
                                    },
                                    containerColor = when (outcome) {
                                        PatchOutcome.SUCCESS -> MaterialTheme.colorScheme.secondaryContainer
                                        PatchOutcome.PENDING_USER -> MaterialTheme.colorScheme.primaryContainer
                                        PatchOutcome.FAILED -> MaterialTheme.colorScheme.errorContainer
                                    },
                                    contentColor = when (outcome) {
                                        PatchOutcome.SUCCESS -> MaterialTheme.colorScheme.onSecondaryContainer
                                        PatchOutcome.PENDING_USER -> MaterialTheme.colorScheme.onPrimaryContainer
                                        PatchOutcome.FAILED -> MaterialTheme.colorScheme.onErrorContainer
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

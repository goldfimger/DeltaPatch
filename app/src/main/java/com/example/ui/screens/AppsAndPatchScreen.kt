package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.InstalledAppInfo
import com.example.ui.components.DeltaCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.formatBytes
import com.example.ui.viewmodel.ApkStructureBreakdown

@Composable
fun AppsAndPatchScreen(
    installedApps: List<InstalledAppInfo>,
    isScanning: Boolean,
    patchProgress: Float?,
    apkBreakdown: ApkStructureBreakdown?,
    rootGranted: Boolean,
    onScanApps: (Boolean) -> Unit,
    onInspectApk: (InstalledAppInfo) -> Unit,
    onDismissBreakdown: () -> Unit,
    onApplyLocalPatch: (InstalledAppInfo, Uri) -> Unit,
    onTrackChannel: (InstalledAppInfo, String, String, Boolean, Boolean) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var includeSystem by remember { mutableStateOf(false) }
    var pendingPatchTarget by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var channelDialogTarget by remember { mutableStateOf<InstalledAppInfo?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val target = pendingPatchTarget
        pendingPatchTarget = null
        if (uri != null && target != null) {
            onApplyLocalPatch(target, uri)
        }
    }

    val filteredApps = remember(installedApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.appLabel.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Aplikasi & Patch Lokal",
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = "Pilih APK terpasang untuk inspeksi delta atau terapkan file .dpatch / .apk secara streaming tanpa ruang ganda.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (patchProgress != null) {
            item {
                DeltaCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)) {
                    Text("Menerapkan Delta Stream...", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { patchProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${(patchProgress * 100).toInt()}% selesai",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari nama aplikasi atau package...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("app_search_input")
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = includeSystem,
                    onClick = {
                        includeSystem = !includeSystem
                        onScanApps(includeSystem)
                    },
                    label = { Text("Sertakan Aplikasi Sistem") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    modifier = Modifier.testTag("toggle_system_apps_chip")
                )
                Text(
                    text = "${filteredApps.size} paket",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (isScanning) {
            item {
                DeltaCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Memindai base.apk terpasang...")
                    }
                }
            }
        } else {
            items(filteredApps, key = { it.packageName }) { app ->
                DeltaCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.appLabel,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "v${app.versionName} (${app.versionCode}) • Base APK: ${formatBytes(app.apkSizeBytes)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (app.splitCount > 0) {
                            StatusBadge(
                                label = "${app.splitCount} SPLIT",
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onInspectApk(app) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Struktur")
                        }
                        OutlinedButton(
                            onClick = { channelDialogTarget = app },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pantau")
                        }
                        Button(
                            onClick = {
                                pendingPatchTarget = app
                                filePicker.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Patch")
                        }
                    }
                }
            }
        }
    }

    if (apkBreakdown != null) {
        AlertDialog(
            onDismissRequest = onDismissBreakdown,
            title = { Text("Analisis Struktur ${apkBreakdown.appLabel}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Paket: ${apkBreakdown.packageName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Total Entri ZIP: ${apkBreakdown.entryCount}")
                    Text("Total Base APK: ${formatBytes(apkBreakdown.totalApkBytes)}", fontWeight = FontWeight.Bold)
                    Text("Kode DEX (sering berubah): ${formatBytes(apkBreakdown.dexBytes)}", color = MaterialTheme.colorScheme.primary)
                    Text("Native Libs (.so, sering tetap): ${formatBytes(apkBreakdown.nativeLibBytes)}", color = MaterialTheme.colorScheme.secondary)
                    Text("Resources & Assets: ${formatBytes(apkBreakdown.resourceAndAssetBytes)}")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Dengan DPATCH1, entri native lib & aset yang tidak berubah disalin langsung dari base.apk terpasang tanpa diunduh ulang.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissBreakdown) {
                    Text("Tutup")
                }
            }
        )
    }

    val dialogApp = channelDialogTarget
    if (dialogApp != null) {
        TrackChannelDialog(
            app = dialogApp,
            rootAvailable = rootGranted,
            onDismiss = { channelDialogTarget = null },
            onSave = { manifestUrl, repo, autoBg, preferRoot ->
                onTrackChannel(dialogApp, manifestUrl, repo, autoBg, preferRoot)
                channelDialogTarget = null
            }
        )
    }
}

@Composable
private fun TrackChannelDialog(
    app: InstalledAppInfo,
    rootAvailable: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, Boolean, Boolean) -> Unit
) {
    var manifestUrl by remember { mutableStateOf("") }
    var githubRepo by remember { mutableStateOf("") }
    var autoBg by remember { mutableStateOf(true) }
    var preferRoot by remember { mutableStateOf(rootAvailable) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pantau Kanal Delta: ${app.appLabel}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = githubRepo,
                    onValueChange = { githubRepo = it.take(160) },
                    label = { Text("Repo GitHub (opsional, mis. user/app)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = manifestUrl,
                    onValueChange = { manifestUrl = it.take(500) },
                    label = { Text("URL Manifest JSON Delta (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Sync otomatis di latar belakang", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = autoBg, onCheckedChange = { autoBg = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Gunakan root silent install", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = preferRoot, onCheckedChange = { preferRoot = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(manifestUrl, githubRepo, autoBg, preferRoot) },
                modifier = Modifier.testTag("save_channel_button")
            ) {
                Text("Simpan Kanal")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

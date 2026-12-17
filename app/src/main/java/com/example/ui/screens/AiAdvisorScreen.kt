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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AiUiState
import com.example.data.DeviceStorageInfo
import com.example.data.RootStatus
import com.example.ui.components.DeltaCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.formatBytes

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAdvisorScreen(
    aiState: AiUiState,
    storageInfo: DeviceStorageInfo?,
    rootStatus: RootStatus,
    onAskAdvisor: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }

    val freeStr = storageInfo?.let { formatBytes(it.availableBytes) } ?: "tidak diketahui"
    val rootStr = if (rootStatus.rootGranted) "Root aktif (${rootStatus.suBinaryPath})" else "Non-root"

    val quickPrompts = listOf(
        "Audit Storage & Delta" to "Perangkat saya memiliki ruang tersisa $freeStr dengan status $rootStr. Analisis strategi streaming delta update terbaik agar tidak pernah muncul peringatan storage penuh dan tidak terjadi konflik signature APK.",
        "Optimasi Root pm install" to "Jelaskan cara aman melakukan silent delta update menggunakan su + pm install-create / pm install-write -S via stdin tanpa menulis file sementara di /data/local/tmp, serta mitigasi error INSTALL_FAILED_VERSION_DOWNGRADE.",
        "Pipeline Delta GitHub" to "Bagaimana merancang langkah GitHub Actions tambahan untuk menghitung file .dpatch otomatis antara tag rilis sebelumnya dan tag rilis terbaru lalu menerbitkan manifest JSON untuk DeltaPatch?"
    )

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
                        text = "Penasihat AI Deep Thinking",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Analisis mendalam konflik APK, storage penuh, root shell, dan GitHub Actions CI.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusBadge(
                    label = "HIGH THINKING",
                    icon = Icons.Rounded.Psychology,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickPrompts.forEach { (title, promptText) ->
                    AssistChip(
                        onClick = {
                            query = promptText
                            onAskAdvisor(promptText)
                        },
                        label = { Text(title) },
                        leadingIcon = {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
            }
        }

        item {
            DeltaCard {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Tanyakan masalah delta patch, error install, atau CI/CD...") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_prompt_input")
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onAskAdvisor(query) },
                    enabled = query.isNotBlank() && aiState !is AiUiState.Loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_send_button")
                ) {
                    if (aiState is AiUiState.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Berpikir mendalam...")
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Analisis dengan Gemini Deep Thinking")
                    }
                }
            }
        }

        item {
            when (aiState) {
                is AiUiState.Idle -> {
                    DeltaCard {
                        Text(
                            text = "Pilih topik cepat di atas atau ketik pertanyaan teknis Anda. Mode penalaran tinggi aktif untuk membedah dependensi APK, ruang disk, dan workflow GitHub.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is AiUiState.Loading -> {
                    DeltaCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Menjalankan penalaran mendalam (ThinkingLevel.HIGH)...")
                        }
                    }
                }

                is AiUiState.Streaming -> {
                    DeltaCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)) {
                        Text(
                            text = aiState.text,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }

                is AiUiState.Success -> {
                    DeltaCard(borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)) {
                        Text(
                            text = aiState.text,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }

                is AiUiState.Error -> {
                    DeltaCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                        Text(
                            text = aiState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

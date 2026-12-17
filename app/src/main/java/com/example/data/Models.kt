package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.squareup.moshi.JsonClass

enum class ChannelStatus {
    IDLE,
    AVAILABLE,
    PATCHING,
    UPDATED,
    ERROR;

    companion object {
        fun safeValueOf(raw: String): ChannelStatus =
            entries.firstOrNull { it.name == raw } ?: IDLE
    }
}

enum class InstallMode {
    ROOT_SILENT,
    SESSION_STREAM,
    LOCAL_DPATCH;

    companion object {
        fun safeValueOf(raw: String): InstallMode =
            entries.firstOrNull { it.name == raw } ?: SESSION_STREAM
    }
}

enum class PatchOutcome {
    SUCCESS,
    PENDING_USER,
    FAILED;

    companion object {
        fun safeValueOf(raw: String): PatchOutcome =
            entries.firstOrNull { it.name == raw } ?: FAILED
    }
}

@Keep
@IgnoreExtraProperties
data class UpdateChannel(
    @DocumentId val id: String = "",
    val userId: String = "",
    val packageName: String = "",
    val appLabel: String = "",
    val manifestUrl: String = "",
    val githubRepo: String = "",
    val autoBackground: Boolean = true,
    val preferRootSilent: Boolean = false,
    val lastInstalledVersionCode: Long = 0L,
    val latestVersionCode: Long = 0L,
    val lastDeltaSavedBytes: Long = 0L,
    val status: String = ChannelStatus.IDLE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PatchLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val packageName: String = "",
    val appLabel: String = "",
    val fromVersionCode: Long = 0L,
    val toVersionCode: Long = 0L,
    val deltaBytes: Long = 0L,
    val fullApkBytes: Long = 0L,
    val savedBytes: Long = 0L,
    val installMode: String = InstallMode.SESSION_STREAM.name,
    val outcome: String = PatchOutcome.SUCCESS.name,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class InstalledAppInfo(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val sourceDir: String,
    val apkSizeBytes: Long,
    val splitCount: Int,
    val systemApp: Boolean
)

data class DeviceStorageInfo(
    val totalBytes: Long,
    val availableBytes: Long,
    val allocatableCacheBytes: Long,
    val appCacheBytes: Long,
    val lowStorageRisk: Boolean
) {
    val usedBytes: Long get() = (totalBytes - availableBytes).coerceAtLeast(0L)
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class RootStatus(
    val suAvailable: Boolean = false,
    val rootGranted: Boolean = false,
    val uidOutput: String = "",
    val suBinaryPath: String = "",
    val selinuxMode: String = "Unknown"
)

@JsonClass(generateAdapter = true)
data class DeltaManifest(
    val packageName: String = "",
    val versionCode: Long = 0L,
    val versionName: String = "",
    val baseVersionCode: Long = 0L,
    val deltaUrl: String = "",
    val deltaBytes: Long = 0L,
    val fullApkBytes: Long = 0L,
    val targetSha256: String = "",
    val releaseNotes: String = ""
)

data class DeltaPatchSummary(
    val packageName: String,
    val targetVersionCode: Long,
    val deltaBytes: Long,
    val fullApkBytes: Long,
    val savedBytes: Long,
    val sha256Hex: String,
    val copiedEntries: Int,
    val patchedEntries: Int,
    val installMode: InstallMode,
    val outcome: PatchOutcome,
    val message: String
)

data class DeltaPreferences(
    val backgroundIntervalHours: Long = 6L,
    val wifiOnly: Boolean = true,
    val preferRootSilentInstall: Boolean = true,
    val autoTrimCacheBeforePatch: Boolean = true,
    val ciIncludeSigning: Boolean = true,
    val ciIncludeDeltaStep: Boolean = true,
    val ciIncludeUnitTests: Boolean = true,
    val ciAutoReleaseOnTag: Boolean = true
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

package com.example.installer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.example.data.DeltaPatchSummary
import com.example.data.InstallMode
import com.example.data.PatchOutcome
import com.example.engine.DeltaPatchEngine
import com.example.engine.RootShellManager
import com.example.engine.StorageManagerHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

class PackageStreamInstaller(
    private val context: Context,
    private val deltaEngine: DeltaPatchEngine,
    private val storageHelper: StorageManagerHelper,
    private val rootShellManager: RootShellManager
) {
    /**
     * Applies a `.dpatch` binary delta directly against [baseApkPath] and streams
     * the reconstructed APK bytes directly into Root `pm install-write` or Android
     * `PackageInstaller.Session`, avoiding duplicate APK storage allocation.
     */
    suspend fun installDeltaStream(
        packageName: String,
        baseApkPath: String,
        expectedFullApkBytes: Long,
        deltaBytesHint: Long,
        deltaInputProvider: () -> InputStream,
        preferRootSilent: Boolean,
        autoTrimCache: Boolean,
        onProgress: (Float) -> Unit
    ): Result<DeltaPatchSummary> = withContext(Dispatchers.IO) {
        try {
            if (autoTrimCache) {
                storageHelper.ensureStreamCapacity(expectedFullApkBytes.coerceAtLeast(32L * 1024L * 1024L))
            }

            val rootStatus = if (preferRootSilent) rootShellManager.probeRootStatus() else null
            if (preferRootSilent && rootStatus?.rootGranted == true) {
                if (autoTrimCache) {
                    rootShellManager.trimCachesViaRoot(expectedFullApkBytes.coerceAtLeast(256L * 1024L * 1024L))
                }
                var patchResult: DeltaPatchEngine.ApplyPatchResult? = null
                val rootInstall = rootShellManager.silentInstallStreamViaRoot(expectedFullApkBytes) { stdin ->
                    deltaInputProvider().use { deltaIn ->
                        val res = deltaEngine.applyDeltaStreaming(
                            baseApkPath = baseApkPath,
                            deltaInputStream = deltaIn,
                            apkOutputStream = stdin,
                            onProgress = onProgress
                        )
                        patchResult = res.getOrThrow()
                    }
                }

                return@withContext rootInstall.map { rootMsg ->
                    val applied = patchResult!!
                    val fullBytes = applied.writtenApkBytes.coerceAtLeast(expectedFullApkBytes)
                    val deltaRead = applied.deltaBytesRead.coerceAtLeast(deltaBytesHint)
                    DeltaPatchSummary(
                        packageName = applied.targetPackage.ifBlank { packageName },
                        targetVersionCode = applied.targetVersionCode,
                        deltaBytes = deltaRead,
                        fullApkBytes = fullBytes,
                        savedBytes = (fullBytes - deltaRead).coerceAtLeast(0L),
                        sha256Hex = applied.outputSha256,
                        copiedEntries = applied.copiedEntries,
                        patchedEntries = applied.patchedEntries,
                        installMode = InstallMode.ROOT_SILENT,
                        outcome = PatchOutcome.SUCCESS,
                        message = rootMsg
                    )
                }
            }

            // Standard streaming PackageInstaller.Session (no root required)
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                if (expectedFullApkBytes > 0L) {
                    setSize(expectedFullApkBytes)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }

            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            var applied: DeltaPatchEngine.ApplyPatchResult? = null

            try {
                session.openWrite("base.apk", 0, -1).use { sessionOut ->
                    deltaInputProvider().use { deltaIn ->
                        val res = deltaEngine.applyDeltaStreaming(
                            baseApkPath = baseApkPath,
                            deltaInputStream = deltaIn,
                            apkOutputStream = sessionOut,
                            onProgress = onProgress
                        )
                        applied = res.getOrThrow()
                    }
                    session.fsync(sessionOut)
                }

                val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                    putExtra(InstallResultReceiver.EXTRA_PACKAGE_NAME, packageName)
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                session.commit(pendingIntent.intentSender)
            } catch (e: Exception) {
                session.abandon()
                throw e
            } finally {
                session.close()
            }

            val patchInfo = applied!!
            val fullBytes = patchInfo.writtenApkBytes.coerceAtLeast(expectedFullApkBytes)
            val deltaRead = patchInfo.deltaBytesRead.coerceAtLeast(deltaBytesHint)
            Result.success(
                DeltaPatchSummary(
                    packageName = patchInfo.targetPackage.ifBlank { packageName },
                    targetVersionCode = patchInfo.targetVersionCode,
                    deltaBytes = deltaRead,
                    fullApkBytes = fullBytes,
                    savedBytes = (fullBytes - deltaRead).coerceAtLeast(0L),
                    sha256Hex = patchInfo.outputSha256,
                    copiedEntries = patchInfo.copiedEntries,
                    patchedEntries = patchInfo.patchedEntries,
                    installMode = InstallMode.SESSION_STREAM,
                    outcome = PatchOutcome.PENDING_USER,
                    message = "Streaming ke PackageInstaller selesai (Session $sessionId)."
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

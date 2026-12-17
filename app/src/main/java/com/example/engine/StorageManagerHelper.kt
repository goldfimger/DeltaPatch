package com.example.engine

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.util.Log
import com.example.data.DeviceStorageInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "StorageManagerHelper"

class StorageManagerHelper(private val context: Context) {

    suspend fun getStorageSnapshot(): DeviceStorageInfo = withContext(Dispatchers.IO) {
        val dataDir = Environment.getDataDirectory()
        val statFs = StatFs(dataDir.path)
        val totalBytes = statFs.totalBytes
        val availableBytes = statFs.availableBytes

        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        var allocatable = availableBytes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && storageManager != null) {
            try {
                val uuid = storageManager.getUuidForPath(context.filesDir)
                allocatable = storageManager.getAllocatableBytes(uuid)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to query StorageManager allocatable bytes", e)
            }
        }

        val appCacheBytes = calculateDirSize(context.cacheDir) +
            (context.externalCacheDir?.let { calculateDirSize(it) } ?: 0L)

        // Android typically warns when free space dips below ~500MB or <10%
        val lowRisk = availableBytes < 512L * 1024L * 1024L ||
            (totalBytes > 0L && availableBytes.toDouble() / totalBytes.toDouble() < 0.08)

        DeviceStorageInfo(
            totalBytes = totalBytes,
            availableBytes = availableBytes,
            allocatableCacheBytes = allocatable,
            appCacheBytes = appCacheBytes,
            lowStorageRisk = lowRisk
        )
    }

    /**
     * Reclaims disposable app cache and asks Android StorageManager to allocate
     * space cleanly before streaming a delta update, avoiding "Storage Full" dialogs.
     */
    suspend fun ensureStreamCapacity(requiredStreamBytes: Long): Boolean = withContext(Dispatchers.IO) {
        clearLocalStagingCaches()
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            ?: return@withContext true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val uuid = storageManager.getUuidForPath(context.filesDir)
                val allocatable = storageManager.getAllocatableBytes(uuid)
                val target = requiredStreamBytes.coerceAtLeast(16L * 1024L * 1024L)
                if (allocatable >= target) {
                    storageManager.allocateBytes(uuid, target)
                    return@withContext true
                }
            } catch (e: Exception) {
                Log.w(TAG, "StorageManager.allocateBytes skipped: ${e.message}")
            }
        }
        val statFs = StatFs(Environment.getDataDirectory().path)
        statFs.availableBytes >= requiredStreamBytes
    }

    fun clearLocalStagingCaches(): Long {
        var freed = 0L
        context.cacheDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("dpatch_") || file.name.endsWith(".tmp") || file.name.endsWith(".dpatch")) {
                val size = calculateDirSize(file)
                if (file.deleteRecursively()) {
                    freed += size
                }
            }
        }
        return freed
    }

    private fun calculateDirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        file.listFiles()?.forEach { child ->
            total += calculateDirSize(child)
        }
        return total
    }
}

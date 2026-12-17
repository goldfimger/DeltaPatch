package com.example.service

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.engine.StorageManagerHelper
import java.util.concurrent.TimeUnit

private const val TAG = "DeltaSyncWorker"
private const val PERIODIC_WORK_NAME = "deltapatch_periodic_sync"
private const val IMMEDIATE_WORK_NAME = "deltapatch_immediate_sync"

class DeltaSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val storageHelper = StorageManagerHelper(applicationContext)
            val freed = storageHelper.clearLocalStagingCaches()
            val snapshot = storageHelper.getStorageSnapshot()
            Log.d(TAG, "Background sync tick: freed=${freed}B, available=${snapshot.availableBytes}B")
            if (snapshot.lowStorageRisk) {
                storageHelper.ensureStreamCapacity(64L * 1024L * 1024L)
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "DeltaSyncWorker failed", e)
            Result.retry()
        }
    }

    companion object {
        fun schedulePeriodic(context: Context, intervalHours: Long, wifiOnly: Boolean) {
            val safeHours = intervalHours.coerceAtLeast(1L)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<DeltaSyncWorker>(safeHours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runImmediateCheck(context: Context) {
            val request = OneTimeWorkRequestBuilder<DeltaSyncWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
        }
    }
}

package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.engine.DeltaPatchEngine
import com.example.engine.PackageScanner
import com.example.engine.RootShellManager
import com.example.engine.StorageManagerHelper
import com.example.installer.PackageStreamInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BackgroundServiceStatus(
    val running: Boolean = false,
    val activePackage: String = "",
    val progress: Float = 0f,
    val statusText: String = "Siaga di latar belakang"
)

class DeltaUpdateForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "deltapatch_sync_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START_DELTA = "com.example.action.START_DELTA"
        const val ACTION_STOP = "com.example.action.STOP_SERVICE"
        const val EXTRA_PACKAGE_NAME = "extra_pkg"
        const val EXTRA_DELTA_URL = "extra_delta_url"
        const val EXTRA_EXPECTED_BYTES = "extra_expected_bytes"
        const val EXTRA_PREFER_ROOT = "extra_prefer_root"

        private val _serviceStatus = MutableStateFlow(BackgroundServiceStatus())
        val serviceStatus: StateFlow<BackgroundServiceStatus> = _serviceStatus.asStateFlow()

        fun startDeltaSync(
            context: Context,
            packageName: String,
            deltaUrl: String,
            expectedBytes: Long,
            preferRoot: Boolean
        ) {
            val intent = Intent(context, DeltaUpdateForegroundService::class.java).apply {
                action = ACTION_START_DELTA
                putExtra(EXTRA_PACKAGE_NAME, packageName)
                putExtra(EXTRA_DELTA_URL, deltaUrl)
                putExtra(EXTRA_EXPECTED_BYTES, expectedBytes)
                putExtra(EXTRA_PREFER_ROOT, preferRoot)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, DeltaUpdateForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            activeJob?.cancel()
            _serviceStatus.value = BackgroundServiceStatus(running = false, statusText = "Dihentikan pengguna")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val packageName = intent?.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        val deltaUrl = intent?.getStringExtra(EXTRA_DELTA_URL).orEmpty()
        val expectedBytes = intent?.getLongExtra(EXTRA_EXPECTED_BYTES, 0L) ?: 0L
        val preferRoot = intent?.getBooleanExtra(EXTRA_PREFER_ROOT, true) ?: true

        startAsForeground("Mempersiapkan delta stream...", 0)

        activeJob?.cancel()
        activeJob = serviceScope.launch {
            val storageHelper = StorageManagerHelper(applicationContext)
            val rootShell = RootShellManager()
            val deltaEngine = DeltaPatchEngine()
            val scanner = PackageScanner(applicationContext)
            val installer = PackageStreamInstaller(applicationContext, deltaEngine, storageHelper, rootShell)

            if (packageName.isBlank() || deltaUrl.isBlank()) {
                _serviceStatus.value = BackgroundServiceStatus(
                    running = true,
                    activePackage = applicationContext.packageName,
                    progress = 0.5f,
                    statusText = "Membersihkan cache & memeriksa kapasitas streaming..."
                )
                val freed = storageHelper.clearLocalStagingCaches()
                storageHelper.ensureStreamCapacity(32L * 1024L * 1024L)
                _serviceStatus.value = BackgroundServiceStatus(
                    running = false,
                    progress = 1f,
                    statusText = "Cache staging dibersihkan (${freed / 1024} KB). Siap menerima delta."
                )
                updateNotification("DeltaPatch Siaga", "Cache dibersihkan. Siap menerima patch delta.", 100, ongoing = false)
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
                return@launch
            }

            val installed = scanner.getInstalledApp(packageName)
            if (installed == null) {
                _serviceStatus.value = BackgroundServiceStatus(
                    running = false,
                    activePackage = packageName,
                    statusText = "Paket $packageName tidak ditemukan di perangkat."
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }

            _serviceStatus.value = BackgroundServiceStatus(
                running = true,
                activePackage = packageName,
                progress = 0.05f,
                statusText = "Mengunduh & streaming delta untuk ${installed.appLabel}..."
            )
            updateNotification("Patching ${installed.appLabel}", "Streaming delta tanpa simpan APK ganda...", 5, ongoing = true)

            val result = installer.installDeltaStream(
                packageName = packageName,
                baseApkPath = installed.sourceDir,
                expectedFullApkBytes = expectedBytes.coerceAtLeast(installed.apkSizeBytes),
                deltaBytesHint = 0L,
                deltaInputProvider = { deltaEngine.openRemoteDeltaStream(deltaUrl).second },
                preferRootSilent = preferRoot,
                autoTrimCache = true,
                onProgress = { progress ->
                    val pct = (progress * 100).toInt().coerceIn(0, 100)
                    _serviceStatus.value = BackgroundServiceStatus(
                        running = true,
                        activePackage = packageName,
                        progress = progress,
                        statusText = "Rekonstruksi delta $pct% (zero temp APK)..."
                    )
                    updateNotification("Patching ${installed.appLabel}", "Progres delta stream: $pct%", pct, ongoing = true)
                }
            )

            result.fold(
                onSuccess = { summary ->
                    _serviceStatus.value = BackgroundServiceStatus(
                        running = false,
                        activePackage = packageName,
                        progress = 1f,
                        statusText = summary.message
                    )
                    updateNotification("Delta Selesai: ${installed.appLabel}", summary.message, 100, ongoing = false)
                },
                onFailure = { err ->
                    _serviceStatus.value = BackgroundServiceStatus(
                        running = false,
                        activePackage = packageName,
                        progress = 0f,
                        statusText = err.localizedMessage ?: "Gagal memproses delta"
                    )
                    updateNotification("Delta Gagal", err.localizedMessage ?: "Error delta stream", 0, ongoing = false)
                }
            )
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startAsForeground(message: String, progressPct: Int) {
        val notification = buildNotification("DeltaPatch Background Engine", message, progressPct, ongoing = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, message: String, progressPct: Int, ongoing: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(title, message, progressPct, ongoing))
    }

    private fun buildNotification(title: String, message: String, progressPct: Int, ongoing: Boolean) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(message)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setProgress(100, progressPct, ongoing && progressPct == 0)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "DeltaPatch Background Sync",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menjalankan delta update APK secara streaming di latar belakang"
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}

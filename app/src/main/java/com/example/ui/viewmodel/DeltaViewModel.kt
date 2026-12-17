package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChannelStatus
import com.example.data.DeltaPatchSummary
import com.example.data.DeltaPreferences
import com.example.data.DeltaRepository
import com.example.data.DeviceStorageInfo
import com.example.data.InstallMode
import com.example.data.InstalledAppInfo
import com.example.data.PatchLog
import com.example.data.PatchOutcome
import com.example.data.PreferencesRepository
import com.example.data.RootStatus
import com.example.data.UiState
import com.example.data.UpdateChannel
import com.example.engine.DeltaPatchEngine
import com.example.engine.PackageScanner
import com.example.engine.RootShellManager
import com.example.engine.StorageManagerHelper
import com.example.installer.InstallEvent
import com.example.installer.InstallResultReceiver
import com.example.installer.PackageStreamInstaller
import com.example.service.BackgroundServiceStatus
import com.example.service.DeltaSyncWorker
import com.example.service.DeltaUpdateForegroundService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

private const val TAG = "DeltaViewModel"
private const val STOP_TIMEOUT_MS = 5000L

data class ApkStructureBreakdown(
    val packageName: String,
    val appLabel: String,
    val totalApkBytes: Long,
    val dexBytes: Long,
    val nativeLibBytes: Long,
    val resourceAndAssetBytes: Long,
    val entryCount: Int
)

class DeltaViewModel(
    private val appContext: Context,
    private val currentUserId: String,
    private val repository: DeltaRepository,
    private val preferencesRepository: PreferencesRepository,
    private val storageHelper: StorageManagerHelper,
    private val rootShellManager: RootShellManager,
    private val packageScanner: PackageScanner,
    private val deltaEngine: DeltaPatchEngine,
    private val installer: PackageStreamInstaller
) : ViewModel() {

    val channelsState: StateFlow<UiState<List<UpdateChannel>>> = repository.observeChannels(currentUserId)
        .map<List<UpdateChannel>, UiState<List<UpdateChannel>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing channels", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Gagal memuat kanal pembaruan."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val patchLogsState: StateFlow<UiState<List<PatchLog>>> = repository.observePatchLogs(currentUserId)
        .map<List<PatchLog>, UiState<List<PatchLog>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing patch logs", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Gagal memuat riwayat patch."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val preferences: StateFlow<DeltaPreferences> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = DeltaPreferences()
        )

    val serviceStatus: StateFlow<BackgroundServiceStatus> = DeltaUpdateForegroundService.serviceStatus

    private val _storageInfo = MutableStateFlow<DeviceStorageInfo?>(null)
    val storageInfo: StateFlow<DeviceStorageInfo?> = _storageInfo.asStateFlow()

    private val _rootStatus = MutableStateFlow(RootStatus())
    val rootStatus: StateFlow<RootStatus> = _rootStatus.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isScanningApps = MutableStateFlow(false)
    val isScanningApps: StateFlow<Boolean> = _isScanningApps.asStateFlow()

    private val _patchProgress = MutableStateFlow<Float?>(null)
    val patchProgress: StateFlow<Float?> = _patchProgress.asStateFlow()

    private val _lastPatchSummary = MutableStateFlow<DeltaPatchSummary?>(null)
    val lastPatchSummary: StateFlow<DeltaPatchSummary?> = _lastPatchSummary.asStateFlow()

    private val _apkBreakdown = MutableStateFlow<ApkStructureBreakdown?>(null)
    val apkBreakdown: StateFlow<ApkStructureBreakdown?> = _apkBreakdown.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        refreshSystemTelemetry()
        scanInstalledApps(includeSystem = false)
        viewModelScope.launch {
            InstallResultReceiver.events.collect { event: InstallEvent ->
                _statusBanner.value = event.message
                if (event.packageName.isNotBlank()) {
                    val outcome = if (event.isSuccess) PatchOutcome.SUCCESS else PatchOutcome.FAILED
                    val app = packageScanner.getInstalledApp(event.packageName)
                    repository.recordPatchLog(
                        userId = currentUserId,
                        packageName = event.packageName,
                        appLabel = app?.appLabel ?: event.packageName,
                        fromVersionCode = app?.versionCode ?: 0L,
                        toVersionCode = app?.versionCode ?: 0L,
                        deltaBytes = _lastPatchSummary.value?.deltaBytes ?: 0L,
                        fullApkBytes = _lastPatchSummary.value?.fullApkBytes ?: (app?.apkSizeBytes ?: 0L),
                        savedBytes = _lastPatchSummary.value?.savedBytes ?: 0L,
                        installMode = InstallMode.SESSION_STREAM,
                        outcome = outcome,
                        note = event.message
                    )
                }
            }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun refreshSystemTelemetry() {
        viewModelScope.launch {
            _storageInfo.value = storageHelper.getStorageSnapshot()
            _rootStatus.value = rootShellManager.probeRootStatus()
        }
    }

    fun scanInstalledApps(includeSystem: Boolean = false) {
        viewModelScope.launch {
            _isScanningApps.value = true
            try {
                _installedApps.value = packageScanner.scanInstalledApps(includeSystem)
            } finally {
                _isScanningApps.value = false
            }
        }
    }

    fun inspectApkStructure(app: InstalledAppInfo) {
        viewModelScope.launch {
            val breakdown = withContext(Dispatchers.IO) {
                runCatching {
                    ZipFile(File(app.sourceDir)).use { zip ->
                        var dex = 0L
                        var libs = 0L
                        var resAssets = 0L
                        var count = 0
                        val entries = zip.entries()
                        while (entries.hasMoreElements()) {
                            val e = entries.nextElement()
                            count++
                            val size = e.size.coerceAtLeast(0L)
                            when {
                                e.name.endsWith(".dex") -> dex += size
                                e.name.startsWith("lib/") -> libs += size
                                else -> resAssets += size
                            }
                        }
                        ApkStructureBreakdown(
                            packageName = app.packageName,
                            appLabel = app.appLabel,
                            totalApkBytes = app.apkSizeBytes,
                            dexBytes = dex,
                            nativeLibBytes = libs,
                            resourceAndAssetBytes = resAssets,
                            entryCount = count
                        )
                    }
                }.getOrNull()
            }
            _apkBreakdown.value = breakdown
        }
    }

    fun clearApkBreakdown() {
        _apkBreakdown.value = null
    }

    fun reclaimStorageNow() {
        viewModelScope.launch {
            val freedLocal = storageHelper.clearLocalStagingCaches()
            val ok = storageHelper.ensureStreamCapacity(64L * 1024L * 1024L)
            val rootOk = if (_rootStatus.value.rootGranted) {
                rootShellManager.trimCachesViaRoot(512L * 1024L * 1024L)
            } else {
                false
            }
            _storageInfo.value = storageHelper.getStorageSnapshot()
            _statusBanner.value = buildString {
                append("Cache staging dibersihkan (${freedLocal / 1024} KB). ")
                append(if (ok) "Kapasitas stream siap." else "Penyimpanan masih sangat rendah.")
                if (rootOk) append(" Root pm trim-caches dijalankan.")
            }
        }
    }

    fun updateBackgroundSchedule(intervalHours: Long, wifiOnly: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateBackgroundConfig(intervalHours, wifiOnly)
            DeltaSyncWorker.schedulePeriodic(appContext, intervalHours, wifiOnly)
            _statusBanner.value = "Sinkronisasi latar belakang dijadwalkan tiap ${intervalHours} jam."
        }
    }

    fun runBackgroundSyncNow() {
        DeltaSyncWorker.runImmediateCheck(appContext)
        DeltaUpdateForegroundService.startDeltaSync(
            context = appContext,
            packageName = "",
            deltaUrl = "",
            expectedBytes = 0L,
            preferRoot = preferences.value.preferRootSilentInstall
        )
        _statusBanner.value = "Layanan latar belakang dijalankan untuk memeriksa kapasitas & cache."
    }

    fun stopBackgroundService() {
        DeltaUpdateForegroundService.stopService(appContext)
    }

    fun updateInstallPrefs(preferRootSilent: Boolean, autoTrimCache: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateInstallPreferences(preferRootSilent, autoTrimCache)
        }
    }

    fun updateCiOptions(signing: Boolean, deltaStep: Boolean, unitTests: Boolean, autoRelease: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateCiOptions(signing, deltaStep, unitTests, autoRelease)
        }
    }

    fun trackAppChannel(
        app: InstalledAppInfo,
        manifestUrl: String,
        githubRepo: String,
        autoBackground: Boolean,
        preferRootSilent: Boolean
    ) {
        viewModelScope.launch {
            val res = repository.addOrTrackChannel(
                userId = currentUserId,
                packageName = app.packageName,
                appLabel = app.appLabel,
                manifestUrl = manifestUrl,
                githubRepo = githubRepo,
                autoBackground = autoBackground,
                preferRootSilent = preferRootSilent,
                installedVersionCode = app.versionCode
            )
            res.fold(
                onSuccess = { _statusBanner.value = "${app.appLabel} ditambahkan ke kanal delta." },
                onFailure = { _statusBanner.value = it.localizedMessage ?: "Gagal menambah kanal." }
            )
        }
    }

    fun checkRemoteManifest(channel: UpdateChannel) {
        if (channel.manifestUrl.isBlank()) {
            _statusBanner.value = "URL manifest belum diisi untuk ${channel.appLabel}."
            return
        }
        viewModelScope.launch {
            val res = deltaEngine.fetchManifest(channel.manifestUrl)
            res.fold(
                onSuccess = { manifest ->
                    val installed = packageScanner.getInstalledApp(channel.packageName)
                    val currentVCode = installed?.versionCode ?: channel.lastInstalledVersionCode
                    val hasUpdate = manifest.versionCode > currentVCode
                    val saved = (manifest.fullApkBytes - manifest.deltaBytes).coerceAtLeast(0L)
                    repository.updateChannelState(
                        userId = currentUserId,
                        channelId = channel.id,
                        status = if (hasUpdate) ChannelStatus.AVAILABLE else ChannelStatus.UPDATED,
                        latestVersionCode = manifest.versionCode,
                        lastInstalledVersionCode = currentVCode,
                        lastDeltaSavedBytes = saved,
                        autoBackground = channel.autoBackground,
                        preferRootSilent = channel.preferRootSilent
                    )
                    _statusBanner.value = if (hasUpdate) {
                        "Pembaruan delta v${manifest.versionName} tersedia! Hemat ${saved / 1024} KB."
                    } else {
                        "${channel.appLabel} sudah versi terbaru (v$currentVCode)."
                    }
                },
                onFailure = { err ->
                    repository.updateChannelState(
                        userId = currentUserId,
                        channelId = channel.id,
                        status = ChannelStatus.ERROR,
                        latestVersionCode = channel.latestVersionCode,
                        lastInstalledVersionCode = channel.lastInstalledVersionCode,
                        lastDeltaSavedBytes = channel.lastDeltaSavedBytes,
                        autoBackground = channel.autoBackground,
                        preferRootSilent = channel.preferRootSilent
                    )
                    _statusBanner.value = err.localizedMessage ?: "Gagal memeriksa manifest."
                }
            )
        }
    }

    fun applyRemoteDeltaChannel(channel: UpdateChannel) {
        if (channel.manifestUrl.isBlank()) {
            _statusBanner.value = "URL manifest kosong."
            return
        }
        viewModelScope.launch {
            val manifestRes = deltaEngine.fetchManifest(channel.manifestUrl)
            manifestRes.fold(
                onSuccess = { manifest ->
                    if (manifest.deltaUrl.isBlank()) {
                        _statusBanner.value = "Manifest tidak memiliki deltaUrl."
                        return@fold
                    }
                    DeltaUpdateForegroundService.startDeltaSync(
                        context = appContext,
                        packageName = channel.packageName,
                        deltaUrl = manifest.deltaUrl,
                        expectedBytes = manifest.fullApkBytes,
                        preferRoot = channel.preferRootSilent && preferences.value.preferRootSilentInstall
                    )
                    _statusBanner.value = "Memulai pembaruan delta latar belakang untuk ${channel.appLabel}..."
                },
                onFailure = {
                    _statusBanner.value = it.localizedMessage ?: "Gagal mengambil manifest delta."
                }
            )
        }
    }

    fun removeChannel(channelId: String) {
        viewModelScope.launch {
            repository.deleteChannel(currentUserId, channelId)
        }
    }

    /**
     * Handles a user-picked `.dpatch` or `.apk` URI for the selected [app].
     * If an `.apk` is picked, DeltaPatch automatically computes a binary `.dpatch`
     * against the installed `base.apk`, logs the exact byte savings, and streams
     * the patched APK into Root `pm install-commit` or `PackageInstaller.Session`.
     */
    fun applyLocalPatchFile(app: InstalledAppInfo, uri: Uri) {
        viewModelScope.launch {
            _patchProgress.value = 0.02f
            val tempTargetFile = File(appContext.cacheDir, "dpatch_input_${System.currentTimeMillis()}.tmp")
            val tempDeltaFile = File(appContext.cacheDir, "dpatch_gen_${System.currentTimeMillis()}.dpatch")
            try {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        tempTargetFile.outputStream().use { out ->
                            input.copyTo(out, 65536)
                        }
                    } ?: throw IllegalStateException("Tidak dapat membuka berkas terpilih.")
                }

                val magicBytes = ByteArray(7)
                tempTargetFile.inputStream().use { it.read(magicBytes) }
                val magicStr = String(magicBytes)

                val patchFileToApply: File
                var expectedFullSize = app.apkSizeBytes

                if (magicStr == DeltaPatchEngine.MAGIC) {
                    patchFileToApply = tempTargetFile
                } else {
                    // Assume user picked a newer target `.apk`: generate a real `.dpatch` diff first!
                    _statusBanner.value = "Menghitung delta biner terhadap base.apk terpasang..."
                    val buildRes = deltaEngine.buildDeltaPatch(
                        targetPackage = app.packageName,
                        targetVersionCode = app.versionCode + 1,
                        baseApkFile = File(app.sourceDir),
                        newApkFile = tempTargetFile,
                        outDeltaFile = tempDeltaFile,
                        onProgress = { p -> _patchProgress.value = p * 0.45f }
                    ).getOrThrow()
                    expectedFullSize = buildRes.newApkBytes
                    patchFileToApply = buildRes.patchFile
                    // Remove full target copy immediately before streaming install so storage never spikes!
                    tempTargetFile.delete()
                }

                val prefs = preferences.value
                val installRes = installer.installDeltaStream(
                    packageName = app.packageName,
                    baseApkPath = app.sourceDir,
                    expectedFullApkBytes = expectedFullSize,
                    deltaBytesHint = patchFileToApply.length(),
                    deltaInputProvider = { patchFileToApply.inputStream() },
                    preferRootSilent = prefs.preferRootSilentInstall,
                    autoTrimCache = prefs.autoTrimCacheBeforePatch,
                    onProgress = { p -> _patchProgress.value = 0.45f + (p * 0.55f) }
                )

                installRes.fold(
                    onSuccess = { summary ->
                        _lastPatchSummary.value = summary
                        _statusBanner.value = summary.message
                        repository.recordPatchLog(
                            userId = currentUserId,
                            packageName = app.packageName,
                            appLabel = app.appLabel,
                            fromVersionCode = app.versionCode,
                            toVersionCode = summary.targetVersionCode,
                            deltaBytes = summary.deltaBytes,
                            fullApkBytes = summary.fullApkBytes,
                            savedBytes = summary.savedBytes,
                            installMode = summary.installMode,
                            outcome = summary.outcome,
                            note = "${summary.copiedEntries} entry disalin dari base, ${summary.patchedEntries} dipatch."
                        )
                    },
                    onFailure = { err ->
                        _statusBanner.value = err.localizedMessage ?: "Gagal menerapkan patch delta."
                        repository.recordPatchLog(
                            userId = currentUserId,
                            packageName = app.packageName,
                            appLabel = app.appLabel,
                            fromVersionCode = app.versionCode,
                            toVersionCode = app.versionCode,
                            deltaBytes = patchFileToApply.length(),
                            fullApkBytes = expectedFullSize,
                            savedBytes = 0L,
                            installMode = InstallMode.LOCAL_DPATCH,
                            outcome = PatchOutcome.FAILED,
                            note = err.localizedMessage?.take(280) ?: "Error"
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Gagal memproses berkas patch."
            } finally {
                tempTargetFile.delete()
                tempDeltaFile.delete()
                _patchProgress.value = null
                _storageInfo.value = storageHelper.getStorageSnapshot()
            }
        }
    }
}

package com.example.engine

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PackageScanner(private val context: Context) {

    suspend fun scanInstalledApps(includeSystem: Boolean = false): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }

            packages.mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!includeSystem && isSystem) return@mapNotNull null

                val sourceDir = appInfo.sourceDir ?: return@mapNotNull null
                val baseFile = File(sourceDir)
                val baseSize = if (baseFile.exists()) baseFile.length() else 0L
                val splitSize = appInfo.splitSourceDirs?.sumOf { File(it).length() } ?: 0L
                val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    pkgInfo.versionCode.toLong()
                }

                InstalledAppInfo(
                    packageName = pkgInfo.packageName,
                    appLabel = pm.getApplicationLabel(appInfo).toString(),
                    versionName = pkgInfo.versionName ?: "1.0",
                    versionCode = vCode,
                    sourceDir = sourceDir,
                    apkSizeBytes = baseSize + splitSize,
                    splitCount = appInfo.splitSourceDirs?.size ?: 0,
                    systemApp = isSystem
                )
            }.sortedBy { it.appLabel.lowercase() }
        }

    fun getInstalledApp(packageName: String): InstalledAppInfo? {
        return try {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            val appInfo = pkgInfo.applicationInfo ?: return null
            val sourceDir = appInfo.sourceDir ?: return null
            val baseSize = File(sourceDir).length()
            val splitSize = appInfo.splitSourceDirs?.sumOf { File(it).length() } ?: 0L
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            InstalledAppInfo(
                packageName = pkgInfo.packageName,
                appLabel = pm.getApplicationLabel(appInfo).toString(),
                versionName = pkgInfo.versionName ?: "1.0",
                versionCode = vCode,
                sourceDir = sourceDir,
                apkSizeBytes = baseSize + splitSize,
                splitCount = appInfo.splitSourceDirs?.size ?: 0,
                systemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            )
        } catch (_: Exception) {
            null
        }
    }
}

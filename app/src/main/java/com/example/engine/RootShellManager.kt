package com.example.engine

import android.util.Log
import com.example.data.RootStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader

private const val TAG = "RootShellManager"

class RootShellManager {

    private val commonSuPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/vendor/bin/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/su/bin/su"
    )

    suspend fun probeRootStatus(): RootStatus = withContext(Dispatchers.IO) {
        val suPath = commonSuPaths.firstOrNull { File(it).exists() } ?: findSuInPath()
        if (suPath.isEmpty()) {
            return@withContext RootStatus(
                suAvailable = false,
                rootGranted = false,
                uidOutput = "su binary not found",
                suBinaryPath = "",
                selinuxMode = readSelinuxMode()
            )
        }

        val idResult = runSuCommand("id")
        val granted = idResult.exitCode == 0 && idResult.stdout.contains("uid=0")
        RootStatus(
            suAvailable = true,
            rootGranted = granted,
            uidOutput = idResult.stdout.ifBlank { idResult.stderr }.trim(),
            suBinaryPath = suPath,
            selinuxMode = readSelinuxMode()
        )
    }

    suspend fun trimCachesViaRoot(targetBytes: Long = 512L * 1024L * 1024L): Boolean = withContext(Dispatchers.IO) {
        val result = runSuCommand("pm trim-caches $targetBytes")
        result.exitCode == 0
    }

    /**
     * Streams reconstructed APK bytes directly into Android's PackageManager stdin
     * via `pm install-create` -> `pm install-write -S <size> <session> base.apk -` -> `pm install-commit`.
     * No intermediate APK copy is written to /sdcard or /data/local/tmp.
     */
    suspend fun silentInstallStreamViaRoot(
        expectedApkSize: Long,
        streamWriter: suspend (java.io.OutputStream) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val createCmd = runSuCommand("pm install-create -r -d -S $expectedApkSize")
            if (createCmd.exitCode != 0) {
                return@withContext Result.failure(
                    IllegalStateException("pm install-create gagal: ${createCmd.stderr.ifBlank { createCmd.stdout }}")
                )
            }
            val sessionId = Regex("\\[(\\d+)\\]").find(createCmd.stdout)?.groupValues?.get(1)
                ?: return@withContext Result.failure(
                    IllegalStateException("Session ID tidak ditemukan: ${createCmd.stdout}")
                )

            val writeProcess = ProcessBuilder("su", "-c", "pm install-write -S $expectedApkSize $sessionId base.apk -")
                .redirectErrorStream(true)
                .start()

            writeProcess.outputStream.use { stdin ->
                streamWriter(stdin)
                stdin.flush()
            }

            val writeOutput = BufferedReader(InputStreamReader(writeProcess.inputStream)).readText()
            val writeExit = writeProcess.waitFor()
            if (writeExit != 0) {
                runSuCommand("pm install-abandon $sessionId")
                return@withContext Result.failure(
                    IllegalStateException("pm install-write gagal ($writeExit): $writeOutput")
                )
            }

            val commitCmd = runSuCommand("pm install-commit $sessionId")
            if (commitCmd.exitCode == 0 && commitCmd.stdout.contains("Success", ignoreCase = true)) {
                Result.success("Root silent install berhasil (Session $sessionId)")
            } else {
                runSuCommand("pm install-abandon $sessionId")
                Result.failure(
                    IllegalStateException("pm install-commit gagal: ${commitCmd.stdout} ${commitCmd.stderr}")
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Root silent install exception", e)
            Result.failure(e)
        }
    }

    private fun runSuCommand(command: String): ShellResult {
        return try {
            val process = ProcessBuilder("su", "-c", command).start()
            val stdout = process.inputStream.bufferedReader().readText()
            val stderr = process.errorStream.bufferedReader().readText()
            val exitCode = process.waitFor()
            ShellResult(exitCode, stdout, stderr)
        } catch (e: Exception) {
            ShellResult(-1, "", e.message ?: "su execution failed")
        }
    }

    private fun findSuInPath(): String {
        val pathEnv = System.getenv("PATH") ?: return ""
        return pathEnv.split(":").map { File(it, "su") }.firstOrNull { it.exists() }?.absolutePath.orEmpty()
    }

    private fun readSelinuxMode(): String {
        return try {
            val process = ProcessBuilder("getenforce").start()
            val out = process.inputStream.bufferedReader().readText().trim()
            process.waitFor()
            out.ifBlank { "Restricted" }
        } catch (_: Exception) {
            "Restricted"
        }
    }

    private data class ShellResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String
    )
}

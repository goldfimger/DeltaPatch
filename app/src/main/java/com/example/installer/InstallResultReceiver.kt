package com.example.installer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

private const val TAG = "InstallResultReceiver"

data class InstallEvent(
    val packageName: String,
    val status: Int,
    val message: String,
    val isSuccess: Boolean
)

class InstallResultReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        private val _events = MutableSharedFlow<InstallEvent>(extraBufferCapacity = 8)
        val events: SharedFlow<InstallEvent> = _events.asSharedFlow()
    }

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(confirmIntent)
                        _events.tryEmit(
                            InstallEvent(
                                packageName = pkg,
                                status = status,
                                message = "Menunggu konfirmasi pemasangan sistem...",
                                isSuccess = false
                            )
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "Gagal membuka dialog konfirmasi PackageInstaller", e)
                    }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                _events.tryEmit(
                    InstallEvent(
                        packageName = pkg,
                        status = status,
                        message = "Pembaruan delta $pkg berhasil dipasang!",
                        isSuccess = true
                    )
                )
            }

            else -> {
                Log.e(TAG, "Install failed ($status): $message")
                _events.tryEmit(
                    InstallEvent(
                        packageName = pkg,
                        status = status,
                        message = "Gagal memasang ($status): ${message.ifBlank { "Dibatalkan atau signature tidak cocok" }}",
                        isSuccess = false
                    )
                )
            }
        }
    }
}

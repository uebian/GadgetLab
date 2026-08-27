package me.bocheng.gadgetlab.root

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService
import com.topjohnwu.superuser.nio.FileSystemManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class RootSessionManager(private val application: Application) {

    private val mutableState =
        MutableStateFlow<RootSessionState>(RootSessionState.RequestingRoot)
    val state = mutableState.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var isBinding = false
    private var timeoutGeneration = 0

    @Volatile
    var diagnosticsService: IGadgetDiagnosticsService? = null
        private set

    @Volatile
    var fileSystemManager: FileSystemManager? = null
        private set

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            Log.i(TAG, "Root service connected: $name")
            cancelConnectionTimeout()
            isBinding = false
            runCatching {
                val service = IGadgetDiagnosticsService.Stub.asInterface(binder)
                val remoteFileSystem = FileSystemManager.getRemote(service.fileSystemService)
                diagnosticsService = service
                fileSystemManager = remoteFileSystem
            }.onSuccess {
                mutableState.value = RootSessionState.Ready
            }.onFailure { error ->
                Log.e(TAG, "Unable to connect to root file system", error)
                diagnosticsService = null
                fileSystemManager = null
                mutableState.value = RootSessionState.Error(
                    error.message ?: "Unable to connect to the root file system.",
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            Log.w(TAG, "Root service disconnected: $name")
            cancelConnectionTimeout()
            diagnosticsService = null
            fileSystemManager = null
            isBinding = false
            mutableState.value = RootSessionState.Error(
                "The root service disconnected unexpectedly.",
            )
        }

        override fun onNullBinding(name: ComponentName) {
            Log.e(TAG, "Root service returned a null binding: $name")
            cancelConnectionTimeout()
            diagnosticsService = null
            fileSystemManager = null
            isBinding = false
            mutableState.value = RootSessionState.Error(
                "The root service returned no Binder interface.",
            )
        }
    }

    fun connect() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(::connect)
            return
        }
        if (isBinding || diagnosticsService != null) return

        isBinding = true
        mutableState.value = RootSessionState.RequestingRoot
        Shell.getShell { shell ->
            if (!isBinding) return@getShell
            if (!shell.isRoot) {
                Log.w(TAG, "libsu returned a non-root shell, status=${shell.status}")
                isBinding = false
                mutableState.value = RootSessionState.Error(
                    "Root access was denied or is unavailable on this device.",
                )
                return@getShell
            }

            Log.i(TAG, "Root shell acquired; binding root service")
            mutableState.value = RootSessionState.ConnectingService
            startConnectionTimeout()
            runCatching {
                RootService.bind(
                    Intent(application, GadgetRootService::class.java),
                    connection,
                )
            }.onFailure { error ->
                Log.e(TAG, "Unable to bind root service", error)
                cancelConnectionTimeout()
                isBinding = false
                mutableState.value = RootSessionState.Error(
                    error.message ?: "Unable to start the root service.",
                )
            }
        }
    }

    fun retry() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(::retry)
            return
        }
        if (isBinding || diagnosticsService != null) return

        runCatching {
            Shell.getCachedShell()
                ?.takeUnless(Shell::isRoot)
                ?.close()
        }
        connect()
    }

    private fun startConnectionTimeout() {
        val generation = ++timeoutGeneration
        mainHandler.postDelayed(
            {
                if (
                    generation != timeoutGeneration ||
                    !isBinding ||
                    diagnosticsService != null
                ) {
                    return@postDelayed
                }

                Log.e(TAG, "Root service connection timed out")
                isBinding = false
                mutableState.value = RootSessionState.Error(
                    "Root access was granted, but the root service did not " +
                        "connect within ${CONNECTION_TIMEOUT_MILLIS / 1_000} seconds.",
                )
            },
            CONNECTION_TIMEOUT_MILLIS,
        )
    }

    private fun cancelConnectionTimeout() {
        timeoutGeneration++
    }

    private companion object {
        const val TAG = "GadgetRootSession"
        const val CONNECTION_TIMEOUT_MILLIS = 15_000L
    }
}

sealed interface RootSessionState {
    data object RequestingRoot : RootSessionState
    data object ConnectingService : RootSessionState
    data object Ready : RootSessionState
    data class Error(val message: String) : RootSessionState
}

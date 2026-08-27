package me.bocheng.gadgetlab.root

import android.content.Intent
import android.os.Binder
import android.os.IBinder
import com.topjohnwu.superuser.nio.FileSystemManager
import com.topjohnwu.superuser.ipc.RootService

class GadgetRootService : RootService() {

    private val binder = object : IGadgetDiagnosticsService.Stub() {
        override fun collectDiagnostics() = synchronized(serviceLock) {
            enforceTrustedCaller()
            RootDiagnosticsCollector.collect()
        }

        override fun readConfiguration() = synchronized(serviceLock) {
            enforceTrustedCaller()
            RootConfigurationManager.snapshot()
        }

        override fun applyConfiguration(request: android.os.Bundle) =
            synchronized(serviceLock) {
                enforceTrustedCaller()
                RootConfigurationManager.apply(request)
            }

        override fun setUdcBinding(request: android.os.Bundle) =
            synchronized(serviceLock) {
                enforceTrustedCaller()
                RootConfigurationManager.setUdcBinding(request)
            }

        override fun getFileSystemService(): IBinder = synchronized(serviceLock) {
            enforceTrustedCaller()
            FileSystemManager.getService()
        }
    }

    private val serviceLock = Any()

    override fun onBind(intent: Intent): IBinder = binder

    private fun enforceTrustedCaller() {
        val callerUid = Binder.getCallingUid()
        val appUid = applicationInfo.uid
        if (callerUid != appUid) {
            throw SecurityException("Diagnostics request from unexpected UID $callerUid")
        }
    }
}

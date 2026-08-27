package me.bocheng.gadgetlab

import android.app.Application
import android.os.Process
import com.topjohnwu.superuser.Shell
import me.bocheng.gadgetlab.configuration.ownership.ManagedFunctionStore
import me.bocheng.gadgetlab.root.RootSessionManager
import me.bocheng.gadgetlab.settings.AppSettingsStore

class GadgetLabApplication : Application() {

    lateinit var rootSessionManager: RootSessionManager
        private set
    lateinit var managedFunctionStore: ManagedFunctionStore
        private set
    lateinit var appSettingsStore: AppSettingsStore
        private set

    override fun onCreate() {
        super.onCreate()

        Shell.enableVerboseLogging = BuildConfig.DEBUG
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setContext(this)
                .setTimeout(ROOT_SHELL_TIMEOUT_SECONDS)
        )

        // RootService loads this Application class in its UID 0 process too.
        // Only the regular app process should own and initiate the root session.
        if (Process.myUid() != 0) {
            appSettingsStore = AppSettingsStore(this)
            managedFunctionStore = ManagedFunctionStore(this)
            rootSessionManager = RootSessionManager(this)
            rootSessionManager.connect()
        }
    }

    private companion object {
        const val ROOT_SHELL_TIMEOUT_SECONDS = 30L
    }
}

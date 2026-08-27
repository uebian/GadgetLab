package me.bocheng.gadgetlab.root

import android.os.Bundle
import me.bocheng.gadgetlab.configuration.ConfigurationProtocol
import me.bocheng.gadgetlab.root.configfs.ConfigFsAccess
import me.bocheng.gadgetlab.root.configfs.ConfigFsConfigurationManager
import me.bocheng.gadgetlab.root.udc.UdcBindingManager

internal object RootConfigurationManager {
    fun snapshot(): Bundle = ConfigurationSnapshotCollector.capture()

    fun apply(request: Bundle): Bundle =
        ConfigFsConfigurationManager.apply(request).withCurrentSnapshot(
            fallbackError = "The configuration was applied, but its current state could not be read",
        )

    fun setUdcBinding(request: Bundle): Bundle =
        UdcBindingManager.setBinding(
            request = request,
            configFsRoot = ConfigFsAccess.usbGadgetRoot(),
        ).withCurrentSnapshot(
            fallbackError = "The UDC binding changed, but its current state could not be read",
        )

    private fun Bundle.withCurrentSnapshot(fallbackError: String): Bundle {
        if (!getBoolean(ConfigurationProtocol.RESULT_SUCCESS)) return this
        return runCatching {
            putBundle(
                ConfigurationProtocol.RESULT_SNAPSHOT,
                ConfigurationSnapshotCollector.capture(),
            )
            this
        }.getOrElse { error ->
            putString(
                ConfigurationProtocol.RESULT_ERROR,
                error.message ?: fallbackError,
            )
            this
        }
    }
}

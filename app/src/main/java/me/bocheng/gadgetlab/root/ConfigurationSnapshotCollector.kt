package me.bocheng.gadgetlab.root

import android.os.Bundle
import androidx.core.os.BundleCompat
import me.bocheng.gadgetlab.configuration.ConfigurationProtocol
import me.bocheng.gadgetlab.function.FunctionHealth
import me.bocheng.gadgetlab.function.FunctionHealthProtocol
import me.bocheng.gadgetlab.function.adb.AdbFunction
import me.bocheng.gadgetlab.function.adb.AdbHealthInputs
import me.bocheng.gadgetlab.function.mtp.MtpFunction
import me.bocheng.gadgetlab.function.mtp.MtpHealthInputs
import me.bocheng.gadgetlab.root.function.adb.AdbHealthProbe
import me.bocheng.gadgetlab.root.function.mtp.MtpHealthProbe
import me.bocheng.gadgetlab.root.configfs.ConfigFsConfigurationManager
import me.bocheng.gadgetlab.root.udc.UdcAccess
import me.bocheng.gadgetlab.root.udc.UdcSnapshot

internal object ConfigurationSnapshotCollector {
    fun capture(): Bundle {
        val snapshot = ConfigFsConfigurationManager.snapshot()
        snapshot.putParcelableArrayList(
            ConfigurationProtocol.UDCS,
            ArrayList(UdcAccess.capture().controllers.map { it.toBundle() }),
        )
        return enrich(snapshot)
    }

    private fun enrich(snapshot: Bundle): Bundle {
        val gadgets = BundleCompat
            .getParcelableArrayList(
                snapshot,
                ConfigurationProtocol.GADGETS,
                Bundle::class.java,
            )
            .orEmpty()
        val instanceContexts = gadgets.flatMap { gadget ->
            val linkedFunctions = BundleCompat
                .getParcelableArrayList(
                    gadget,
                    ConfigurationProtocol.CONFIGURATIONS,
                    Bundle::class.java,
                )
                .orEmpty()
                .flatMap { configuration ->
                    BundleCompat
                        .getParcelableArrayList(
                            configuration,
                            ConfigurationProtocol.LINKS,
                            Bundle::class.java,
                        )
                        .orEmpty()
                }
                .mapTo(mutableSetOf()) {
                    it.getString(ConfigurationProtocol.TARGET).orEmpty()
                }
            BundleCompat
                .getParcelableArrayList(
                    gadget,
                    ConfigurationProtocol.FUNCTIONS,
                    Bundle::class.java,
                )
                .orEmpty()
                .map { function ->
                    val name = function.getString(ConfigurationProtocol.NAME).orEmpty()
                    FunctionInstanceContext(
                        function = function,
                        name = name,
                        linked = name in linkedFunctions,
                    )
                }
        }
        val adbInstances = instanceContexts.filter { it.name == AdbFunction.INSTANCE_NAME }
        val mtpInstances = instanceContexts.filter { it.name == MtpFunction.INSTANCE_NAME }

        if (adbInstances.isNotEmpty()) {
            val adbRuntime = AdbHealthProbe.capture()
            adbInstances.forEach { instance ->
                instance.function.putFunctionHealth(
                    AdbFunction.assessHealth(
                        AdbHealthInputs(
                            linked = instance.linked,
                            adbdRunning = adbRuntime.adbdRunning,
                            presentEndpoints = adbRuntime.presentEndpoints,
                            openEndpoints = adbRuntime.openEndpoints,
                        ),
                    ),
                )
            }
        }

        if (mtpInstances.isNotEmpty()) {
            val mtpRuntime = MtpHealthProbe.capture()
            mtpInstances.forEach { instance ->
                instance.function.putFunctionHealth(
                    MtpFunction.assessHealth(
                        MtpHealthInputs(
                            linked = instance.linked,
                            serviceRunning = mtpRuntime.serviceRunning,
                            presentEndpoints = mtpRuntime.presentEndpoints,
                            openEndpoints = mtpRuntime.openEndpoints,
                        ),
                    ),
                )
            }
        }

        return snapshot
    }

    private fun Bundle.putFunctionHealth(health: FunctionHealth) {
        putString(FunctionHealthProtocol.STATUS, health.status.name)
        putString(FunctionHealthProtocol.SUMMARY, health.summary)
        putStringArrayList(FunctionHealthProtocol.DETAILS, ArrayList(health.details))
    }

    private fun UdcSnapshot.toBundle() = Bundle().apply {
        putString(ConfigurationProtocol.NAME, name)
        putString(ConfigurationProtocol.PATH, path)
        putString(ConfigurationProtocol.STATE, state)
        putString(ConfigurationProtocol.CURRENT_SPEED, currentSpeed)
        putString(ConfigurationProtocol.MAXIMUM_SPEED, maximumSpeed)
    }

    private data class FunctionInstanceContext(
        val function: Bundle,
        val name: String,
        val linked: Boolean,
    )
}

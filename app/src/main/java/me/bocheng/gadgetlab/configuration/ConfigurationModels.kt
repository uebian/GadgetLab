package me.bocheng.gadgetlab.configuration

import android.os.Bundle
import androidx.core.os.BundleCompat
import me.bocheng.gadgetlab.function.FunctionHealth
import me.bocheng.gadgetlab.function.FunctionHealthProtocol
import me.bocheng.gadgetlab.function.FunctionHealthStatus

data class CurrentConfiguration(
    val capturedAtMillis: Long,
    val configFsRoot: String,
    val gadgets: List<GadgetConfigurationState>,
    val udcs: List<UdcConfigurationState>,
)

data class UdcConfigurationState(
    val name: String,
    val path: String,
    val state: String,
    val currentSpeed: String,
    val maximumSpeed: String,
)

data class GadgetConfigurationState(
    val name: String,
    val path: String,
    val udc: String,
    val descriptors: List<ConfigurationValue>,
    val strings: List<ConfigurationValue>,
    val configurations: List<UsbConfigurationState>,
    val functions: List<UsbFunctionState>,
)

data class UsbConfigurationState(
    val name: String,
    val attributes: List<ConfigurationValue>,
    val strings: List<ConfigurationValue>,
    val links: List<FunctionLinkState>,
)

data class UsbFunctionState(
    val name: String,
    val attributes: List<ConfigurationValue>,
    val health: FunctionHealth? = null,
    val identity: FunctionIdentity? = null,
)

data class FunctionIdentity(
    val bootId: String,
    val inode: Long,
)

data class FunctionLinkState(val name: String, val target: String)
data class ConfigurationValue(val label: String, val value: String)

fun Bundle.toCurrentConfiguration(): CurrentConfiguration = CurrentConfiguration(
    capturedAtMillis = getLong(ConfigurationProtocol.CAPTURED_AT),
    configFsRoot = getString(ConfigurationProtocol.CONFIGFS_ROOT).orEmpty(),
    gadgets = BundleCompat.getParcelableArrayList(
        this,
        ConfigurationProtocol.GADGETS,
        Bundle::class.java,
    )
        .orEmpty()
        .map(Bundle::toGadgetConfigurationState),
    udcs = BundleCompat.getParcelableArrayList(
        this,
        ConfigurationProtocol.UDCS,
        Bundle::class.java,
    )
        .orEmpty()
        .map {
            UdcConfigurationState(
                name = it.getString(ConfigurationProtocol.NAME).orEmpty(),
                path = it.getString(ConfigurationProtocol.PATH).orEmpty(),
                state = it.getString(ConfigurationProtocol.STATE).orEmpty(),
                currentSpeed = it.getString(ConfigurationProtocol.CURRENT_SPEED).orEmpty(),
                maximumSpeed = it.getString(ConfigurationProtocol.MAXIMUM_SPEED).orEmpty(),
            )
        },
)

private fun Bundle.toGadgetConfigurationState() = GadgetConfigurationState(
    name = getString(ConfigurationProtocol.NAME).orEmpty(),
    path = getString(ConfigurationProtocol.PATH).orEmpty(),
    udc = getString(ConfigurationProtocol.UDC).orEmpty(),
    descriptors = values(ConfigurationProtocol.DESCRIPTORS),
    strings = values(ConfigurationProtocol.STRINGS),
    configurations = BundleCompat.getParcelableArrayList(
        this,
        ConfigurationProtocol.CONFIGURATIONS,
        Bundle::class.java,
    )
        .orEmpty()
        .map { config ->
            UsbConfigurationState(
                name = config.getString(ConfigurationProtocol.NAME).orEmpty(),
                attributes = config.values(ConfigurationProtocol.ATTRIBUTES),
                strings = config.values(ConfigurationProtocol.STRINGS),
                links = BundleCompat.getParcelableArrayList(
                    config,
                    ConfigurationProtocol.LINKS,
                    Bundle::class.java,
                )
                    .orEmpty()
                    .map {
                        FunctionLinkState(
                            name = it.getString(ConfigurationProtocol.NAME).orEmpty(),
                            target = it.getString(ConfigurationProtocol.TARGET).orEmpty(),
                        )
                    },
            )
        },
    functions = BundleCompat.getParcelableArrayList(
        this,
        ConfigurationProtocol.FUNCTIONS,
        Bundle::class.java,
    )
        .orEmpty()
        .map {
            UsbFunctionState(
                name = it.getString(ConfigurationProtocol.NAME).orEmpty(),
                attributes = it.values(ConfigurationProtocol.ATTRIBUTES),
                health = it.toFunctionHealth(),
                identity = it.toFunctionIdentity(),
            )
        },
)

private fun Bundle.toFunctionIdentity(): FunctionIdentity? {
    val bootId = getString(me.bocheng.gadgetlab.function.FunctionProtocol.FUNCTION_BOOT_ID)
        .orEmpty()
    val inode = getLong(me.bocheng.gadgetlab.function.FunctionProtocol.FUNCTION_INODE, -1L)
    return if (bootId.isBlank() || inode < 0L) null else FunctionIdentity(bootId, inode)
}

private fun Bundle.toFunctionHealth(): FunctionHealth? {
    val rawStatus = getString(FunctionHealthProtocol.STATUS) ?: return null
    return FunctionHealth(
        status = runCatching { FunctionHealthStatus.valueOf(rawStatus) }
            .getOrDefault(FunctionHealthStatus.UNKNOWN),
        summary = getString(FunctionHealthProtocol.SUMMARY).orEmpty(),
        details = getStringArrayList(FunctionHealthProtocol.DETAILS).orEmpty(),
    )
}

private fun Bundle.values(key: String): List<ConfigurationValue> =
    BundleCompat.getParcelableArrayList(this, key, Bundle::class.java).orEmpty().map {
        ConfigurationValue(
            label = it.getString(ConfigurationProtocol.LABEL).orEmpty(),
            value = it.getString(ConfigurationProtocol.VALUE).orEmpty(),
        )
    }

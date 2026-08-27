package me.bocheng.gadgetlab.function.adb

import me.bocheng.gadgetlab.function.FunctionHealth
import me.bocheng.gadgetlab.function.FunctionHealthStatus
import me.bocheng.gadgetlab.function.FunctionDefinition
import me.bocheng.gadgetlab.function.FunctionType

object AdbFunction : FunctionDefinition {
    const val INSTANCE_NAME = "ffs.adb"
    override val type = FunctionType.ADB
    override val defaultAttributes: Map<String, String> = emptyMap()

    override fun matches(instanceName: String): Boolean = instanceName == INSTANCE_NAME

    fun assessHealth(inputs: AdbHealthInputs): FunctionHealth {
        val details = listOf(
            "Composition: ${if (inputs.linked) "linked" else "not linked"}",
            "adbd: ${if (inputs.adbdRunning) "running" else "stopped"}",
            "FunctionFS endpoints: ${formatEndpoints(inputs.presentEndpoints)} present",
            "Endpoints open by adbd: ${formatEndpoints(inputs.openEndpoints)}",
        )
        if (!inputs.linked) {
            return FunctionHealth(
                status = FunctionHealthStatus.INACTIVE,
                summary = "Not in a gadget configuration",
                details = details,
            )
        }

        val missing = buildList {
            if (!inputs.adbdRunning) add("adbd is stopped")

            val missingEndpoints = EXPECTED_ENDPOINTS - inputs.presentEndpoints
            if (missingEndpoints.isNotEmpty()) {
                add("missing FunctionFS endpoints: ${formatEndpoints(missingEndpoints)}")
            }

            val closedEndpoints = EXPECTED_ENDPOINTS - inputs.openEndpoints
            if (closedEndpoints.isNotEmpty()) {
                add("FunctionFS endpoints are not open by adbd: ${formatEndpoints(closedEndpoints)}")
            }
        }
        if (missing.isNotEmpty()) {
            return FunctionHealth(
                status = FunctionHealthStatus.UNHEALTHY,
                summary = missing.joinToString(),
                details = details,
            )
        }

        return FunctionHealth(
            status = FunctionHealthStatus.HEALTHY,
            summary = "ADB FunctionFS is active",
            details = details,
        )
    }

    private fun formatEndpoints(endpoints: Set<String>): String =
        endpoints.sorted().joinToString().ifEmpty { "none" }

    val EXPECTED_ENDPOINTS: Set<String> = (0..2).mapTo(linkedSetOf()) { "ep$it" }
}

data class AdbHealthInputs(
    val linked: Boolean,
    val adbdRunning: Boolean,
    val presentEndpoints: Set<String>,
    val openEndpoints: Set<String>,
)

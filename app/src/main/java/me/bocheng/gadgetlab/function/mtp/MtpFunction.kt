package me.bocheng.gadgetlab.function.mtp

import me.bocheng.gadgetlab.function.FunctionDefinition
import me.bocheng.gadgetlab.function.FunctionHealth
import me.bocheng.gadgetlab.function.FunctionHealthStatus
import me.bocheng.gadgetlab.function.FunctionType

object MtpFunction : FunctionDefinition {
    const val INSTANCE_NAME = "ffs.mtp"

    override val type = FunctionType.MTP
    override val defaultAttributes: Map<String, String> = emptyMap()

    override fun matches(instanceName: String): Boolean = instanceName == INSTANCE_NAME

    fun assessHealth(inputs: MtpHealthInputs): FunctionHealth {
        val details = listOf(
            "Composition: ${if (inputs.linked) "linked" else "not linked"}",
            "MtpService: ${if (inputs.serviceRunning) "running" else "stopped"}",
            "FunctionFS endpoints: ${formatEndpoints(inputs.presentEndpoints)} present",
            "Open FunctionFS endpoints: ${formatEndpoints(inputs.openEndpoints)}",
        )
        if (!inputs.linked) {
            return FunctionHealth(
                status = FunctionHealthStatus.INACTIVE,
                summary = "Not in a gadget configuration",
                details = details,
            )
        }

        val missing = buildList {
            if (!inputs.serviceRunning) add("MtpService is stopped")

            val missingEndpoints = EXPECTED_ENDPOINTS - inputs.presentEndpoints
            if (missingEndpoints.isNotEmpty()) {
                add("missing FunctionFS endpoints: ${formatEndpoints(missingEndpoints)}")
            }

            val closedEndpoints = EXPECTED_ENDPOINTS - inputs.openEndpoints
            if (closedEndpoints.isNotEmpty()) {
                add("FunctionFS endpoints are not open: ${formatEndpoints(closedEndpoints)}")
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
            summary = "MTP FunctionFS service is active",
            details = details,
        )
    }

    private fun formatEndpoints(endpoints: Set<String>): String =
        endpoints.sorted().joinToString().ifEmpty { "none" }

    val EXPECTED_ENDPOINTS: Set<String> = (0..3).mapTo(linkedSetOf()) { "ep$it" }
}

data class MtpHealthInputs(
    val linked: Boolean,
    val serviceRunning: Boolean,
    val presentEndpoints: Set<String>,
    val openEndpoints: Set<String>,
)

package me.bocheng.gadgetlab.root.function.adb

import android.system.Os
import me.bocheng.gadgetlab.function.adb.AdbFunction
import java.io.File

internal data class AdbRuntimeState(
    val adbdRunning: Boolean,
    val presentEndpoints: Set<String>,
    val openEndpoints: Set<String>,
)

internal object AdbHealthProbe {
    private const val PROC_ROOT = "/proc"
    private const val FUNCTION_FS_DIRECTORY = "/dev/usb-ffs/adb"

    fun capture(): AdbRuntimeState {
        val adbdProcesses = findAdbdProcesses()
        val expectedPaths = AdbFunction.EXPECTED_ENDPOINTS.associateWith { endpoint ->
            "$FUNCTION_FS_DIRECTORY/$endpoint"
        }
        return AdbRuntimeState(
            adbdRunning = adbdProcesses.isNotEmpty(),
            presentEndpoints = expectedPaths
                .filterValues { File(it).exists() }
                .keys,
            openEndpoints = findOpenEndpoints(adbdProcesses, expectedPaths),
        )
    }

    private fun findAdbdProcesses(): List<File> =
        File(PROC_ROOT).listFiles()
            .orEmpty()
            .filter { processDirectory ->
                processDirectory.name.all(Char::isDigit) &&
                    File(processDirectory, "comm").readValue() == "adbd"
            }

    private fun findOpenEndpoints(
        adbdProcesses: List<File>,
        expectedPaths: Map<String, String>,
    ): Set<String> {
        val endpointByPath = expectedPaths.entries.associate { (endpoint, path) ->
            path to endpoint
        }
        val openEndpoints = linkedSetOf<String>()
        adbdProcesses.forEach { processDirectory ->
            File(processDirectory, "fd").listFiles().orEmpty().forEach { descriptor ->
                val target = runCatching { Os.readlink(descriptor.path) }.getOrNull()
                endpointByPath[target]?.let(openEndpoints::add)
            }
        }
        return openEndpoints
    }

    private fun File.readValue(): String = runCatching {
        bufferedReader().use { it.readLine() }.orEmpty().trim()
    }.getOrDefault("")
}

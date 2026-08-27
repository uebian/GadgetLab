package me.bocheng.gadgetlab.root.function.mtp

import android.system.Os
import me.bocheng.gadgetlab.function.mtp.MtpFunction
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

internal data class MtpRuntimeState(
    val serviceRunning: Boolean,
    val presentEndpoints: Set<String>,
    val openEndpoints: Set<String>,
)

internal object MtpHealthProbe {
    private const val MTP_SERVICE_COMPONENT = "com.android.mtp/.MtpService"
    private const val FUNCTION_FS_DIRECTORY = "/dev/usb-ffs/mtp"
    private const val COMMAND_TIMEOUT_SECONDS = 2L
    private const val MAX_DUMPSYS_LINES = 512

    fun capture(): MtpRuntimeState {
        val expectedPaths = MtpFunction.EXPECTED_ENDPOINTS.associateWith { endpoint ->
            "$FUNCTION_FS_DIRECTORY/$endpoint"
        }
        return MtpRuntimeState(
            serviceRunning = isMtpServiceRunning(),
            presentEndpoints = expectedPaths
                .filterValues { File(it).exists() }
                .keys,
            openEndpoints = findOpenEndpoints(expectedPaths),
        )
    }

    private fun isMtpServiceRunning(): Boolean {
        val processRef = AtomicReference<Process?>()
        val executor = Executors.newSingleThreadExecutor()
        val task = executor.submit<Boolean> {
            val process = ProcessBuilder(
                "/system/bin/dumpsys",
                "activity",
                "services",
                MTP_SERVICE_COMPONENT,
            ).redirectErrorStream(true).start()
            processRef.set(process)
            process.inputStream.bufferedReader().useLines { lines ->
                lines.take(MAX_DUMPSYS_LINES).any { line ->
                    line.contains("ServiceRecord{") && line.contains(MTP_SERVICE_COMPONENT)
                }
            }
        }

        return try {
            task.get(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (_: Exception) {
            false
        } finally {
            processRef.get()?.destroy()
            task.cancel(true)
            executor.shutdownNow()
        }
    }

    private fun findOpenEndpoints(expectedPaths: Map<String, String>): Set<String> {
        val endpointByPath = expectedPaths.entries.associate { (endpoint, path) ->
            path to endpoint
        }
        val openEndpoints = linkedSetOf<String>()
        File("/proc").listFiles().orEmpty().forEach { processDirectory ->
            if (!processDirectory.name.all(Char::isDigit)) return@forEach
            File(processDirectory, "fd").listFiles().orEmpty().forEach { descriptor ->
                val target = runCatching { Os.readlink(descriptor.path) }.getOrNull()
                endpointByPath[target]?.let(openEndpoints::add)
            }
            if (openEndpoints.size == endpointByPath.size) return openEndpoints
        }
        return openEndpoints
    }
}

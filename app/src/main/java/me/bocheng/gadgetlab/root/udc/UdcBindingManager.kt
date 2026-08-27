package me.bocheng.gadgetlab.root.udc

import android.os.Bundle
import android.system.Os
import android.system.OsConstants
import me.bocheng.gadgetlab.configuration.ConfigurationProtocol
import java.io.File

internal object UdcBindingManager {
    private const val FUNCTION_FS_ROOT = "/dev/usb-ffs"
    private const val FUNCTION_FS_READY_TIMEOUT_MILLIS = 5_000L

    fun setBinding(request: Bundle, configFsRoot: File?): Bundle = runCatching {
        val root = configFsRoot
            ?: error("USB gadget ConfigFS is unavailable")
        val gadgetName = request.getString(ConfigurationProtocol.REQUEST_GADGET).orEmpty()
        val requestedUdc = request.getString(ConfigurationProtocol.REQUEST_UDC).orEmpty()
        requireSafeName(gadgetName, "gadget")
        if (requestedUdc.isNotBlank()) requireSafeName(requestedUdc, "UDC")

        val gadget = File(root, gadgetName)
        require(gadget.isDirectory) { "Gadget $gadgetName does not exist" }
        val availableUdcNames = UdcAccess.availableNames()
        if (requestedUdc.isNotBlank()) {
            require(requestedUdc in availableUdcNames) { "UDC $requestedUdc is unavailable" }
            val owner = root.children()
                .filter(File::isDirectory)
                .firstOrNull {
                    it.name != gadgetName && currentBinding(it) == requestedUdc
                }
            require(owner == null) { "UDC $requestedUdc is already bound to ${owner?.name}" }
            require(gadget.hasLinkedFunctions()) {
                "Gadget $gadgetName has no linked functions to activate"
            }
        }

        val previousUdc = currentBinding(gadget)
        if (previousUdc != requestedUdc) {
            try {
                unbind(gadget)
                if (requestedUdc.isNotBlank()) bind(gadget, requestedUdc)
            } catch (failure: Throwable) {
                runCatching {
                    unbind(gadget)
                    if (previousUdc.isNotBlank() && previousUdc in availableUdcNames) {
                        bind(gadget, previousUdc)
                    }
                }.onFailure { rollback -> failure.addSuppressed(rollback) }
                throw failure
            }
        }

        Bundle().apply {
            putBoolean(ConfigurationProtocol.RESULT_SUCCESS, true)
        }
    }.getOrElse { error ->
        Bundle().apply {
            putBoolean(ConfigurationProtocol.RESULT_SUCCESS, false)
            putString(
                ConfigurationProtocol.RESULT_ERROR,
                error.message ?: "Unable to change the UDC binding",
            )
        }
    }

    fun currentBinding(gadget: File): String = File(gadget, "UDC").readValue()

    fun unbind(gadget: File) {
        val udcFile = File(gadget, "UDC")
        if (udcFile.readValue().isBlank()) return
        udcFile.writeConfigValue("")
        check(udcFile.readValue().isBlank()) { "Unable to unbind ${gadget.name}" }
    }

    fun bind(gadget: File, udcName: String) {
        val udcFile = File(gadget, "UDC")
        val instances = functionFsInstances(gadget)
        val deadline = System.currentTimeMillis() + FUNCTION_FS_READY_TIMEOUT_MILLIS
        var lastFailure: Throwable? = null

        do {
            val endpointsReady = instances.all { File(FUNCTION_FS_ROOT, "$it/ep0").exists() }
            if (endpointsReady) {
                val attempt = runCatching {
                    udcFile.writeConfigValue(udcName)
                    check(udcFile.readValue() == udcName) {
                        "The kernel did not retain the requested binding"
                    }
                }
                if (attempt.isSuccess) return
                lastFailure = attempt.exceptionOrNull()
                if (instances.isEmpty()) throw checkNotNull(lastFailure)
            }
            if (System.currentTimeMillis() >= deadline) break
            Thread.sleep(50)
        } while (true)

        val detail = lastFailure?.message?.let { ": $it" }.orEmpty()
        error("Unable to bind ${gadget.name} to $udcName within 5 seconds$detail")
    }

    private fun functionFsInstances(gadget: File): List<String> =
        File(gadget, "configs").children()
            .filter(File::isDirectory)
            .flatMap { configuration ->
                configuration.children().filter { it.isSymbolicLink() }
            }
            .mapNotNull { link ->
                val targetName = runCatching { File(Os.readlink(link.path)).name }.getOrNull()
                targetName?.takeIf { it.startsWith("ffs.") }?.removePrefix("ffs.")
            }
            .distinct()

    private fun File.hasLinkedFunctions(): Boolean =
        File(this, "configs").children()
            .filter(File::isDirectory)
            .any { configuration ->
                configuration.children().any { it.isSymbolicLink() }
            }

    private fun File.children(): List<File> =
        listFiles()?.sortedBy(File::getName).orEmpty()

    private fun File.isSymbolicLink(): Boolean =
        runCatching { OsConstants.S_ISLNK(Os.lstat(path).st_mode) }.getOrDefault(false)

    private fun File.readValue(): String = runCatching {
        bufferedReader().use { it.readLine() }.orEmpty().trim()
    }.getOrDefault("")

    private fun File.writeConfigValue(value: String) {
        val payload = if (value.isEmpty()) {
            byteArrayOf('\n'.code.toByte())
        } else {
            value.toByteArray(Charsets.UTF_8)
        }
        outputStream().use { it.write(payload) }
    }

    private fun requireSafeName(value: String, kind: String) {
        require(
            value.isNotBlank() &&
                value.none { it == '/' || it == '\u0000' } &&
                value != "." &&
                value != "..",
        ) { "Invalid $kind name" }
    }
}

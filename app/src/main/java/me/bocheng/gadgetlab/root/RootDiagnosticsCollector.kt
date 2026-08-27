package me.bocheng.gadgetlab.root

import android.os.Build
import android.os.Bundle
import android.os.Process
import android.system.Os
import android.system.OsConstants
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SECTION_CONFIGFS
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SECTION_DEVICE
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SECTION_FUNCTIONFS
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SECTION_SECURITY
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SECTION_SESSION
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SECTION_UDC
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SEVERITY_ERROR
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SEVERITY_GOOD
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SEVERITY_NORMAL
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol.SEVERITY_WARNING
import me.bocheng.gadgetlab.root.udc.UdcAccess
import me.bocheng.gadgetlab.root.udc.UdcBindingManager
import java.io.File

internal object RootDiagnosticsCollector {

    private const val PROC_MOUNTS = "/proc/self/mounts"
    private const val CONFIGFS_TYPE = "configfs"
    private const val USB_GADGET_DIRECTORY = "usb_gadget"
    private const val FUNCTIONFS_ROOT = "/dev/usb-ffs"
    private const val MAX_LIST_ITEMS = 24

    fun collect(): Bundle {
        val entries = arrayListOf<Bundle>()
        val warnings = arrayListOf<String>()

        fun add(
            section: String,
            label: String,
            value: String,
            severity: String = SEVERITY_NORMAL,
        ) {
            entries += DiagnosticProtocol.entry(section, label, value, severity)
        }

        add(SECTION_SESSION, "Service", "Connected", SEVERITY_GOOD)
        add(SECTION_SESSION, "Process ID", Process.myPid().toString())
        add(
            SECTION_SESSION,
            "Effective UID",
            Process.myUid().toString(),
            if (Process.myUid() == 0) SEVERITY_GOOD else SEVERITY_ERROR,
        )
        val uname = runCatching { Os.uname() }.getOrNull()
        add(SECTION_DEVICE, "Manufacturer", Build.MANUFACTURER.orUnavailable())
        add(SECTION_DEVICE, "Model", Build.MODEL.orUnavailable())
        add(SECTION_DEVICE, "Device", Build.DEVICE.orUnavailable())
        add(
            SECTION_DEVICE,
            "Android",
            "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        )
        add(
            SECTION_DEVICE,
            "Kernel",
            uname?.let { "${it.release} (${it.machine})" }
                ?: readFirstLine("/proc/sys/kernel/osrelease").orUnavailable(),
        )

        collectUdcs(::add, warnings)
        collectConfigFs(::add, warnings)
        collectFunctionFs(::add, warnings)
        collectSelinux(::add)

        return Bundle().apply {
            putLong(DiagnosticProtocol.KEY_CAPTURED_AT, System.currentTimeMillis())
            putParcelableArrayList(DiagnosticProtocol.KEY_ENTRIES, entries)
            putStringArrayList(DiagnosticProtocol.KEY_WARNINGS, warnings)
        }
    }

    private fun collectUdcs(
        add: (String, String, String, String) -> Unit,
        warnings: MutableList<String>,
    ) {
        val collection = UdcAccess.capture()
        val controllers = collection.controllers
        add(
            SECTION_UDC,
            "Controllers",
            controllers.map { it.name }.compactList(),
            if (controllers.isEmpty()) SEVERITY_WARNING else SEVERITY_GOOD,
        )

        controllers.take(MAX_LIST_ITEMS).forEach { controller ->
            add(
                SECTION_UDC,
                "${controller.name} state",
                controller.state.orUnavailable(),
                when (controller.state) {
                    "", "not attached" -> SEVERITY_WARNING
                    else -> SEVERITY_GOOD
                },
            )
            add(
                SECTION_UDC,
                "${controller.name} speed",
                listOfNotNull(
                    controller.currentSpeed.takeIf(String::isNotBlank),
                    controller.maximumSpeed
                        .takeIf(String::isNotBlank)
                        ?.let { "max $it" },
                )
                    .joinToString(" · ")
                    .orUnavailable(),
                SEVERITY_NORMAL,
            )
        }

        if (!collection.rootExists) {
            warnings += "${collection.rootPath} does not exist."
        }
    }

    private fun collectConfigFs(
        add: (String, String, String, String) -> Unit,
        warnings: MutableList<String>,
    ) {
        val configFsMounts = findMountPoints(CONFIGFS_TYPE)
        val root = configFsMounts
            .asSequence()
            .map { File(it, USB_GADGET_DIRECTORY) }
            .firstOrNull(File::isDirectory)
        val gadgets = root?.safeChildren().orEmpty().filter(File::isDirectory)
        add(
            SECTION_CONFIGFS,
            "Gadget root",
            when {
                root == null -> "Not present"
                !root.canRead() -> "Present, not readable"
                else -> root.path
            },
            when {
                root == null || !root.canRead() -> SEVERITY_WARNING
                else -> SEVERITY_GOOD
            },
        )
        add(
            SECTION_CONFIGFS,
            "Gadgets",
            gadgets.namesOrNone(),
            if (gadgets.isEmpty()) SEVERITY_WARNING else SEVERITY_NORMAL,
        )

        gadgets.take(MAX_LIST_ITEMS).forEach { gadget ->
            add(
                SECTION_CONFIGFS,
                "${gadget.name} bound UDC",
                UdcBindingManager.currentBinding(gadget).orUnavailable(),
                SEVERITY_NORMAL,
            )
            add(
                SECTION_CONFIGFS,
                "${gadget.name} functions",
                File(gadget, "functions").safeChildren().namesOrNone(),
                SEVERITY_NORMAL,
            )

            val links = File(gadget, "configs")
                .safeChildren()
                .flatMap { configuration ->
                    configuration.safeChildren()
                        .filter(::isSymbolicLink)
                        .map { "${configuration.name}/${it.name}" }
                }
            add(
                SECTION_CONFIGFS,
                "${gadget.name} config links",
                links.compactList(),
                SEVERITY_NORMAL,
            )
        }

        if (root == null) {
            warnings += if (configFsMounts.isEmpty()) {
                "ConfigFS is not mounted."
            } else {
                "ConfigFS is mounted, but USB gadget support is unavailable."
            }
        }
    }

    private fun findMountPoints(fileSystemType: String): List<File> = runCatching {
        File(PROC_MOUNTS).useLines { lines ->
            lines.mapNotNull { line ->
                val fields = line.split(' ')
                if (fields.size < 3 || fields[2] != fileSystemType) {
                    return@mapNotNull null
                }
                File(decodeMountField(fields[1]))
            }.toList()
        }
    }.getOrDefault(emptyList())

    private fun decodeMountField(value: String): String = value
        .replace("\\040", " ")
        .replace("\\011", "\t")
        .replace("\\012", "\n")
        .replace("\\134", "\\")

    private fun collectFunctionFs(
        add: (String, String, String, String) -> Unit,
        warnings: MutableList<String>,
    ) {
        val root = File(FUNCTIONFS_ROOT)
        val endpoints = root.safeChildren()
        add(
            SECTION_FUNCTIONFS,
            "Endpoint root",
            if (root.exists()) "Present" else "Not present",
            if (root.exists()) SEVERITY_GOOD else SEVERITY_WARNING,
        )
        add(
            SECTION_FUNCTIONFS,
            "Instances",
            endpoints.namesOrNone(),
            if (endpoints.isEmpty()) SEVERITY_WARNING else SEVERITY_NORMAL,
        )
        endpoints.take(MAX_LIST_ITEMS).forEach { endpoint ->
            add(
                SECTION_FUNCTIONFS,
                endpoint.name,
                "${endpoint.safeChildren().size} endpoint nodes",
                SEVERITY_NORMAL,
            )
        }

        if (!root.exists()) {
            warnings += "$FUNCTIONFS_ROOT does not exist."
        }
    }

    private fun collectSelinux(add: (String, String, String, String) -> Unit) {
        val enforce = readFirstLine("/sys/fs/selinux/enforce")
        val value = when (enforce) {
            "1" -> "Enforcing"
            "0" -> "Permissive"
            else -> "Unavailable"
        }
        add(
            SECTION_SECURITY,
            "SELinux",
            value,
            when (enforce) {
                "1" -> SEVERITY_GOOD
                "0" -> SEVERITY_WARNING
                else -> SEVERITY_WARNING
            },
        )
    }

    private fun readFirstLine(path: String): String? = runCatching {
        File(path).bufferedReader().use { it.readLine() }
            ?.trim()
            ?.takeIf(String::isNotBlank)
    }.getOrNull()

    private fun File.safeChildren(): List<File> =
        runCatching { listFiles()?.sortedBy(File::getName).orEmpty() }.getOrDefault(emptyList())

    private fun isSymbolicLink(file: File): Boolean = runCatching {
        OsConstants.S_ISLNK(Os.lstat(file.path).st_mode)
    }.getOrDefault(false)

    private fun List<File>.namesOrNone(): String =
        map(File::getName).compactList()

    private fun List<String>.compactList(): String {
        if (isEmpty()) return "None"
        val displayed = take(MAX_LIST_ITEMS)
        val suffix = if (size > displayed.size) " … (+${size - displayed.size})" else ""
        return displayed.joinToString(", ") + suffix
    }

    private fun String?.orUnavailable(): String =
        if (isNullOrBlank()) "Unavailable" else this
}

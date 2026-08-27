package me.bocheng.gadgetlab.root.configfs

import java.io.File

internal object ConfigFsAccess {
    private const val PROC_MOUNTS = "/proc/self/mounts"

    fun usbGadgetRoot(): File? = runCatching {
        File(PROC_MOUNTS).useLines { lines ->
            lines.mapNotNull { line ->
                val fields = line.split(' ')
                if (fields.size < 3 || fields[2] != "configfs") return@mapNotNull null
                File(decodeMountField(fields[1]), "usb_gadget")
                    .takeIf(File::isDirectory)
            }.firstOrNull()
        }
    }.getOrNull()

    private fun decodeMountField(value: String): String = value
        .replace("\\040", " ")
        .replace("\\011", "\t")
        .replace("\\012", "\n")
        .replace("\\134", "\\")
}

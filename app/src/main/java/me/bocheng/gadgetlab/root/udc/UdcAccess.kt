package me.bocheng.gadgetlab.root.udc

import java.io.File

internal data class UdcSnapshot(
    val name: String,
    val path: String,
    val state: String,
    val currentSpeed: String,
    val maximumSpeed: String,
)

internal data class UdcCollection(
    val rootPath: String,
    val rootExists: Boolean,
    val controllers: List<UdcSnapshot>,
)

internal object UdcAccess {
    private const val UDC_ROOT = "/sys/class/udc"

    fun capture(root: File = File(UDC_ROOT)): UdcCollection = UdcCollection(
        rootPath = root.path,
        rootExists = root.exists(),
        controllers = root.listFiles()
            ?.filter(File::isDirectory)
            ?.sortedBy(File::getName)
            ?.map { udc ->
                UdcSnapshot(
                    name = udc.name,
                    path = udc.path,
                    state = File(udc, "state").readValue(),
                    currentSpeed = File(udc, "current_speed").readValue(),
                    maximumSpeed = File(udc, "maximum_speed").readValue(),
                )
            }
            .orEmpty(),
    )

    fun availableNames(): Set<String> =
        capture().controllers.mapTo(linkedSetOf(), UdcSnapshot::name)

    private fun File.readValue(): String = runCatching {
        bufferedReader().use { it.readLine() }.orEmpty().trim()
    }.getOrDefault("")
}

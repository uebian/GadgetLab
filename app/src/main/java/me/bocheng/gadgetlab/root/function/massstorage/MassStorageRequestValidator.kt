package me.bocheng.gadgetlab.root.function.massstorage

import me.bocheng.gadgetlab.function.massstorage.MassStorageFunction
import me.bocheng.gadgetlab.root.function.FunctionRequestValidator
import java.io.File

internal object MassStorageRequestValidator : FunctionRequestValidator {
    private const val MAX_PATH_LENGTH = 4096

    override fun matches(instanceName: String): Boolean =
        MassStorageFunction.matches(instanceName)

    override fun validate(attributes: Map<String, String>): Map<String, String> {
        val rawPath = attributes.getValue(MassStorageFunction.FILE)
        require(rawPath.isNotBlank()) { "A backing-file path is required" }
        require(rawPath.length <= MAX_PATH_LENGTH && '\u0000' !in rawPath && '\n' !in rawPath) {
            "The backing-file path is invalid"
        }
        val file = File(rawPath)
        require(file.isAbsolute) { "The backing-file path must be absolute" }
        val canonical = file.canonicalFile
        require(canonical.isFile) { "The backing file does not exist or is not a regular file" }
        require(canonical.canRead()) { "The backing file is not readable by the root service" }
        require(
            listOf("/proc/", "/sys/", "/dev/", "/config/").none {
                canonical.path.startsWith(it)
            },
        ) { "Pseudo-filesystems and device nodes cannot be backing files" }
        return attributes + (MassStorageFunction.FILE to canonical.path)
    }
}

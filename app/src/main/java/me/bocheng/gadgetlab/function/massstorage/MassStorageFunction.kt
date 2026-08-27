package me.bocheng.gadgetlab.function.massstorage

import me.bocheng.gadgetlab.function.FunctionDefinition
import me.bocheng.gadgetlab.function.FunctionType

object MassStorageFunction : FunctionDefinition {
    const val INSTANCE_PREFIX = "mass_storage."
    const val GADGETLAB_INSTANCE_PREFIX = "mass_storage.gadgetlab"
    const val FILE = "lun.0/file"
    const val READ_ONLY = "lun.0/ro"
    const val CDROM = "lun.0/cdrom"
    const val REMOVABLE = "lun.0/removable"
    const val NO_FUA = "lun.0/nofua"
    const val INQUIRY = "lun.0/inquiry_string"
    const val STALL = "stall"
    const val MAX_INQUIRY_LENGTH = 28

    override val type = FunctionType.MASS_STORAGE
    override val canCreate = true
    override val allowMultiple = true
    override val defaultAttributes: Map<String, String> = linkedMapOf(
        FILE to "",
        READ_ONLY to "1",
        CDROM to "1",
        REMOVABLE to "1",
        NO_FUA to "0",
        INQUIRY to "",
        STALL to "0",
    )

    override fun matches(instanceName: String): Boolean =
        instanceName.startsWith(INSTANCE_PREFIX)

    fun nextGadgetLabInstanceName(unavailableNames: Collection<String>): String =
        generateSequence(0, Int::inc)
            .map { "$GADGETLAB_INSTANCE_PREFIX$it" }
            .first { it !in unavailableNames }

    override fun editorAttributes(observed: Map<String, String>): Map<String, String> =
        super.editorAttributes(observed).toMutableMap().apply {
            if (this[CDROM] == "1") this[READ_ONLY] = "1"
        }

    override fun validate(attributes: Map<String, String>) {
        super.validate(attributes)
        listOf(READ_ONLY, CDROM, REMOVABLE, NO_FUA, STALL).forEach { path ->
            require(attributes[path] == "0" || attributes[path] == "1") {
                "$path must be 0 or 1"
            }
        }
        require(attributes[CDROM] != "1" || attributes[READ_ONLY] == "1") {
            "CD-ROM mode requires read-only mode"
        }
        val inquiry = attributes.getValue(INQUIRY)
        require(inquiry.length <= MAX_INQUIRY_LENGTH && inquiry.all { it in ' '..'~' }) {
            "Inquiry string must contain at most $MAX_INQUIRY_LENGTH printable ASCII characters"
        }
    }

    override fun writePlan(attributes: Map<String, String>): List<Pair<String, String>> = buildList {
        add(FILE to "")
        listOf(READ_ONLY, CDROM, REMOVABLE, NO_FUA, INQUIRY, STALL).forEach { path ->
            add(path to attributes.getValue(path))
        }
        attributes.getValue(FILE).takeIf(String::isNotBlank)?.let { add(FILE to it) }
    }

    override fun releasePlan(): List<Pair<String, String>> = listOf(FILE to "")
}

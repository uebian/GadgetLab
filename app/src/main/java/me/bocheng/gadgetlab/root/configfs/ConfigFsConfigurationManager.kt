package me.bocheng.gadgetlab.root.configfs

import android.os.Bundle
import android.system.Os
import android.system.OsConstants
import androidx.core.os.BundleCompat
import me.bocheng.gadgetlab.configuration.ConfigurationProtocol
import me.bocheng.gadgetlab.configuration.FunctionIdentity
import me.bocheng.gadgetlab.function.FunctionProtocol
import me.bocheng.gadgetlab.function.FunctionRegistry
import me.bocheng.gadgetlab.function.massstorage.MassStorageFunction
import me.bocheng.gadgetlab.root.function.RootFunctionRequestValidator
import me.bocheng.gadgetlab.root.udc.UdcBindingManager
import java.io.File

internal object ConfigFsConfigurationManager {
    private const val TARGET_GADGET = "g1"
    private const val TARGET_CONFIGURATION = "b.1"
    private const val BOOT_ID_PATH = "/proc/sys/kernel/random/boot_id"

    fun snapshot(): Bundle {
        val root = ConfigFsAccess.usbGadgetRoot()
            ?: throw IllegalStateException("USB gadget ConfigFS is unavailable")
        val gadgets = root.children().filter(File::isDirectory).map(::gadgetBundle)
        return Bundle().apply {
            putLong(ConfigurationProtocol.CAPTURED_AT, System.currentTimeMillis())
            putString(ConfigurationProtocol.CONFIGFS_ROOT, root.path)
            putParcelableArrayList(ConfigurationProtocol.GADGETS, ArrayList(gadgets))
        }
    }

    fun apply(request: Bundle): Bundle = runCatching {
        val root = ConfigFsAccess.usbGadgetRoot()
            ?: error("USB gadget ConfigFS is unavailable")
        val gadgetName = request.getString(ConfigurationProtocol.REQUEST_GADGET)
            ?: TARGET_GADGET
        val configurationName =
            request.getString(ConfigurationProtocol.REQUEST_CONFIGURATION)
                ?: TARGET_CONFIGURATION
        requireSafeName(gadgetName, "gadget")
        requireSafeName(configurationName, "configuration")

        val gadget = File(root, gadgetName)
        val configuration = File(File(gadget, "configs"), configurationName)
        require(gadget.isDirectory) { "Gadget $gadgetName does not exist" }
        require(configuration.isDirectory) {
            "Configuration $configurationName does not exist"
        }

        val functionRequests = readFunctionRequests(request)
        val deletionRequests = readDeletionRequests(request)
        val desiredFunctions = functionRequests.keys
        desiredFunctions.forEach { requireSafeName(it, "function") }

        val transaction = applyTransaction(
            gadget,
            configuration,
            desiredFunctions,
            functionRequests,
            deletionRequests,
        )
        Bundle().apply {
            putBoolean(ConfigurationProtocol.RESULT_SUCCESS, true)
            putParcelableArrayList(
                FunctionProtocol.RESULT_CREATED_INSTANCES,
                ArrayList(transaction.created.map { (name, identity) ->
                    functionIdentityBundle(name, identity)
                }),
            )
            putStringArrayList(
                FunctionProtocol.RESULT_DELETED_INSTANCES,
                ArrayList(transaction.deleted),
            )
        }
    }.getOrElse { error ->
        Bundle().apply {
            putBoolean(ConfigurationProtocol.RESULT_SUCCESS, false)
            putString(
                ConfigurationProtocol.RESULT_ERROR,
                error.message ?: "Unable to apply USB configuration",
            )
        }
    }

    private fun applyTransaction(
        gadget: File,
        configuration: File,
        desiredFunctions: Set<String>,
        functionRequests: Map<String, FunctionApplyRequest>,
        deletionRequests: Map<String, FunctionIdentity>,
    ): FunctionTransactionResult {
        val functionsRoot = File(gadget, "functions")
        val previousUdc = UdcBindingManager.currentBinding(gadget)
        val previousLinks = configuration.symbolicLinks()
            .associate { it.name to Os.readlink(it.path) }
        val previouslyLinkedNames = previousLinks.values.mapTo(mutableSetOf()) { File(it).name }
        val removedNames = previouslyLinkedNames - desiredFunctions
        require(deletionRequests.keys.all { it in removedNames }) {
            "Only functions removed from this configuration can be deleted"
        }
        deletionRequests.forEach { (name, expectedIdentity) ->
            val definition = FunctionRegistry.definitionFor(name)
            require(definition?.canCreate == true) { "Function $name cannot be deleted" }
            require(name.startsWith(MassStorageFunction.GADGETLAB_INSTANCE_PREFIX)) {
                "Function $name is outside GadgetLab's managed namespace"
            }
            val function = File(functionsRoot, name)
            require(function.isDirectory) { "Function $name does not exist" }
            require(function.identity() == expectedIdentity) {
                "Function $name no longer matches its GadgetLab ownership record"
            }
        }
        val managedNames = (functionRequests.keys + previouslyLinkedNames).filterTo(mutableSetOf()) {
            FunctionRegistry.definitionFor(it)?.writableAttributes?.isNotEmpty() == true
        }
        val existingNames = managedNames.filterTo(mutableSetOf()) {
            File(functionsRoot, it).isDirectory
        }
        val previousAttributes = existingNames.associateWith { name ->
            val definition = checkNotNull(FunctionRegistry.definitionFor(name))
            readFunctionAttributes(File(functionsRoot, name), definition.writableAttributes)
        }
        val createdNames = linkedSetOf<String>()
        val deletedNames = linkedSetOf<String>()

        try {
            UdcBindingManager.unbind(gadget)
            configuration.symbolicLinks().forEach {
                check(it.delete()) { "Unable to remove function link ${it.name}" }
            }

            functionRequests.forEach { (name, request) ->
                val definition = FunctionRegistry.definitionFor(name)
                if (definition == null) {
                    require(!request.createInstance) { "Function $name cannot be created" }
                    return@forEach
                }
                val function = File(functionsRoot, name)
                if (!function.exists()) {
                    require(request.createInstance) {
                        "Function $name disappeared before the configuration was applied"
                    }
                    require(definition.canCreate) { "Function $name is unavailable" }
                    require(name.startsWith(MassStorageFunction.GADGETLAB_INSTANCE_PREFIX)) {
                        "New function $name is outside GadgetLab's managed namespace"
                    }
                    if (!function.mkdir()) {
                        error("Unable to create $name")
                    }
                    createdNames += name
                } else {
                    require(!request.createInstance) { "Function $name already exists" }
                }
                if (request.attributes.isNotEmpty()) {
                    writeFunctionAttributes(function, name, request.attributes)
                }
            }
            removedNames.forEach { name ->
                val function = File(functionsRoot, name)
                val definition = FunctionRegistry.definitionFor(name)
                if (function.isDirectory && definition != null) {
                    executeWritePlan(function, definition.releasePlan())
                }
            }
            deletionRequests.forEach { (name, expectedIdentity) ->
                val function = File(functionsRoot, name)
                require(!gadget.referencesFunction(name)) {
                    "Function $name is still linked by another configuration"
                }
                require(function.identity() == expectedIdentity) {
                    "Function $name changed before it could be deleted"
                }
                check(function.delete()) { "Unable to delete function $name" }
                deletedNames += name
            }

            desiredFunctions.sorted().forEachIndexed { index, functionName ->
                val function = File(functionsRoot, functionName)
                require(function.isDirectory) { "Function $functionName is unavailable" }
                Os.symlink(function.path, File(configuration, "function$index").path)
            }
            if (previousUdc.isNotBlank() && desiredFunctions.isNotEmpty()) {
                UdcBindingManager.bind(gadget, previousUdc)
            }
            return FunctionTransactionResult(
                created = createdNames.associateWith { name ->
                    File(functionsRoot, name).identity()
                },
                deleted = deletedNames,
            )
        } catch (failure: Throwable) {
            runCatching {
                UdcBindingManager.unbind(gadget)
                configuration.symbolicLinks().forEach {
                    check(it.delete()) { "Unable to remove function link ${it.name}" }
                }
                deletedNames.forEach { name ->
                    val function = File(functionsRoot, name)
                    if (!function.isDirectory) {
                        check(function.mkdir()) { "Unable to restore function $name" }
                    }
                }
                previousAttributes.forEach { (name, attributes) ->
                    writeFunctionAttributes(File(functionsRoot, name), name, attributes)
                }
                previousLinks.forEach { (name, target) ->
                    Os.symlink(target, File(configuration, name).path)
                }
                createdNames.forEach { name ->
                    val function = File(functionsRoot, name)
                    if (function.isDirectory) {
                        FunctionRegistry.definitionFor(name)?.let { definition ->
                            executeWritePlan(function, definition.releasePlan())
                        }
                        function.delete()
                    }
                }
                if (previousUdc.isNotBlank()) UdcBindingManager.bind(gadget, previousUdc)
            }.onFailure { rollback -> failure.addSuppressed(rollback) }
            throw failure
        }
    }

    private fun readFunctionRequests(
        request: Bundle,
    ): Map<String, FunctionApplyRequest> {
        val result = linkedMapOf<String, FunctionApplyRequest>()
        BundleCompat.getParcelableArrayList(
            request,
            FunctionProtocol.INSTANCES,
            Bundle::class.java,
        )
            .orEmpty()
            .forEach { instance ->
                val name = instance.getString(FunctionProtocol.INSTANCE_NAME).orEmpty()
                requireSafeName(name, "function")
                val attributes = linkedMapOf<String, String>()
                BundleCompat.getParcelableArrayList(
                    instance,
                    FunctionProtocol.ATTRIBUTES,
                    Bundle::class.java,
                )
                    .orEmpty()
                    .forEach { attribute ->
                        val path = attribute.getString(FunctionProtocol.ATTRIBUTE_PATH).orEmpty()
                        val value = attribute.getString(FunctionProtocol.ATTRIBUTE_VALUE).orEmpty()
                        require(attributes.put(path, value) == null) {
                            "Duplicate attribute $path for $name"
                        }
                    }
                require(
                    result.put(
                        name,
                        FunctionApplyRequest(
                            attributes = RootFunctionRequestValidator.validate(name, attributes),
                            createInstance = instance.getBoolean(FunctionProtocol.CREATE_INSTANCE),
                        ),
                    ) == null,
                ) {
                    "Duplicate function request for $name"
                }
            }
        return result
    }

    private fun readDeletionRequests(request: Bundle): Map<String, FunctionIdentity> {
        val result = linkedMapOf<String, FunctionIdentity>()
        BundleCompat.getParcelableArrayList(
            request,
            FunctionProtocol.DELETE_OWNED_INSTANCES,
            Bundle::class.java,
        )
            .orEmpty()
            .forEach { deletion ->
                val name = deletion.getString(FunctionProtocol.INSTANCE_NAME).orEmpty()
                val identity = FunctionIdentity(
                    bootId = deletion.getString(FunctionProtocol.EXPECTED_BOOT_ID).orEmpty(),
                    inode = deletion.getLong(FunctionProtocol.EXPECTED_INODE, -1L),
                )
                requireSafeName(name, "function")
                require(identity.bootId.isNotBlank() && identity.inode >= 0L) {
                    "Function $name has an invalid ownership identity"
                }
                require(result.put(name, identity) == null) {
                    "Duplicate deletion request for $name"
                }
            }
        return result
    }

    private fun gadgetBundle(gadget: File) = Bundle().apply {
        putString(ConfigurationProtocol.NAME, gadget.name)
        putString(ConfigurationProtocol.PATH, gadget.path)
        putString(ConfigurationProtocol.UDC, UdcBindingManager.currentBinding(gadget))
        putParcelableArrayList(
            ConfigurationProtocol.DESCRIPTORS,
            values(gadget, listOf(
                "idVendor", "idProduct", "bcdUSB", "bcdDevice",
                "bDeviceClass", "bDeviceSubClass", "bDeviceProtocol",
            )),
        )
        putParcelableArrayList(
            ConfigurationProtocol.STRINGS,
            stringDirectoryValues(File(gadget, "strings")),
        )
        putParcelableArrayList(
            ConfigurationProtocol.CONFIGURATIONS,
            ArrayList(File(gadget, "configs").children().filter(File::isDirectory).map(::configBundle)),
        )
        putParcelableArrayList(
            ConfigurationProtocol.FUNCTIONS,
            ArrayList(
                File(gadget, "functions").children().filter(File::isDirectory).map {
                    functionBundle(it)
                },
            ),
        )
    }

    private fun configBundle(configuration: File) = Bundle().apply {
        putString(ConfigurationProtocol.NAME, configuration.name)
        putParcelableArrayList(
            ConfigurationProtocol.ATTRIBUTES,
            values(configuration, listOf("bmAttributes", "MaxPower")),
        )
        putParcelableArrayList(
            ConfigurationProtocol.STRINGS,
            stringDirectoryValues(File(configuration, "strings")),
        )
        putParcelableArrayList(
            ConfigurationProtocol.LINKS,
            ArrayList(configuration.symbolicLinks().map {
                Bundle().apply {
                    putString(ConfigurationProtocol.NAME, it.name)
                    putString(ConfigurationProtocol.TARGET, File(Os.readlink(it.path)).name)
                }
            }),
        )
    }

    private fun functionBundle(function: File) = Bundle().apply {
        putString(ConfigurationProtocol.NAME, function.name)
        val identity = function.identity()
        putString(FunctionProtocol.FUNCTION_BOOT_ID, identity.bootId)
        putLong(FunctionProtocol.FUNCTION_INODE, identity.inode)
        putParcelableArrayList(
            ConfigurationProtocol.ATTRIBUTES,
            functionAttributeValues(function),
        )
    }

    private fun functionAttributeValues(root: File): ArrayList<Bundle> {
        val result = arrayListOf<Bundle>()

        fun visit(directory: File, prefix: String) {
            directory.children().forEach { child ->
                if (child.isSymbolicLink()) return@forEach
                val relativePath = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                when {
                    child.isFile -> result += valueBundle(relativePath, child.readValue())
                    child.isDirectory -> visit(child, relativePath)
                }
            }
        }

        visit(root, "")
        return result
    }

    private fun values(root: File, names: List<String>) = ArrayList(
        names.mapNotNull { name ->
            File(root, name).takeIf(File::exists)?.let { valueBundle(name, it.readValue()) }
        },
    )

    private fun stringDirectoryValues(root: File): ArrayList<Bundle> {
        val result = arrayListOf<Bundle>()
        root.children().filter(File::isDirectory).forEach { language ->
            language.children().filter(File::isFile).forEach {
                result += valueBundle("${language.name}/${it.name}", it.readValue())
            }
        }
        return result
    }

    private fun valueBundle(label: String, value: String) = Bundle().apply {
        putString(ConfigurationProtocol.LABEL, label)
        putString(ConfigurationProtocol.VALUE, value)
    }

    private fun functionIdentityBundle(name: String, identity: FunctionIdentity) = Bundle().apply {
        putString(FunctionProtocol.INSTANCE_NAME, name)
        putString(FunctionProtocol.FUNCTION_BOOT_ID, identity.bootId)
        putLong(FunctionProtocol.FUNCTION_INODE, identity.inode)
    }

    private fun readFunctionAttributes(
        function: File,
        paths: Set<String>,
    ): Map<String, String> = paths.associateWith { path ->
        File(function, path).readValue()
    }

    private fun writeFunctionAttributes(
        function: File,
        instanceName: String,
        attributes: Map<String, String>,
    ) {
        val definition = checkNotNull(FunctionRegistry.definitionFor(instanceName))
        executeWritePlan(function, definition.writePlan(attributes))
    }

    private fun executeWritePlan(function: File, plan: List<Pair<String, String>>) {
        plan.forEach { (path, value) ->
            File(function, path).writeConfigValue(value)
        }
    }

    private fun requireSafeName(value: String, kind: String) {
        require(value.isNotBlank() && value.none { it == '/' || it == '\u0000' } && value != "." && value != "..") {
            "Invalid $kind name"
        }
    }

    private fun File.children(): List<File> =
        listFiles()?.sortedBy(File::getName).orEmpty()

    private fun File.symbolicLinks(): List<File> = children().filter {
        it.isSymbolicLink()
    }

    private fun File.isSymbolicLink(): Boolean =
        runCatching { OsConstants.S_ISLNK(Os.lstat(path).st_mode) }.getOrDefault(false)

    private fun File.referencesFunction(functionName: String): Boolean =
        File(this, "configs").children()
            .filter(File::isDirectory)
            .flatMap { it.symbolicLinks() }
            .any { link ->
                runCatching { File(Os.readlink(link.path)).name == functionName }
                    .getOrDefault(false)
            }

    private fun File.identity(): FunctionIdentity = FunctionIdentity(
        bootId = File(BOOT_ID_PATH).readValue().ifBlank {
            error("Unable to read the current boot ID")
        },
        inode = Os.lstat(path).st_ino,
    )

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

}

private data class FunctionApplyRequest(
    val attributes: Map<String, String>,
    val createInstance: Boolean,
)

private data class FunctionTransactionResult(
    val created: Map<String, FunctionIdentity>,
    val deleted: Set<String>,
)

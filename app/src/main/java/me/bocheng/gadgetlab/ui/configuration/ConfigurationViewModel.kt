package me.bocheng.gadgetlab.ui.configuration

import android.app.Application
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.bocheng.gadgetlab.GadgetLabApplication
import me.bocheng.gadgetlab.configuration.ConfigurationProtocol
import me.bocheng.gadgetlab.configuration.CurrentConfiguration
import me.bocheng.gadgetlab.configuration.GadgetConfigurationState
import me.bocheng.gadgetlab.configuration.ownership.ManagedFunctionStore
import me.bocheng.gadgetlab.configuration.ownership.PreparedOwnershipChange
import me.bocheng.gadgetlab.configuration.toCurrentConfiguration
import me.bocheng.gadgetlab.function.FunctionProtocol
import me.bocheng.gadgetlab.function.FunctionRegistry
import me.bocheng.gadgetlab.function.FunctionType
import me.bocheng.gadgetlab.function.massstorage.MassStorageFunction
import me.bocheng.gadgetlab.settings.shouldShowGadget
import me.bocheng.gadgetlab.ui.configuration.function.FunctionEditorState

class ConfigurationViewModel(application: Application) : AndroidViewModel(application) {
    private val gadgetLabApplication = application as GadgetLabApplication
    private val rootSessionManager =
        gadgetLabApplication.rootSessionManager
    private val managedFunctionStore: ManagedFunctionStore =
        gadgetLabApplication.managedFunctionStore
    private val mutableState =
        MutableStateFlow<ConfigurationUiState>(ConfigurationUiState.Loading)
    val state = mutableState.asStateFlow()
    private var refreshJob: Job? = null
    private var showNonDefaultAospGadgets = false

    init {
        viewModelScope.launch {
            gadgetLabApplication.appSettingsStore.settings.collect { settings ->
                showNonDefaultAospGadgets = settings.showNonDefaultAospGadgets
                val current = mutableState.value as? ConfigurationUiState.Ready
                if (current != null) {
                    mutableState.value = current.copy(
                        showNonDefaultAospGadgets = showNonDefaultAospGadgets,
                    )
                }
            }
        }
        refresh()
    }

    fun refresh() {
        val current = mutableState.value as? ConfigurationUiState.Ready
        if (current?.isBusy == true) return
        mutableState.value = current?.copy(isRefreshing = true) ?: ConfigurationUiState.Loading
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            runCatching {
                val service = checkNotNull(rootSessionManager.diagnosticsService) {
                    "The root service is not connected"
                }
                withContext(Dispatchers.IO) {
                    service.readConfiguration().toCurrentConfiguration()
                        .also { managedFunctionStore.reconcile(it) }
                }
            }.onSuccess(::showSnapshot).onFailure {
                mutableState.value = ConfigurationUiState.Error(
                    it.message ?: "Unable to read USB configuration",
                )
            }
        }
    }

    override fun onCleared() {
        refreshJob?.cancel()
    }

    fun addFunction(gadgetName: String, type: FunctionType) =
        updateEditor(gadgetName) { ready, editor ->
            when (type) {
                FunctionType.ADB,
                FunctionType.MTP -> {
                    val definition = FunctionRegistry.definitionFor(type)
                        ?: return@updateEditor editor
                    if (!definition.allowMultiple && editor.functionInstances.any {
                            it.type == type
                        }
                    ) {
                        return@updateEditor editor
                    }
                    val observed = ready.snapshot.gadgets
                        .firstOrNull { it.name == gadgetName }
                        ?.functions
                        ?.firstOrNull { definition.matches(it.name) }
                        ?: return@updateEditor editor
                    editor.copy(
                        functionInstances = editor.functionInstances + FunctionEditorState(
                            name = observed.name,
                            type = type,
                            attributes = definition.editorAttributes(
                                observed.attributes.associate { it.label to it.value },
                            ),
                            health = observed.health,
                        ),
                        message = null,
                    )
                }
                FunctionType.MASS_STORAGE -> {
                    val unavailableNames = buildSet {
                        addAll(editor.functionInstances.map { it.name })
                        addAll(
                            ready.snapshot.gadgets
                                .firstOrNull { it.name == gadgetName }
                                ?.functions
                                ?.map { it.name }
                                .orEmpty(),
                        )
                    }
                    val name = MassStorageFunction.nextGadgetLabInstanceName(unavailableNames)
                    editor.copy(
                        functionInstances = editor.functionInstances + FunctionEditorState(
                            name = name,
                            type = FunctionType.MASS_STORAGE,
                            attributes = MassStorageFunction.defaultAttributes,
                            isNew = true,
                        ),
                        message = null,
                    )
                }
                FunctionType.OTHER -> editor
            }
        }

    fun removeFunction(gadgetName: String, instanceName: String) =
        updateEditor(gadgetName) { _, editor ->
            editor.copy(
                functionInstances = editor.functionInstances.filterNot { it.name == instanceName },
                message = null,
            )
        }

    fun updateFunctionAttributes(
        gadgetName: String,
        instanceName: String,
        updates: Map<String, String>,
    ) = updateEditor(gadgetName) { _, editor ->
        editor.copy(
            functionInstances = editor.functionInstances.map { instance ->
                if (instance.name != instanceName) return@map instance
                val writable = FunctionRegistry.definitionFor(instance.name)
                    ?.writableAttributes
                    .orEmpty()
                instance.copy(
                    attributes = instance.attributes + updates.filterKeys { it in writable },
                )
            },
            message = null,
        )
    }

    fun apply(gadgetName: String) {
        val ready = mutableState.value as? ConfigurationUiState.Ready ?: return
        if (ready.isBusy) return
        val editor = ready.editors.firstOrNull { it.gadgetName == gadgetName } ?: return
        val invalidMass = editor.functionInstances.firstOrNull {
            it.type == FunctionType.MASS_STORAGE &&
                it.attributes[MassStorageFunction.FILE].isNullOrBlank()
        }
        if (invalidMass != null) {
            setEditorMessage(gadgetName, "Enter an absolute backing-file path for ${invalidMass.name}.")
            return
        }
        updateEditor(gadgetName) { _, current ->
            current.copy(isApplying = true, message = null)
        }
        viewModelScope.launch {
            val gadget = ready.snapshot.gadgets.firstOrNull { it.name == gadgetName }
            val previousNames = gadget
                ?.configurations
                ?.firstOrNull { it.name == editor.configurationName }
                ?.links
                ?.mapTo(linkedSetOf()) { it.target }
                .orEmpty()
            val desiredNames = editor.functionInstances.mapTo(linkedSetOf()) { it.name }
            var prepared: PreparedOwnershipChange? = null
            try {
                val ownership = withContext(Dispatchers.IO) {
                    managedFunctionStore.prepareApply(
                        gadgetName = gadgetName,
                        createdNames = editor.functionInstances
                            .filterTo(linkedSetOf()) { it.isNew }
                            .mapTo(linkedSetOf()) { it.name },
                        removedNames = previousNames - desiredNames,
                    )
                }
                prepared = ownership
                val service = checkNotNull(rootSessionManager.diagnosticsService) {
                    "The root service is not connected"
                }
                val result = withContext(Dispatchers.IO) {
                    service.applyConfiguration(editor.toRequestBundle(ownership))
                }
                if (result.getBoolean(ConfigurationProtocol.RESULT_SUCCESS)) {
                    withContext(Dispatchers.IO) {
                        managedFunctionStore.completeApply(ownership, result)
                    }
                    val snapshot = result.getBundle(ConfigurationProtocol.RESULT_SNAPSHOT)
                        ?.toCurrentConfiguration()
                    if (snapshot != null) {
                        withContext(Dispatchers.IO) {
                            managedFunctionStore.reconcile(snapshot)
                        }
                        showSnapshot(snapshot, gadgetName, "Configuration applied.")
                    } else {
                        refresh()
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        managedFunctionStore.cancelApply(ownership)
                    }
                    finishWithError(
                        gadgetName,
                        result.getString(ConfigurationProtocol.RESULT_ERROR)
                            ?: "The root service rejected the operation",
                    )
                }
            } catch (error: Throwable) {
                prepared?.let {
                    withContext(Dispatchers.IO) {
                        managedFunctionStore.cancelApply(it)
                    }
                }
                finishWithError(
                    gadgetName,
                    error.message ?: "Unable to apply USB configuration",
                )
            }
        }
    }

    fun setUdcBinding(gadgetName: String, udcName: String) {
        val ready = mutableState.value as? ConfigurationUiState.Ready ?: return
        if (ready.isBusy) return
        updateEditor(gadgetName) { _, editor ->
            editor.copy(isBinding = true, message = null)
        }
        viewModelScope.launch {
            runCatching {
                val service = checkNotNull(rootSessionManager.diagnosticsService) {
                    "The root service is not connected"
                }
                val request = Bundle().apply {
                    putString(ConfigurationProtocol.REQUEST_GADGET, gadgetName)
                    putString(ConfigurationProtocol.REQUEST_UDC, udcName)
                }
                withContext(Dispatchers.IO) { service.setUdcBinding(request) }
            }.onSuccess { result ->
                val message = if (udcName.isBlank()) {
                    "Gadget unbound."
                } else {
                    "Gadget bound to $udcName."
                }
                handleResult(result, gadgetName, message)
            }.onFailure {
                finishWithError(gadgetName, it.message ?: "Unable to change the UDC binding")
            }
        }
    }

    private fun handleResult(result: Bundle, gadgetName: String, successMessage: String) {
        if (result.getBoolean(ConfigurationProtocol.RESULT_SUCCESS)) {
            val snapshot = result.getBundle(ConfigurationProtocol.RESULT_SNAPSHOT)
                ?.toCurrentConfiguration()
            if (snapshot != null) showSnapshot(snapshot, gadgetName, successMessage)
            else refresh()
        } else {
            finishWithError(
                gadgetName,
                result.getString(ConfigurationProtocol.RESULT_ERROR)
                    ?: "The root service rejected the operation",
            )
        }
    }

    private fun finishWithError(gadgetName: String, message: String) {
        updateEditor(gadgetName) { _, editor ->
            editor.copy(isApplying = false, isBinding = false, message = message)
        }
    }

    private fun setEditorMessage(gadgetName: String, message: String) {
        updateEditor(gadgetName) { _, editor -> editor.copy(message = message) }
    }

    private fun showSnapshot(
        snapshot: CurrentConfiguration,
        messageGadget: String? = null,
        message: String? = null,
    ) {
        mutableState.value = ConfigurationUiState.Ready(
            snapshot = snapshot,
            editors = snapshot.gadgets.map { gadget ->
                gadget.toEditorState(
                    message = message.takeIf { gadget.name == messageGadget },
                )
            },
            showNonDefaultAospGadgets = showNonDefaultAospGadgets,
        )
    }

    private fun GadgetConfigurationState.toEditorState(message: String?): GadgetEditorState {
        val configuration = configurations.firstOrNull { it.name == TARGET_CONFIGURATION }
            ?: configurations.firstOrNull()
        val activeNames = configuration?.links?.map { it.target }?.distinct().orEmpty()
        val instances = activeNames.map { name ->
            val observed = functions.firstOrNull { it.name == name }
            val definition = FunctionRegistry.definitionFor(name)
            FunctionEditorState(
                name = name,
                type = definition?.type ?: FunctionType.OTHER,
                attributes = definition?.editorAttributes(
                    observed?.attributes?.associate { it.label to it.value }.orEmpty(),
                ).orEmpty(),
                health = observed?.health,
            )
        }
        return GadgetEditorState(
            gadgetName = name,
            configurationName = configuration?.name.orEmpty(),
            functionInstances = instances,
            message = message,
        )
    }

    private fun updateEditor(
        gadgetName: String,
        transform: (ConfigurationUiState.Ready, GadgetEditorState) -> GadgetEditorState,
    ) {
        val ready = mutableState.value as? ConfigurationUiState.Ready ?: return
        mutableState.value = ready.copy(
            editors = ready.editors.map { editor ->
                if (editor.gadgetName == gadgetName) transform(ready, editor) else editor
            },
        )
    }

    private fun GadgetEditorState.toRequestBundle(
        ownership: PreparedOwnershipChange,
    ) = Bundle().apply {
        putString(ConfigurationProtocol.REQUEST_GADGET, gadgetName)
        putString(ConfigurationProtocol.REQUEST_CONFIGURATION, configurationName)
        putParcelableArrayList(
            FunctionProtocol.INSTANCES,
            ArrayList(functionInstances.map { instance ->
                Bundle().apply {
                    putString(FunctionProtocol.INSTANCE_NAME, instance.name)
                    putBoolean(FunctionProtocol.CREATE_INSTANCE, instance.isNew)
                    putParcelableArrayList(
                        FunctionProtocol.ATTRIBUTES,
                        ArrayList(instance.attributes.map { (path, value) ->
                            Bundle().apply {
                                putString(FunctionProtocol.ATTRIBUTE_PATH, path)
                                putString(FunctionProtocol.ATTRIBUTE_VALUE, value)
                            }
                        }),
                    )
                }
            }),
        )
        putParcelableArrayList(
            FunctionProtocol.DELETE_OWNED_INSTANCES,
            ArrayList(ownership.deletions.map { record ->
                Bundle().apply {
                    val identity = checkNotNull(record.identity)
                    putString(FunctionProtocol.INSTANCE_NAME, record.key.functionName)
                    putString(FunctionProtocol.EXPECTED_BOOT_ID, identity.bootId)
                    putLong(FunctionProtocol.EXPECTED_INODE, identity.inode)
                }
            }),
        )
    }

    private companion object {
        const val TARGET_CONFIGURATION = "b.1"
    }
}

sealed interface ConfigurationUiState {
    data object Loading : ConfigurationUiState
    data class Error(val message: String) : ConfigurationUiState
    data class Ready(
        val snapshot: CurrentConfiguration,
        val editors: List<GadgetEditorState>,
        val isRefreshing: Boolean = false,
        val showNonDefaultAospGadgets: Boolean = false,
    ) : ConfigurationUiState {
        val isBusy: Boolean
            get() = isRefreshing || editors.any { it.isApplying || it.isBinding }

        val visibleEditors: List<GadgetEditorState>
            get() = editors.filter {
                shouldShowGadget(it.gadgetName, showNonDefaultAospGadgets)
            }
    }
}

data class GadgetEditorState(
    val gadgetName: String,
    val configurationName: String,
    val functionInstances: List<FunctionEditorState>,
    val isApplying: Boolean = false,
    val isBinding: Boolean = false,
    val message: String? = null,
)

package me.bocheng.gadgetlab.ui.configuration

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import me.bocheng.gadgetlab.R
import me.bocheng.gadgetlab.configuration.ConfigurationValue
import me.bocheng.gadgetlab.configuration.GadgetConfigurationState
import me.bocheng.gadgetlab.configuration.UdcConfigurationState
import me.bocheng.gadgetlab.configuration.UsbConfigurationState
import me.bocheng.gadgetlab.configuration.UsbFunctionState
import me.bocheng.gadgetlab.function.FunctionHealth
import me.bocheng.gadgetlab.function.FunctionHealthStatus
import me.bocheng.gadgetlab.function.FunctionRegistry
import me.bocheng.gadgetlab.function.FunctionType
import me.bocheng.gadgetlab.ui.configuration.function.FunctionEditorState
import me.bocheng.gadgetlab.ui.configuration.function.massstorage.MassStorageEditor
import java.text.DateFormat
import java.util.Date

@Composable
fun ConfigurationScreen(
    viewModel: ConfigurationViewModel = viewModel(),
    onSelectBackingFile: (String, String, String) -> Unit = { _, _, _ -> },
) {
    val state by viewModel.state.collectAsState()
    when (val current = state) {
        ConfigurationUiState.Loading -> CenterMessage(loading = true, "Reading USB configuration…")
        is ConfigurationUiState.Error -> CenterMessage(
            loading = false,
            message = current.message,
            onRetry = viewModel::refresh,
        )
        is ConfigurationUiState.Ready -> ConfigurationContent(
            state = current,
            viewModel = viewModel,
            onSelectBackingFile = onSelectBackingFile,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigurationContent(
    state: ConfigurationUiState.Ready,
    viewModel: ConfigurationViewModel,
    onSelectBackingFile: (String, String, String) -> Unit,
) {
    var addFunctionFor by rememberSaveable { mutableStateOf<String?>(null) }
    var changeBindingFor by rememberSaveable { mutableStateOf<String?>(null) }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = viewModel::refresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.snapshot.configFsRoot,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = DateFormat.getDateTimeInstance().format(
                            Date(state.snapshot.capturedAtMillis),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.visibleEditors.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_visible_gadgets),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.visibleEditors, key = GadgetEditorState::gadgetName) { editor ->
                val gadget = state.snapshot.gadgets.first { it.name == editor.gadgetName }
                GadgetCompositionCard(
                    gadget = gadget,
                    editor = editor,
                    udc = state.snapshot.udcs.firstOrNull { it.name == gadget.udc },
                    enabled = !state.isBusy,
                    onChangeBinding = { changeBindingFor = gadget.name },
                    onAddFunction = { addFunctionFor = gadget.name },
                    onRemoveFunction = { viewModel.removeFunction(gadget.name, it) },
                    onFunctionAttributesChange = { name, updates ->
                        viewModel.updateFunctionAttributes(gadget.name, name, updates)
                    },
                    onSelectBackingFile = { instanceName, currentPath ->
                        onSelectBackingFile(gadget.name, instanceName, currentPath)
                    },
                    onApply = { viewModel.apply(gadget.name) },
                )
            }
        }
    }

    addFunctionFor?.let { gadgetName ->
        val editor = state.editors.firstOrNull { it.gadgetName == gadgetName }
        val gadget = state.snapshot.gadgets.firstOrNull { it.name == gadgetName }
        if (editor != null && gadget != null) {
            AddFunctionDialog(
                availableTypes = FunctionRegistry.availableTypes(
                    gadget.functions.map { it.name },
                ).toSet(),
                selectedTypes = editor.functionInstances.mapTo(mutableSetOf()) { it.type },
                onChoose = {
                    viewModel.addFunction(gadgetName, it)
                    addFunctionFor = null
                },
                onDismiss = { addFunctionFor = null },
            )
        }
    }

    changeBindingFor?.let { gadgetName ->
        val gadget = state.snapshot.gadgets.firstOrNull { it.name == gadgetName }
        if (gadget != null) {
            UdcBindingDialog(
                gadget = gadget,
                gadgets = state.snapshot.gadgets,
                udcs = state.snapshot.udcs,
                onApply = {
                    viewModel.setUdcBinding(gadgetName, it)
                    changeBindingFor = null
                },
                onDismiss = { changeBindingFor = null },
            )
        }
    }
}

@Composable
private fun GadgetCompositionCard(
    gadget: GadgetConfigurationState,
    editor: GadgetEditorState,
    udc: UdcConfigurationState?,
    enabled: Boolean,
    onChangeBinding: () -> Unit,
    onAddFunction: () -> Unit,
    onRemoveFunction: (String) -> Unit,
    onFunctionAttributesChange: (String, Map<String, String>) -> Unit,
    onSelectBackingFile: (String, String) -> Unit,
    onApply: () -> Unit,
) {
    var detailsExpanded by rememberSaveable(gadget.name) { mutableStateOf(false) }

    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(R.string.gadget_name, gadget.name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(
                    R.string.configuration_name,
                    editor.configurationName.ifBlank { stringResource(R.string.unavailable) },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedCard(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.udc_binding),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    ValueRow(
                        stringResource(R.string.bound_udc),
                        gadget.udc.ifBlank { stringResource(R.string.unbound) },
                    )
                    if (udc != null) {
                        ValueRow(stringResource(R.string.udc_state), udc.state.ifBlank { "Unknown" })
                        ValueRow(
                            stringResource(R.string.udc_speed),
                            udc.currentSpeed.ifBlank { "Unknown" },
                        )
                    }
                    OutlinedButton(
                        onClick = onChangeBinding,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) {
                        if (editor.isBinding) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.change_binding))
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.function_composition),
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (editor.functionInstances.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_function_instances),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            editor.functionInstances.forEach { instance ->
                FunctionInstanceCard(
                    instance = instance,
                    enabled = enabled,
                    onRemove = { onRemoveFunction(instance.name) },
                    onAttributesChange = {
                        onFunctionAttributesChange(instance.name, it)
                    },
                    onSelectBackingFile = { currentPath ->
                        onSelectBackingFile(instance.name, currentPath)
                    },
                )
            }
            OutlinedButton(
                onClick = onAddFunction,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text(stringResource(R.string.add_function))
            }

            editor.message?.let { message ->
                Text(
                    text = message,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    color = if (
                        message == "Configuration applied." ||
                        message == "Gadget unbound." ||
                        message.startsWith("Gadget bound to ")
                    ) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }

            Button(
                onClick = onApply,
                enabled = enabled && editor.configurationName.isNotBlank(),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) {
                if (editor.isApplying) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.apply_configuration))
                }
            }

            TextButton(
                onClick = { detailsExpanded = !detailsExpanded },
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(
                    stringResource(
                        if (detailsExpanded) R.string.hide_details else R.string.show_details,
                    ),
                )
            }
            if (detailsExpanded) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                ValueRow("Path", gadget.path)
                DetailHeading("Device descriptors")
                ValueRows(gadget.descriptors)
                DetailHeading("Device strings")
                if (gadget.strings.isEmpty()) ValueRow("Strings", "None")
                else ValueRows(gadget.strings)
                gadget.configurations.forEach { ConfigurationDetails(it) }
                gadget.functions.forEach {
                    FunctionDetails(
                        function = it,
                        stateKey = "${gadget.name}:${it.name}",
                    )
                }
            }
        }
    }
}

@Composable
private fun UdcBindingDialog(
    gadget: GadgetConfigurationState,
    gadgets: List<GadgetConfigurationState>,
    udcs: List<UdcConfigurationState>,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedUdc by rememberSaveable(gadget.name, gadget.udc) {
        mutableStateOf(gadget.udc)
    }
    val hasLinkedFunctions = gadget.configurations.any { it.links.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_udc, gadget.name)) },
        text = {
            Column {
                UdcChoiceRow(
                    selected = selectedUdc.isBlank(),
                    enabled = true,
                    title = stringResource(R.string.unbound),
                    detail = stringResource(R.string.unbound_description),
                    onClick = { selectedUdc = "" },
                )
                udcs.forEach { udc ->
                    val owner = gadgets.firstOrNull { it.udc == udc.name }
                    val available = owner == null || owner.name == gadget.name
                    UdcChoiceRow(
                        selected = selectedUdc == udc.name,
                        enabled = available && hasLinkedFunctions,
                        title = udc.name,
                        detail = when {
                            owner != null && owner.name != gadget.name ->
                                stringResource(R.string.udc_used_by, owner.name)
                            !hasLinkedFunctions -> stringResource(R.string.apply_functions_before_binding)
                            else -> listOf(udc.state, udc.currentSpeed)
                                .filter(String::isNotBlank)
                                .joinToString(" • ")
                                .ifBlank { stringResource(R.string.available) }
                        },
                        onClick = { selectedUdc = udc.name },
                    )
                }
                if (udcs.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_udcs_available),
                        modifier = Modifier.padding(top = 12.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(selectedUdc) },
                enabled = selectedUdc != gadget.udc,
            ) {
                Text(stringResource(R.string.apply_binding))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun UdcChoiceRow(
    selected: Boolean,
    enabled: Boolean,
    title: String,
    detail: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
            Text(
                text = title,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                },
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = if (enabled) 1f else 0.38f,
                ),
            )
        }
    }
}

@Composable
private fun AddFunctionDialog(
    availableTypes: Set<FunctionType>,
    selectedTypes: Set<FunctionType>,
    onChoose: (FunctionType) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_function_type)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FunctionRegistry.selectableTypes().forEach { type ->
                    val definition = FunctionRegistry.definitionFor(type)
                    OutlinedButton(
                        onClick = { onChoose(type) },
                        enabled = type in availableTypes &&
                            (definition?.allowMultiple == true || type !in selectedTypes),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(functionTypeLabel(type))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun FunctionInstanceCard(
    instance: FunctionEditorState,
    enabled: Boolean,
    onRemove: () -> Unit,
    onAttributesChange: (Map<String, String>) -> Unit,
    onSelectBackingFile: (String) -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(instance.name, fontWeight = FontWeight.SemiBold)
            Text(
                text = functionTypeLabel(instance.type),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            instance.health?.let { FunctionHealthCard(it) }
            when (instance.type) {
                FunctionType.MASS_STORAGE -> {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    MassStorageEditor(
                        attributes = instance.attributes,
                        enabled = enabled,
                        onAttributesChange = onAttributesChange,
                        onSelectBackingFile = onSelectBackingFile,
                    )
                }
                FunctionType.ADB,
                FunctionType.MTP,
                FunctionType.OTHER -> Unit
            }
            TextButton(onClick = onRemove, enabled = enabled) {
                Text(stringResource(R.string.remove_function))
            }
        }
    }
}

@Composable
private fun functionTypeLabel(type: FunctionType): String = stringResource(
    when (type) {
        FunctionType.ADB -> R.string.function_adb
        FunctionType.MTP -> R.string.function_mtp
        FunctionType.MASS_STORAGE -> R.string.function_mass_storage
        FunctionType.OTHER -> R.string.function_existing
    },
)

@Composable
private fun FunctionHealthCard(health: FunctionHealth) {
    val color = when (health.status) {
        FunctionHealthStatus.HEALTHY -> MaterialTheme.colorScheme.primary
        FunctionHealthStatus.READY -> MaterialTheme.colorScheme.tertiary
        FunctionHealthStatus.UNHEALTHY -> MaterialTheme.colorScheme.error
        FunctionHealthStatus.INACTIVE,
        FunctionHealthStatus.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    OutlinedCard(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                text = stringResource(
                    R.string.function_health_value,
                    functionHealthLabel(health.status),
                ),
                color = color,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = health.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            health.details.forEach {
                Text(
                    text = it,
                    modifier = Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun functionHealthLabel(status: FunctionHealthStatus): String = stringResource(
    when (status) {
        FunctionHealthStatus.HEALTHY -> R.string.function_health_healthy
        FunctionHealthStatus.READY -> R.string.function_health_ready
        FunctionHealthStatus.INACTIVE -> R.string.function_health_inactive
        FunctionHealthStatus.UNHEALTHY -> R.string.function_health_unhealthy
        FunctionHealthStatus.UNKNOWN -> R.string.function_health_unknown
    },
)

@Composable
private fun ConfigurationDetails(config: UsbConfigurationState) {
    DetailHeading("Configuration ${config.name}")
    ValueRows(config.attributes)
    ValueRows(config.strings)
    if (config.links.isEmpty()) ValueRow("Functions", "None")
    else config.links.forEach { ValueRow(it.name, it.target) }
}

@Composable
private fun FunctionDetails(function: UsbFunctionState, stateKey: String) {
    var expanded by rememberSaveable(stateKey) { mutableStateOf(false) }

    OutlinedCard(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(function.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = stringResource(R.string.readable_attributes, function.attributes.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(stringResource(if (expanded) R.string.hide_details else R.string.show_details))
                }
            }
            if (expanded) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                if (function.attributes.isEmpty()) ValueRow("Attributes", "None readable")
                else ValueRows(function.attributes)
            }
        }
    }
}

@Composable
private fun DetailHeading(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun ValueRows(values: List<ConfigurationValue>) {
    values.forEach { ValueRow(it.label, it.value.ifBlank { "Empty" }) }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            label,
            modifier = Modifier.weight(0.45f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, modifier = Modifier.weight(0.55f), fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CenterMessage(
    loading: Boolean,
    message: String,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (loading) CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(message)
        if (onRetry != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
    }
}

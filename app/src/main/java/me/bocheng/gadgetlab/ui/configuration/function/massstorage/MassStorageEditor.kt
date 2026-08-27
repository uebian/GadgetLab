package me.bocheng.gadgetlab.ui.configuration.function.massstorage

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.bocheng.gadgetlab.R
import me.bocheng.gadgetlab.function.massstorage.MassStorageFunction

@Composable
internal fun MassStorageEditor(
    attributes: Map<String, String>,
    enabled: Boolean,
    onAttributesChange: (Map<String, String>) -> Unit,
    onSelectBackingFile: (String) -> Unit,
) {
    fun enabledAttribute(path: String) = attributes[path] == "1"
    fun booleanValue(value: Boolean) = if (value) "1" else "0"
    val cdrom = enabledAttribute(MassStorageFunction.CDROM)

    OutlinedTextField(
        value = attributes[MassStorageFunction.FILE].orEmpty(),
        onValueChange = { value ->
            onAttributesChange(mapOf(MassStorageFunction.FILE to value))
        },
        label = { Text(stringResource(R.string.backing_file_path)) },
        supportingText = { Text(stringResource(R.string.backing_file_hint)) },
        trailingIcon = {
            IconButton(
                onClick = {
                    onSelectBackingFile(attributes[MassStorageFunction.FILE].orEmpty())
                },
                enabled = enabled,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_folder),
                    contentDescription = stringResource(R.string.browse_backing_file),
                )
            }
        },
        enabled = enabled,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
    ToggleRow("CD-ROM / ISO", cdrom, enabled) { checked ->
        onAttributesChange(buildMap {
            put(MassStorageFunction.CDROM, booleanValue(checked))
            if (checked) put(MassStorageFunction.READ_ONLY, "1")
        })
    }
    ToggleRow(
        label = "Read-only",
        checked = enabledAttribute(MassStorageFunction.READ_ONLY),
        enabled = enabled && !cdrom,
    ) {
        onAttributesChange(mapOf(MassStorageFunction.READ_ONLY to booleanValue(it)))
    }
    ToggleRow("Removable", enabledAttribute(MassStorageFunction.REMOVABLE), enabled) {
        onAttributesChange(mapOf(MassStorageFunction.REMOVABLE to booleanValue(it)))
    }
    ToggleRow("Disable FUA", enabledAttribute(MassStorageFunction.NO_FUA), enabled) {
        onAttributesChange(mapOf(MassStorageFunction.NO_FUA to booleanValue(it)))
    }
    ToggleRow("Stall", enabledAttribute(MassStorageFunction.STALL), enabled) {
        onAttributesChange(mapOf(MassStorageFunction.STALL to booleanValue(it)))
    }
    OutlinedTextField(
        value = attributes[MassStorageFunction.INQUIRY].orEmpty(),
        onValueChange = { value ->
            onAttributesChange(
                mapOf(
                    MassStorageFunction.INQUIRY to
                        value.take(MassStorageFunction.MAX_INQUIRY_LENGTH),
                ),
            )
        },
        label = { Text("Inquiry string") },
        supportingText = { Text("Up to 28 printable ASCII characters") },
        enabled = enabled,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

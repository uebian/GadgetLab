package me.bocheng.gadgetlab.ui.filesystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import me.bocheng.gadgetlab.R

@Composable
internal fun FileSelectorScreen(
    initialDirectory: String,
    onFileSelected: (String) -> Unit,
    viewModel: FileSelectorViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(initialDirectory) {
        viewModel.open(initialDirectory)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
    ) {
        OutlinedCard(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        ) {
            Text(
                text = state.currentPath,
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }

        state.error?.let { error ->
            OutlinedCard(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = viewModel::retry) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (File(state.currentPath).parent != null) {
                    item(key = "parent") {
                        FileRow(
                            name = stringResource(R.string.parent_directory),
                            icon = R.drawable.ic_folder,
                            onClick = viewModel::openParent,
                        )
                    }
                }
                items(state.directories, key = { "directory:$it" }) { name ->
                    FileRow(
                        name = name,
                        icon = R.drawable.ic_folder,
                        onClick = { viewModel.openChild(name) },
                    )
                }
                items(state.files, key = { "file:$it" }) { name ->
                    FileRow(
                        name = name,
                        icon = R.drawable.ic_file,
                        onClick = {
                            onFileSelected(File(state.currentPath, name).path)
                        },
                    )
                }
                if (
                    !state.isLoading &&
                    state.error == null &&
                    state.directories.isEmpty() &&
                    state.files.isEmpty()
                ) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.empty_directory),
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (state.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(40.dp).align(Alignment.Center),
                )
            }
        }
    }
}

@Composable
private fun FileRow(
    name: String,
    icon: Int,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = name,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider()
    }
}

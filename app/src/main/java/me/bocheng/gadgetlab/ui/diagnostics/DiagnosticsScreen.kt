package me.bocheng.gadgetlab.ui.diagnostics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import me.bocheng.gadgetlab.R
import me.bocheng.gadgetlab.diagnostics.DiagnosticEntry
import me.bocheng.gadgetlab.diagnostics.DiagnosticProtocol
import me.bocheng.gadgetlab.diagnostics.DiagnosticSection
import me.bocheng.gadgetlab.diagnostics.DiagnosticSeverity
import me.bocheng.gadgetlab.diagnostics.DiagnosticSnapshot
import java.text.DateFormat
import java.util.Date

@Composable
fun DiagnosticsScreen(viewModel: DiagnosticsViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()

    when (val currentState = state) {
        DiagnosticsUiState.Loading -> DiagnosticProgress(
            message = stringResource(R.string.diagnostics_collecting),
        )
        is DiagnosticsUiState.Error -> DiagnosticError(
            message = currentState.message,
            onRetry = viewModel::refresh,
        )
        is DiagnosticsUiState.Ready -> DiagnosticContent(
            snapshot = currentState.snapshot,
            isRefreshing = currentState.isRefreshing,
            onRefresh = viewModel::refresh,
        )
    }
}

@Composable
private fun DiagnosticProgress(message: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DiagnosticError(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.diagnostics_unavailable),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onRetry) {
            Text(stringResource(R.string.retry))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiagnosticContent(
    snapshot: DiagnosticSnapshot,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DiagnosticSectionCard(
                    title = stringResource(R.string.section_capture_time),
                    entries = listOf(
                        DiagnosticEntry(
                            label = stringResource(R.string.captured_at),
                            value = DateFormat.getDateTimeInstance().format(
                                Date(snapshot.capturedAtMillis),
                            ),
                            severity = DiagnosticSeverity.NORMAL,
                        ),
                    ),
                )
            }

            if (snapshot.warnings.isNotEmpty()) {
                item {
                    WarningCard(snapshot.warnings)
                }
            }

            items(snapshot.sections, key = DiagnosticSection::key) { section ->
                DiagnosticSectionCard(section)
            }
        }
    }
}

@Composable
private fun WarningCard(warnings: List<String>) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.capability_warnings),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            warnings.forEach { warning ->
                Text(
                    text = "• $warning",
                    modifier = Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun DiagnosticSectionCard(section: DiagnosticSection) {
    DiagnosticSectionCard(
        title = sectionTitle(section.key),
        entries = section.entries,
    )
}

@Composable
private fun DiagnosticSectionCard(
    title: String,
    entries: List<DiagnosticEntry>,
) {
    Card {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            entries.forEachIndexed { index, entry ->
                if (index > 0) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
                DiagnosticRow(entry)
            }
        }
    }
}

@Composable
private fun DiagnosticRow(entry: DiagnosticEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(9.dp)
                .background(severityColor(entry.severity), CircleShape)
        )
        Text(
            text = entry.label,
            modifier = Modifier
                .padding(start = 10.dp, end = 12.dp)
                .weight(0.42f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = entry.value,
            modifier = Modifier.weight(0.58f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun sectionTitle(section: String): String = when (section) {
    DiagnosticProtocol.SECTION_SESSION -> stringResource(R.string.section_root_session)
    DiagnosticProtocol.SECTION_DEVICE -> stringResource(R.string.section_device)
    DiagnosticProtocol.SECTION_UDC -> stringResource(R.string.section_udc)
    DiagnosticProtocol.SECTION_CONFIGFS -> stringResource(R.string.section_configfs)
    DiagnosticProtocol.SECTION_FUNCTIONFS -> stringResource(R.string.section_functionfs)
    DiagnosticProtocol.SECTION_SECURITY -> stringResource(R.string.section_security)
    else -> section
}

@Composable
private fun severityColor(severity: DiagnosticSeverity): Color = when (severity) {
    DiagnosticSeverity.NORMAL -> MaterialTheme.colorScheme.outline
    DiagnosticSeverity.GOOD -> Color(0xFF2E7D32)
    DiagnosticSeverity.WARNING -> Color(0xFFF57C00)
    DiagnosticSeverity.ERROR -> MaterialTheme.colorScheme.error
}

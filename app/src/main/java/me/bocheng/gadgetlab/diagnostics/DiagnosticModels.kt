package me.bocheng.gadgetlab.diagnostics

import android.os.Bundle
import androidx.core.os.BundleCompat

data class DiagnosticSnapshot(
    val capturedAtMillis: Long,
    val sections: List<DiagnosticSection>,
    val warnings: List<String>,
)

data class DiagnosticSection(
    val key: String,
    val entries: List<DiagnosticEntry>,
)

data class DiagnosticEntry(
    val label: String,
    val value: String,
    val severity: DiagnosticSeverity,
)

enum class DiagnosticSeverity {
    NORMAL,
    GOOD,
    WARNING,
    ERROR,
}

fun Bundle.toDiagnosticSnapshot(): DiagnosticSnapshot {
    val wireEntries = BundleCompat.getParcelableArrayList(
        this,
        DiagnosticProtocol.KEY_ENTRIES,
        Bundle::class.java,
    ).orEmpty()

    val groupedEntries = linkedMapOf<String, MutableList<DiagnosticEntry>>()
    wireEntries.forEach { wireEntry ->
        val section = wireEntry.getString(DiagnosticProtocol.KEY_SECTION)
            ?: return@forEach
        val label = wireEntry.getString(DiagnosticProtocol.KEY_LABEL)
            ?: return@forEach
        val value = wireEntry.getString(DiagnosticProtocol.KEY_VALUE)
            ?: return@forEach
        val severity = when (
            wireEntry.getString(DiagnosticProtocol.KEY_SEVERITY)
        ) {
            DiagnosticProtocol.SEVERITY_GOOD -> DiagnosticSeverity.GOOD
            DiagnosticProtocol.SEVERITY_WARNING -> DiagnosticSeverity.WARNING
            DiagnosticProtocol.SEVERITY_ERROR -> DiagnosticSeverity.ERROR
            else -> DiagnosticSeverity.NORMAL
        }
        groupedEntries.getOrPut(section, ::mutableListOf) += DiagnosticEntry(
            label = label,
            value = value,
            severity = severity,
        )
    }

    return DiagnosticSnapshot(
        capturedAtMillis = getLong(DiagnosticProtocol.KEY_CAPTURED_AT),
        sections = groupedEntries.map { (key, entries) ->
            DiagnosticSection(key = key, entries = entries)
        },
        warnings = getStringArrayList(DiagnosticProtocol.KEY_WARNINGS).orEmpty(),
    )
}

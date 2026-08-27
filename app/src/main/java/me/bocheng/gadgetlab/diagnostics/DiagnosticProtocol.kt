package me.bocheng.gadgetlab.diagnostics

import android.os.Bundle

object DiagnosticProtocol {
    const val KEY_CAPTURED_AT = "capturedAt"
    const val KEY_ENTRIES = "entries"
    const val KEY_WARNINGS = "warnings"

    const val KEY_SECTION = "section"
    const val KEY_LABEL = "label"
    const val KEY_VALUE = "value"
    const val KEY_SEVERITY = "severity"

    const val SECTION_SESSION = "session"
    const val SECTION_DEVICE = "device"
    const val SECTION_UDC = "udc"
    const val SECTION_CONFIGFS = "configfs"
    const val SECTION_FUNCTIONFS = "functionfs"
    const val SECTION_SECURITY = "security"

    const val SEVERITY_NORMAL = "normal"
    const val SEVERITY_GOOD = "good"
    const val SEVERITY_WARNING = "warning"
    const val SEVERITY_ERROR = "error"

    fun entry(
        section: String,
        label: String,
        value: String,
        severity: String = SEVERITY_NORMAL,
    ): Bundle = Bundle().apply {
        putString(KEY_SECTION, section)
        putString(KEY_LABEL, label)
        putString(KEY_VALUE, value)
        putString(KEY_SEVERITY, severity)
    }
}

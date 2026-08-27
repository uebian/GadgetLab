package me.bocheng.gadgetlab.ui.configuration.function

import me.bocheng.gadgetlab.function.FunctionHealth
import me.bocheng.gadgetlab.function.FunctionType

data class FunctionEditorState(
    val name: String,
    val type: FunctionType,
    val attributes: Map<String, String> = emptyMap(),
    val health: FunctionHealth? = null,
    val isNew: Boolean = false,
)

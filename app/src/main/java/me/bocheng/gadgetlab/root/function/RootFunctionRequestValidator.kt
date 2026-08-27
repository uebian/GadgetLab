package me.bocheng.gadgetlab.root.function

import me.bocheng.gadgetlab.function.FunctionRegistry
import me.bocheng.gadgetlab.root.function.massstorage.MassStorageRequestValidator

internal interface FunctionRequestValidator {
    fun matches(instanceName: String): Boolean
    fun validate(attributes: Map<String, String>): Map<String, String>
}

internal object RootFunctionRequestValidator {
    private val validators: List<FunctionRequestValidator> = listOf(
        MassStorageRequestValidator,
    )

    fun validate(
        instanceName: String,
        attributes: Map<String, String>,
    ): Map<String, String> {
        val definition = FunctionRegistry.definitionFor(instanceName)
        if (definition == null) {
            require(attributes.isEmpty()) {
                "Function $instanceName does not support editable attributes"
            }
            return emptyMap()
        }

        definition.validate(attributes)
        return validators.firstOrNull { it.matches(instanceName) }
            ?.validate(attributes)
            ?: attributes
    }
}

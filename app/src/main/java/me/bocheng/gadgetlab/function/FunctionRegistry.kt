package me.bocheng.gadgetlab.function

import me.bocheng.gadgetlab.function.adb.AdbFunction
import me.bocheng.gadgetlab.function.massstorage.MassStorageFunction
import me.bocheng.gadgetlab.function.mtp.MtpFunction

object FunctionRegistry {
    private val definitions: List<FunctionDefinition> = listOf(
        AdbFunction,
        MtpFunction,
        MassStorageFunction,
    )

    fun definitionFor(instanceName: String): FunctionDefinition? =
        definitions.firstOrNull { it.matches(instanceName) }

    fun definitionFor(type: FunctionType): FunctionDefinition? =
        definitions.firstOrNull { it.type == type }

    fun selectableTypes(): List<FunctionType> = definitions.map(FunctionDefinition::type)

    fun availableTypes(instanceNames: Collection<String>): List<FunctionType> =
        definitions.filter { definition ->
            definition.canCreate || instanceNames.any(definition::matches)
        }.map(FunctionDefinition::type)

    fun typeOf(instanceName: String): FunctionType =
        definitionFor(instanceName)?.type ?: FunctionType.OTHER
}

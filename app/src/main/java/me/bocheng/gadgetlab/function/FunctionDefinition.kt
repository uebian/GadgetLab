package me.bocheng.gadgetlab.function

interface FunctionDefinition {
    val type: FunctionType
    val defaultAttributes: Map<String, String>
    val writableAttributes: Set<String>
        get() = defaultAttributes.keys
    val canCreate: Boolean
        get() = false
    val allowMultiple: Boolean
        get() = false

    fun matches(instanceName: String): Boolean

    fun editorAttributes(observed: Map<String, String>): Map<String, String> =
        writableAttributes.associateWith { path ->
            observed[path] ?: defaultAttributes[path].orEmpty()
        }

    fun validate(attributes: Map<String, String>) {
        require(attributes.keys == writableAttributes) {
            "The request does not contain the expected attributes"
        }
    }

    fun writePlan(attributes: Map<String, String>): List<Pair<String, String>> =
        writableAttributes.map { path -> path to attributes.getValue(path) }

    fun releasePlan(): List<Pair<String, String>> = emptyList()
}

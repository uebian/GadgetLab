package me.bocheng.gadgetlab.function

data class FunctionHealth(
    val status: FunctionHealthStatus,
    val summary: String,
    val details: List<String> = emptyList(),
)

enum class FunctionHealthStatus {
    HEALTHY,
    READY,
    INACTIVE,
    UNHEALTHY,
    UNKNOWN,
}

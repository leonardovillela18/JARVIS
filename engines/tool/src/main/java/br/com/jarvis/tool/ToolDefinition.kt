package br.com.jarvis.tool

sealed interface ToolValue {
    data class Text(val value: String) : ToolValue
    data class Integer(val value: Int) : ToolValue
}

sealed class ToolParameter(val description: String) {
    abstract fun accepts(value: ToolValue): Boolean
    internal abstract fun schema(): Map<String, Any>

    class Text(description: String, private val maxLength: Int, private val pattern: Regex? = null) :
        ToolParameter(description) {
        override fun accepts(value: ToolValue) = value is ToolValue.Text && value.value.isNotBlank() &&
            value.value.length <= maxLength && value.value.none {
                it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt()
            } &&
            (pattern?.matches(value.value) ?: true)

        override fun schema() = buildMap {
            put("type", "string")
            put("description", description)
            put("minLength", 1)
            put("maxLength", maxLength)
            pattern?.let { put("pattern", it.pattern) }
        }
    }

    class Integer(description: String, private val range: IntRange) : ToolParameter(description) {
        override fun accepts(value: ToolValue) = value is ToolValue.Integer && value.value in range
        override fun schema() = mapOf("type" to "integer", "description" to description,
            "minimum" to range.first, "maximum" to range.last)
    }
}

enum class ToolPermission { AudioSettings, Notifications, Contacts, DirectCall, SilentPolicy }

data class ToolCall(val name: String, val parameters: Map<String, ToolValue>) {
    fun text(name: String) = (parameters.getValue(name) as ToolValue.Text).value
    fun integer(name: String) = (parameters.getValue(name) as ToolValue.Integer).value
}

data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: Map<String, ToolParameter> = emptyMap(),
    val permissions: Set<ToolPermission> = emptySet(),
    val needsConfirmation: Boolean = false,
    val timeoutMillis: Long? = null,
    val localOnly: Boolean = false,
    val privateTurn: Boolean = false,
    val prepare: (suspend (ToolCall) -> ToolPreparation)? = null,
    val directWhenExplicit: Boolean = false,
    val cloudAllowed: Boolean = false,
    val parallelSafe: Boolean = false,
    val execute: suspend (ToolCall) -> ToolResult,
)

enum class ToolStatus { Success, UnknownTool, InvalidCall, Declined, PermissionDenied, Unavailable, Timeout, Failed }

data class ToolSource(val title: String, val url: String)

data class ToolResult(
    val status: ToolStatus,
    val message: String,
    val reportVerbatim: Boolean = false,
    val sources: List<ToolSource> = emptyList(),
    val externalData: Map<String, Any> = emptyMap(),
    val cached: Boolean = false,
) {
    companion object {
        fun success(message: String, reportVerbatim: Boolean = false) = ToolResult(ToolStatus.Success, message, reportVerbatim)
    }
}

data class ToolApproval(val call: ToolCall, val permissions: Set<ToolPermission>, val message: String? = null)

sealed interface ToolPreparation {
    data class Ready(val message: String, val execute: suspend () -> ToolResult) : ToolPreparation
    data class Rejected(val result: ToolResult) : ToolPreparation
}

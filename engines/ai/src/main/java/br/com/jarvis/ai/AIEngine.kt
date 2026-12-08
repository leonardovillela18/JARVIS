package br.com.jarvis.ai

import kotlinx.coroutines.flow.Flow

interface AIEngine {
    /** Collect once per request. Cancelling collection requests native cancellation. */
    fun generate(request: ChatRequest): Flow<GenerationEvent>
}

data class ChatTurn(val user: String, val assistant: String, val carryContext: Boolean = true)
enum class AIProvider { Offline, Llama, Gemini, OpenAI }

data class FunctionParameter(val type: String, val description: String)
data class AIFunction(val name: String, val description: String, val parameters: Map<String, FunctionParameter>)
data class ToolExchange(val requestJson: String, val resultJson: String, val nativeReply: String? = null)
data class FunctionRound(val nativeReply: String, val results: List<String>)
data class ProviderUsage(val requests: Int = 0, val inputTokens: Long = 0, val outputTokens: Long = 0)

data class ChatRequest(
    val modelId: String,
    val message: String,
    val history: List<ChatTurn> = emptyList(),
    val temperature: Float = 0.6f,
    val maxNewTokens: Int = 128,
    val systemContext: String? = null,
    val toolExchange: ToolExchange? = null,
    val memoryContext: String? = null,
    val provider: AIProvider = AIProvider.Llama,
    val functions: List<AIFunction> = emptyList(),
    val functionRounds: List<FunctionRound> = emptyList(),
    val allowFunctions: Boolean = true,
    val maxToolCalls: Int = 4,
    val shareMemory: Boolean = false,
) {
    init {
        require(message.isNotBlank())
        require(temperature in 0f..2f)
        require(maxNewTokens in 1..512)
    }
}

sealed interface GenerationEvent {
    data class Text(val delta: String) : GenerationEvent
    data class Completed(val metrics: GenerationMetrics, val nativeReply: String? = null) : GenerationEvent
}

data class GenerationMetrics(
    val loadMillis: Long,
    val firstTextMillis: Long?,
    val generationMillis: Long,
    val promptTokens: Int?,
    val generatedTokens: Int?,
    val decodeTokensPerSecond: Double?,
    val availableRamBeforeBytes: Long,
    val availableRamAfterBytes: Long,
    val discardedTurns: Int,
)

enum class AIError {
    UnsupportedDevice, ModelMissing, AlreadyInstalled, InvalidArtifact, Storage, Timeout,
    LowMemory, ContextTooLong, Runtime, ProviderAuthentication, ProviderQuota, ProviderUnavailable,
}

class AIException(val reason: AIError, cause: Throwable? = null) : Exception(reason.name, cause)

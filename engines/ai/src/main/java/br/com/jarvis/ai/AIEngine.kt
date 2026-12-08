package br.com.jarvis.ai

import kotlinx.coroutines.flow.Flow

interface AIEngine {
    /** Collect once per request. Cancelling collection requests native cancellation. */
    fun generate(request: ChatRequest): Flow<GenerationEvent>
}

data class ChatTurn(val user: String, val assistant: String, val carryContext: Boolean = true)
data class ToolExchange(val requestJson: String, val resultJson: String)

data class ChatRequest(
    val modelId: String,
    val message: String,
    val history: List<ChatTurn> = emptyList(),
    val temperature: Float = 0.6f,
    val maxNewTokens: Int = 128,
    val systemContext: String? = null,
    val toolExchange: ToolExchange? = null,
    val memoryContext: String? = null,
) {
    init {
        require(message.isNotBlank())
        require(temperature in 0f..2f)
        require(maxNewTokens in 1..512)
    }
}

sealed interface GenerationEvent {
    data class Text(val delta: String) : GenerationEvent
    data class Completed(val metrics: GenerationMetrics) : GenerationEvent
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
    LowMemory, ContextTooLong, Runtime,
}

class AIException(val reason: AIError, cause: Throwable? = null) : Exception(reason.name, cause)

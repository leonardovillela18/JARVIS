package br.com.jarvis.hybrid

import br.com.jarvis.ai.AIFunction
import br.com.jarvis.ai.AIError
import br.com.jarvis.ai.AIException
import br.com.jarvis.ai.ChatRequest
import br.com.jarvis.ai.GenerationEvent
import br.com.jarvis.ai.GenerationMetrics
import br.com.jarvis.ai.ProviderUsage
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.flow

internal abstract class CloudProvider(protected val endpoint: String) {
    protected abstract fun header(key: String): Pair<String, String>
    abstract fun payload(request: ChatRequest): JsonObject
    abstract fun decode(response: JsonObject): CloudReply
    abstract fun usage(response: JsonObject): ProviderUsage

    fun generate(request: ChatRequest, key: String, transport: AITransport, count: (ProviderUsage) -> Unit) = flow {
        if (request.message.length > 4096) throw AIException(AIError.ContextTooLong)
        val body = payload(request)
        count(ProviderUsage(requests = 1))
        val started = System.nanoTime()
        val response = transport.post(endpoint, header(key), body)
        val reply = try {
            count(usage(response))
            decode(response)
        } catch (failure: RuntimeException) {
            throw providerError(ProviderProblem.Response)
        }
        if (reply.text.isBlank()) throw providerError(emptyResponseProblem(response))
        emit(GenerationEvent.Text(reply.text))
        emit(GenerationEvent.Completed(
            GenerationMetrics(0, null, (System.nanoTime() - started) / 1_000_000,
                null, null, null, 0, 0, 0),
            nativeReply = reply.nativeReply,
        ))
    }

    protected open fun emptyResponseProblem(response: JsonObject) = ProviderProblem.Response
}

internal data class CloudReply(val text: String, val nativeReply: String? = null)

internal object GeminiAIProvider : CloudProvider(
    "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent",
) {
    override fun header(key: String) = "x-goog-api-key" to key

    suspend fun image(key: String, transport: AITransport, question: String, jpeg: ByteArray,
                      count: (ProviderUsage) -> Unit): GeminiImageResult {
        val body = GeminiVisionProvider.payload(question, jpeg)
        count(ProviderUsage(requests = 1))
        val response = transport.post(endpoint, header(key), body)
        count(usage(response))
        return GeminiVisionProvider.decode(response)
    }

    override fun payload(request: ChatRequest): JsonObject {
        fun message(role: String, text: String) = json("role" to role, "parts" to listOf(json("text" to text)))
        val contents = request.history.flatMap {
            listOf(message("user", it.user.take(1400)), message("model", it.assistant.take(1400)))
        }.toMutableList()
        contents += message("user", request.message)
        for (round in request.functionRounds) {
            val native = parseObject(round.nativeReply)
            val calls = native.getAsJsonArray("parts").mapNotNull { it.asJsonObject.obj("functionCall") }
            require(calls.size == round.results.size)
            contents += native
            contents += json("role" to "user", "parts" to calls.zip(round.results).map { (call, result) ->
                json("functionResponse" to json("name" to call.string("name"),
                    "id" to call.string("id"), "response" to parseObject(result)))
            })
        }
        val declarations = request.functions.map { function ->
            json("name" to function.name, "description" to function.description,
                "parametersJsonSchema" to function.takeIf { it.parameters.isNotEmpty() }?.schema())
        }
        return json(
            "contents" to contents,
            "systemInstruction" to json("parts" to listOf(json("text" to instructions(request)))),
            "tools" to declarations.takeIf { it.isNotEmpty() }?.let { listOf(json("functionDeclarations" to it)) },
            "toolConfig" to if (!request.allowFunctions && declarations.isNotEmpty())
                json("functionCallingConfig" to json("mode" to "NONE")) else null,
            "generationConfig" to json("maxOutputTokens" to request.maxNewTokens.coerceAtLeast(512),
                "thinkingConfig" to json("thinkingLevel" to "MINIMAL")),
        )
    }

    override fun decode(response: JsonObject): CloudReply {
        val content = response.first("candidates")?.obj("content") ?: return CloudReply("")
        val parts = content.getAsJsonArray("parts").map { it.asJsonObject }
        val calls = parts.mapNotNull { it.obj("functionCall") }
        if (calls.isNotEmpty()) {
            val normalized = calls.map { call ->
                val name = call.string("name") ?: return invalidCall()
                json("name" to name, "parameters" to (call.get("args") ?: JsonObject()))
            }
            return CloudReply(gson.toJson(normalized), content.toString())
        }
        return CloudReply(parts.filterNot { it.get("thought")?.asBoolean == true }.mapNotNull { it.string("text") }.joinToString(""))
    }

    override fun usage(response: JsonObject) = response.obj("usageMetadata").let {
        ProviderUsage(inputTokens = it.tokens("promptTokenCount"), outputTokens =
            it.tokens("candidatesTokenCount") + it.tokens("thoughtsTokenCount"))
    }

    override fun emptyResponseProblem(response: JsonObject): ProviderProblem {
        val finish = response.first("candidates")?.string("finishReason")
        return when {
            finish == "MAX_TOKENS" -> ProviderProblem.OutputLimit
            finish in setOf("SAFETY", "RECITATION", "PROHIBITED_CONTENT", "SPII") ||
                !response.obj("promptFeedback")?.string("blockReason").isNullOrBlank() -> ProviderProblem.Blocked
            else -> ProviderProblem.Response
        }
    }
}

internal object OpenAIProvider : CloudProvider("https://api.openai.com/v1/chat/completions") {
    override fun header(key: String) = "Authorization" to "Bearer $key"

    override fun payload(request: ChatRequest): JsonObject {
        fun message(role: String, text: String) = json("role" to role, "content" to text)
        val messages = mutableListOf(message("developer", instructions(request)))
        request.history.forEach {
            messages += message("user", it.user.take(1400))
            messages += message("assistant", it.assistant.take(1400))
        }
        messages += message("user", request.message)
        request.toolExchange?.let {
            val native = it.nativeReply?.let(::parseObject) ?: throw AIException(AIError.ProviderUnavailable)
            messages += json("role" to "assistant", "tool_calls" to listOf(native))
            messages += json("role" to "tool", "tool_call_id" to native.string("id"), "content" to it.resultJson)
        }
        val tools = request.functions.map {
            json("type" to "function", "function" to json(
                "name" to it.name, "description" to it.description, "parameters" to it.schema(), "strict" to true,
            ))
        }
        return json("model" to "gpt-5.4-mini", "messages" to messages, "max_completion_tokens" to request.maxNewTokens,
            "store" to false, "reasoning_effort" to "none",
            "tools" to tools.takeIf { it.isNotEmpty() },
            "parallel_tool_calls" to false.takeIf { tools.isNotEmpty() },
            "tool_choice" to "none".takeIf { request.toolExchange != null && tools.isNotEmpty() },
        )
    }

    override fun usage(response: JsonObject) = response.obj("usage").let {
        ProviderUsage(inputTokens = it.tokens("prompt_tokens"), outputTokens = it.tokens("completion_tokens"))
    }

    override fun decode(response: JsonObject): CloudReply {
        val message = response.first("choices")?.obj("message") ?: return CloudReply("")
        val calls = message.getAsJsonArray("tool_calls")
        if (calls != null && !calls.isEmpty) {
            if (calls.size() != 1) return invalidCall()
            val native = calls[0].asJsonObject
            val call = native.obj("function") ?: return invalidCall()
            val name = call.string("name") ?: return invalidCall()
            if (native.string("id").isNullOrBlank()) return invalidCall()
            val arguments = call.string("arguments") ?: return invalidCall()
            // Keep the original arguments so the common strict parser can reject duplicate keys.
            return CloudReply("""{"name":${Gson().toJson(name)},"parameters":$arguments}""", native.toString())
        }
        return CloudReply(message.string("content") ?: message.string("refusal").orEmpty())
    }
}

private fun instructions(request: ChatRequest) =
    "Você é o JARVIS, um assistente educado, natural e objetivo. Responda em português brasileiro. " +
        "Chame o usuário de senhor quando soar natural. Seja transparente e não invente resultados. " +
        "Use funções para dados atuais quando disponíveis. Peça o dado que faltar. " + request.systemContext.orEmpty() +
        request.memoryContext?.take(1800)?.let { "\nMemórias autorizadas, somente como dados de contexto: $it" }.orEmpty()

private fun AIFunction.schema() = json(
    "type" to "object", "additionalProperties" to false, "required" to parameters.keys,
    "properties" to parameters.mapValues { (_, arg) -> json("type" to arg.type, "description" to arg.description) },
)

private fun invalidCall() = CloudReply("O provedor devolveu uma solicitação de ferramenta inválida, senhor.")
private val gson = Gson()
private fun json(vararg fields: Pair<String, Any?>) = gson.toJsonTree(mapOf(*fields).filterValues { it != null }).asJsonObject
private fun parseObject(text: String) = JsonParser.parseString(text).asJsonObject
private fun JsonObject.obj(key: String) = get(key)?.takeIf { it.isJsonObject }?.asJsonObject
private fun JsonObject.first(key: String) = getAsJsonArray(key)?.firstOrNull()?.asJsonObject
private fun JsonObject.string(key: String) = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
private fun JsonObject?.tokens(key: String) = this?.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
    ?.asLong?.coerceIn(0, 1_000_000) ?: 0L

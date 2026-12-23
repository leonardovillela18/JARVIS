package br.com.jarvis.hybrid

import android.content.Context
import br.com.jarvis.ai.AIEngine
import br.com.jarvis.ai.AIError
import br.com.jarvis.ai.AIException
import br.com.jarvis.ai.AIProvider
import br.com.jarvis.ai.ChatRequest
import br.com.jarvis.ai.GenerationEvent
import br.com.jarvis.ai.ProviderUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LlamaAIProvider(private val engine: AIEngine) : AIEngine by engine

/** The selected provider is captured in ChatRequest so both inference phases use the same route. */
class HybridAIEngine(context: Context, localEngine: AIEngine, private val remoteAllowed: () -> Boolean = { true }) : AIEngine {
    private val local = LlamaAIProvider(localEngine)
    private val mutableSelected = MutableStateFlow(AIProvider.Llama)
    val selected = mutableSelected.asStateFlow()
    private val mutableUsage = MutableStateFlow<Map<AIProvider, ProviderUsage>>(emptyMap())
    val usage = mutableUsage.asStateFlow()
    private val mutableGeminiDiagnostic = MutableStateFlow<ProviderDiagnostic?>(null)
    val geminiDiagnostic = mutableGeminiDiagnostic.asStateFlow()
    private val mutableTechnicalHistory = MutableStateFlow(true)
    val technicalHistory = mutableTechnicalHistory.asStateFlow()
    private val transport = OfficialAITransport()
    private val store = CredentialStore(context.applicationContext)
    private val lock = Mutex()
    private var loaded = false
    private var cloud: CloudConfiguration? = null

    fun recordTechnicalHistory(enabled: Boolean) {
        mutableTechnicalHistory.value = enabled
    }

    suspend fun configure(provider: AIProvider, key: String = "", shareHistory: Boolean = false,
        shareMemory: Boolean = false, maxCalls: Int = 4): Boolean = lock.withLock {
        loadLocked()
        val cleanKey = key.trim().ifBlank { cloud?.takeIf { it.provider == provider }?.key.orEmpty() }
        val online = provider == AIProvider.Gemini || provider == AIProvider.OpenAI
        if (online && (cleanKey.length !in 12..512 || cleanKey.any { it.code !in 33..126 } || maxCalls !in 1..8)) {
            return@withLock false
        }
        val next = CloudConfiguration(provider, if (online) cleanKey else "", shareHistory && online,
            shareMemory && provider == AIProvider.Gemini, maxCalls.coerceIn(1, 8))
        try {
            withContext(Dispatchers.IO) { store.write(next) }
        } catch (_: java.io.IOException) {
            return@withLock false
        } catch (_: java.security.GeneralSecurityException) {
            return@withLock false
        } catch (_: SecurityException) {
            return@withLock false
        }
        cloud = next
        mutableGeminiDiagnostic.value = null
        mutableSelected.value = provider
        true
    }

    private suspend fun loadLocked() {
        if (loaded) return
        cloud = withContext(Dispatchers.IO) { store.read() }
        mutableSelected.value = cloud?.provider ?: AIProvider.Llama
        loaded = true
    }

    suspend fun options(): ProviderOptions = lock.withLock {
        loadLocked()
        ProviderOptions(mutableSelected.value, cloud?.shareMemory == true, cloud?.maxCalls ?: 4,
            cloud?.shareHistory == true)
    }

    suspend fun analyzeImage(question: String, jpeg: ByteArray): GeminiImageResult = withContext(Dispatchers.IO) {
        if (!remoteAllowed()) throw AIException(AIError.ProviderAuthentication)
        val session = lock.withLock {
            loadLocked()
            cloud?.takeIf { it.provider == AIProvider.Gemini }
        } ?: throw AIException(AIError.ProviderAuthentication)
        GeminiAIProvider.image(session.key, transport, question, jpeg) { recordUsage(AIProvider.Gemini, it) }
    }

    private fun recordUsage(provider: AIProvider, delta: ProviderUsage) {
        mutableUsage.update { previous ->
            val total = previous[provider] ?: ProviderUsage()
            previous + (provider to ProviderUsage(
                total.requests + delta.requests, total.inputTokens + delta.inputTokens,
                total.outputTokens + delta.outputTokens,
            ))
        }
    }

    suspend fun testGemini() {
        if (options().provider != AIProvider.Gemini) return
        mutableGeminiDiagnostic.value = ProviderDiagnostic.Testing
        try {
            generate(ChatRequest("diagnostic", "Responda apenas: conexão funcionando.",
                provider = AIProvider.Gemini, allowFunctions = false), diagnosticOnly = true).collect()
        } catch (_: AIException) {
            // generate stores the structured diagnostic; nothing from the server is shown verbatim.
        } finally {
            if (mutableGeminiDiagnostic.value == ProviderDiagnostic.Testing) mutableGeminiDiagnostic.value = null
        }
    }

    override fun generate(request: ChatRequest) = generate(request, diagnosticOnly = false)

    private fun generate(request: ChatRequest, diagnosticOnly: Boolean) = flow<GenerationEvent> {
        if (request.provider == AIProvider.Llama) {
            emitAll(local.generate(request))
            return@flow
        }
        if (!remoteAllowed()) throw AIException(AIError.ProviderAuthentication)
        val session = lock.withLock { cloud }?.takeIf { it.provider == request.provider }
            ?: throw AIException(AIError.ProviderAuthentication)
        val cloudRequest = request.copy(
            history = if (session.shareHistory && !diagnosticOnly) request.history.filter { it.carryContext }.takeLast(6) else emptyList(),
            memoryContext = request.memoryContext.takeIf { session.shareMemory && !diagnosticOnly },
        )
        val provider = when (request.provider) {
            AIProvider.Gemini -> GeminiAIProvider
            AIProvider.OpenAI -> OpenAIProvider
            AIProvider.Llama, AIProvider.Offline -> throw AIException(AIError.ModelMissing)
        }
        val generated = provider.generate(cloudRequest, session.key, transport) { delta ->
            recordUsage(request.provider, delta)
        }
        try {
            emitAll(generated)
            if (request.provider == AIProvider.Gemini) mutableGeminiDiagnostic.value = ProviderDiagnostic.Success
        } catch (error: AIException) {
            if (request.provider == AIProvider.Gemini) mutableGeminiDiagnostic.value = error.diagnostic()
            throw error
        }
    }
}

data class ProviderOptions(val provider: AIProvider, val shareMemory: Boolean, val maxCalls: Int, val shareHistory: Boolean)

internal class CloudConfiguration(val provider: AIProvider, val key: String, val shareHistory: Boolean,
    val shareMemory: Boolean, val maxCalls: Int)

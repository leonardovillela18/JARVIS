package br.com.jarvis

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.jarvis.ai.AIError
import br.com.jarvis.ai.AIProvider
import br.com.jarvis.hybrid.ProviderOptions
import br.com.jarvis.tool.AgentPhase
import br.com.jarvis.ai.AIException
import br.com.jarvis.ai.ChatRequest
import br.com.jarvis.ai.ChatTurn
import br.com.jarvis.ai.GenerationMetrics
import br.com.jarvis.ai.LlamaModel
import br.com.jarvis.ai.ModelManager
import br.com.jarvis.memory.MemoryEngine
import br.com.jarvis.memory.MemoryKind
import br.com.jarvis.speech.SpeechEngine
import br.com.jarvis.speech.SpeechException
import br.com.jarvis.speech.SpeechFailure
import br.com.jarvis.speech.SpeechOptions
import br.com.jarvis.tool.AppLaunchAnnouncement
import kotlinx.coroutines.withContext
import br.com.jarvis.speech.SpeechVoice
import br.com.jarvis.voice.RecognitionRoute
import br.com.jarvis.voice.VoiceEngine
import br.com.jarvis.voice.VoiceException
import br.com.jarvis.voice.VoiceFailure
import br.com.jarvis.voice.VoiceSupport
import br.com.jarvis.tool.AgentOrchestrator
import br.com.jarvis.tool.ToolApproval
import br.com.jarvis.tool.ToolCall
import br.com.jarvis.tool.ToolResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class VoicePhase { Idle, Preparing, Listening, Transcribing, Responding, Speaking }

data class VoiceState(
    val phase: VoicePhase = VoicePhase.Idle,
    val support: VoiceSupport? = null,
    val route: RecognitionRoute? = null,
    val allowSystem: Boolean = false,
    val transcript: String = "",
    val failure: VoiceFailure? = null,
    val recognitionErrorCode: Int? = null,
    val localServiceFailed: Boolean = false,
    val speechFailure: SpeechFailure? = null,
    val speakTextReplies: Boolean = true,
    val options: SpeechOptions = SpeechOptions(),
    val voices: List<SpeechVoice> = emptyList(),
    val loadingVoices: Boolean = false,
)

data class ChatState(
    val model: LlamaModel = LlamaModel.OneB,
    val installed: Set<LlamaModel> = emptySet(),
    val turns: List<ChatTurn> = emptyList(),
    val draft: String = "",
    val pending: String? = null,
    val partial: String = "",
    val temperature: Float = 0.6f,
    val maxTokens: Int = 128,
    val metrics: GenerationMetrics? = null,
    val managing: Boolean = false,
    val error: AIError? = null,
    val voice: VoiceState = VoiceState(),
    val approval: ToolApproval? = null,
    val toolExecuting: Boolean = false,
    val agentPhase: AgentPhase? = null,
    val toolResult: ToolResult? = null,
    val memoryNotice: MemoryNotice? = null,
    val unsaved: ChatTurn? = null,
) {
    val busy: Boolean get() = managing || pending != null || voice.phase != VoicePhase.Idle
    val hasModel: Boolean get() = model in installed
}

enum class MemoryNotice { Credential, Storage }

class ChatViewModel(
    private val agent: AgentOrchestrator,
    private val models: ModelManager,
    private val voiceEngine: VoiceEngine,
    private val speechEngine: SpeechEngine,
    private val memory: MemoryEngine,
    private val isForeground: () -> Boolean,
    private val recognitionUnavailableMessage: () -> String,
    private val providerOptions: suspend () -> ProviderOptions,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ChatState())
    val state = mutableState.asStateFlow()
    private var generation: Job? = null
    private val supportLock = Mutex()
    private var confirmation: CompletableDeferred<Boolean>? = null

    init {
        manage { }
        viewModelScope.launch { refreshSupport() }
        viewModelScope.launch {
            memory.observe(MemoryKind.Conversation, 30)
                .catch { mutableState.update { it.copy(memoryNotice = MemoryNotice.Storage) } }
                .collect { saved ->
                    mutableState.update {
                        it.copy(turns = saved.asReversed().map { item -> ChatTurn(item.title, item.text, item.recall) })
                    }
                }
        }
    }

    fun select(model: LlamaModel) {
        if (state.value.busy) return
        mutableState.update { it.copy(model = model, error = null) }
    }

    fun edit(text: String) = mutableState.update { it.copy(draft = text.take(4096)) }

    fun temperature(value: Float) = mutableState.update { it.copy(temperature = value) }

    fun maxTokens(value: Int) = mutableState.update { it.copy(maxTokens = value) }

    fun clear() {
        manage {
            memory.clearConversation()
            mutableState.update {
                it.copy(turns = emptyList(), metrics = null, error = null, toolResult = null, unsaved = null,
                    voice = it.voice.copy(transcript = ""))
            }
        }
    }

    fun importModel(model: LlamaModel, program: Uri, tokenizer: Uri) =
        manage { models.import(model, program, tokenizer) }

    fun removeModel(model: LlamaModel) = manage { models.remove(model) }

    fun cancel() {
        generation?.cancel()
    }

    fun confirmTool(approval: ToolApproval, accepted: Boolean) {
        if (state.value.approval === approval) confirmation?.complete(accepted)
    }

    fun declinePendingTool() {
        confirmation?.complete(false)
    }

    private suspend fun awaitApproval(approval: ToolApproval): Boolean = coroutineScope {
        val decision = CompletableDeferred<Boolean>()
        confirmation = decision
        mutableState.update { it.copy(approval = approval) }
        val prompt = approval.message?.takeIf { state.value.voice.phase == VoicePhase.Responding }?.let { message ->
            launch {
                try {
                    speechEngine.speak(message, state.value.voice.options) { }
                } catch (failure: SpeechException) {
                    updateVoice { it.copy(speechFailure = failure.reason) }
                }
            }
        }
        try {
            decision.await()
        } finally {
            prompt?.cancel()
            confirmation = null
            mutableState.update { it.copy(approval = null) }
        }
    }

    fun askCamera(question: String) {
        if (state.value.busy || question.isBlank()) return
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val answer = runTurn("Pergunta visual: " + question.trim().take(480), clearDraft = false)
            if (state.value.voice.speakTextReplies) speakResponse(answer)
        }
    }

    fun send() {
        val previous = state.value
        if (previous.busy || previous.draft.isBlank()) return
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            updateVoice { it.copy(transcript = "", route = null, failure = null,
                recognitionErrorCode = null, speechFailure = null) }
            val response = runTurn(previous.draft.trim(), clearDraft = true)
            if (previous.voice.speakTextReplies) speakResponse(response)
        }
    }

    fun navigateHomeByVoice() {
        if (state.value.busy) return
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            speakResponse(runTurn("Me leve para casa", clearDraft = false))
        }
    }

    fun startVoice() {
        val previous = state.value
        if (previous.busy) return
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            updateVoice { it.copy(phase = VoicePhase.Preparing, transcript = "",
                failure = null, recognitionErrorCode = null, speechFailure = null, route = null) }
            mutableState.update { it.copy(error = null, toolResult = null) }
            try {
                val voice = previous.voice
                val refreshRequired = voice.support != null && voice.support.route(voice.allowSystem) == null
                val support = refreshSupport(force = refreshRequired)
                val route = support.route(voice.allowSystem)
                    ?: throw VoiceException(if (support.systemAvailable) VoiceFailure.LocalUnavailable else VoiceFailure.Unavailable)
                updateVoice { it.copy(route = route) }
                val text = voiceEngine.recognize(
                    route,
                    onListening = { updateVoice { it.copy(phase = VoicePhase.Listening) } },
                    onPartial = { partial ->
                        updateVoice {
                            it.copy(
                                phase = if (it.phase == VoicePhase.Transcribing) it.phase else VoicePhase.Listening,
                                transcript = partial.take(4096),
                            )
                        }
                    },
                    onSpeechEnded = { updateVoice { it.copy(phase = VoicePhase.Transcribing) } },
                ).take(4096)
                ensureActive()
                updateVoice { it.copy(phase = VoicePhase.Responding, transcript = text,
                    localServiceFailed = it.localServiceFailed && route != RecognitionRoute.OnDevice) }
                var launchAnnouncement: String? = null
                val response = withContext(AppLaunchAnnouncement { announcement ->
                    speakResponse(announcement, after = VoicePhase.Responding)
                    launchAnnouncement = announcement
                }) { runTurn(text, clearDraft = false) }
                if (response != launchAnnouncement) speakResponse(response, after = VoicePhase.Responding)
            } catch (failure: VoiceException) {
                updateVoice {
                    val failedLocally = it.route == RecognitionRoute.OnDevice && failure.reason.allowsAlternative
                    it.copy(failure = failure.reason, recognitionErrorCode = failure.androidCode,
                        localServiceFailed = it.localServiceFailed || failedLocally)
                }
                if (failure.reason in setOf(VoiceFailure.Network, VoiceFailure.Disconnected, VoiceFailure.Service)) {
                    speakResponse(recognitionUnavailableMessage(), after = VoicePhase.Responding)
                }
            } finally {
                updateVoice {
                    val finalTranscript = if (it.phase == VoicePhase.Responding || it.phase == VoicePhase.Speaking) {
                        it.transcript
                    } else {
                        ""
                    }
                    it.copy(phase = VoicePhase.Idle, transcript = finalTranscript)
                }
            }
        }
    }

    fun stopVoice() {
        if (state.value.voice.phase != VoicePhase.Idle) cancel()
    }

    fun microphoneDenied() = updateVoice {
        it.copy(failure = VoiceFailure.Permission, recognitionErrorCode = null, speechFailure = null)
    }

    fun allowSystemRecognition(value: Boolean) {
        if (!state.value.busy) updateVoice {
            it.copy(allowSystem = value, failure = null, recognitionErrorCode = null, route = null)
        }
    }

    fun speechOptions(value: SpeechOptions) {
        if (!state.value.busy) updateVoice { it.copy(options = value, speechFailure = null) }
    }

    fun speakTextReplies(value: Boolean) {
        if (!state.value.busy) updateVoice { it.copy(speakTextReplies = value, speechFailure = null) }
    }

    fun loadVoices() {
        if (state.value.voice.loadingVoices || state.value.busy) return
        updateVoice { it.copy(loadingVoices = true, speechFailure = null) }
        viewModelScope.launch {
            try {
                val voices = speechEngine.voices()
                updateVoice {
                    it.copy(voices = voices, speechFailure = if (voices.isEmpty()) SpeechFailure.MissingVoice else null)
                }
            } catch (failure: SpeechException) {
                updateVoice { it.copy(speechFailure = failure.reason) }
            } finally {
                updateVoice { it.copy(loadingVoices = false) }
            }
        }
    }

    private suspend fun refreshSupport(force: Boolean = false): VoiceSupport = supportLock.withLock {
        if (!force) state.value.voice.support?.let { return@withLock it }
        val support = voiceEngine.support()
        updateVoice { it.copy(support = support) }
        support
    }

    private fun updateVoice(transform: (VoiceState) -> VoiceState) =
        mutableState.update { it.copy(voice = transform(it.voice)) }

    private suspend fun speakResponse(text: String?, after: VoicePhase = VoicePhase.Idle) {
        if (text.isNullOrBlank() || !isForeground()) return
        val options = state.value.voice.options
        updateVoice { it.copy(phase = VoicePhase.Speaking, speechFailure = null) }
        try {
            speechEngine.speak(text, options) { }
        } catch (failure: SpeechException) {
            updateVoice { it.copy(speechFailure = failure.reason) }
        } finally {
            updateVoice { it.copy(phase = after) }
        }
    }

    private suspend fun runTurn(message: String, clearDraft: Boolean): String? {
        val previous = state.value
        mutableState.update {
            it.copy(pending = message, draft = if (clearDraft) "" else it.draft, partial = "", metrics = null,
                error = null, toolResult = null, memoryNotice = null, unsaved = null)
        }
        var response: String? = null
        try {
            val options = providerOptions()
            val provider = options.provider
            val history = try {
                memory.observe(MemoryKind.Conversation, 8).first().asReversed().map {
                    ChatTurn(it.title, it.text, it.recall)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                emptyList()
            }
            val answer = agent.respond(
                ChatRequest(previous.model.id, message, history, previous.temperature, previous.maxTokens,
                    provider = provider, maxToolCalls = options.maxCalls, shareMemory = options.shareMemory),
                confirm = ::awaitApproval,
                onExecuting = { mutableState.update { it.copy(toolExecuting = true) } },
                onResult = { result -> mutableState.update { it.copy(toolExecuting = false, toolResult = result, partial = "") } },
                onText = { delta -> mutableState.update { it.copy(partial = it.partial + delta) } },
                modelAvailable = provider == AIProvider.Gemini || provider == AIProvider.OpenAI ||
                    (provider == AIProvider.Llama && previous.hasModel),
                localModelAvailable = previous.hasModel,
                onPhase = { phase -> mutableState.update { it.copy(agentPhase = phase) } },
            )
            response = answer.text
            val notice = try {
                if (!answer.persist || memory.recordTurn(message, answer.text, answer.carryContext)) null
                else MemoryNotice.Credential
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                MemoryNotice.Storage
            }
            mutableState.update {
                it.copy(metrics = answer.metrics, memoryNotice = notice,
                    unsaved = if (notice != null || !answer.persist) ChatTurn(message, answer.text, false) else null)
            }
        } catch (error: AIException) {
            mutableState.update { it.copy(error = error.reason) }
        } finally {
            mutableState.update {
                it.copy(
                    pending = null,
                    toolExecuting = false,
                    agentPhase = null,
                    partial = "",
                    draft = if (response == null && it.toolResult == null && clearDraft && it.draft.isEmpty()) message else it.draft,
                )
            }
        }
        return response
    }

    fun testTool(call: ToolCall, label: String) {
        if (state.value.busy) return
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            mutableState.update { it.copy(pending = label, toolResult = null, error = null) }
            try {
                val answer = agent.executeLocal(call, ::awaitApproval,
                    onExecuting = { mutableState.update { it.copy(toolExecuting = true) } },
                    onResult = { result -> mutableState.update { it.copy(toolResult = result) } },
                )
                if (state.value.voice.speakTextReplies) speakResponse(answer.text)
            } finally {
                mutableState.update { it.copy(pending = null, toolExecuting = false) }
            }
        }
    }

    private fun manage(operation: suspend () -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(managing = true, error = null) }
        viewModelScope.launch {
            try {
                operation()
            } catch (error: AIException) {
                mutableState.update { it.copy(error = error.reason) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(memoryNotice = MemoryNotice.Storage) }
            } finally {
                val installed = models.installed()
                mutableState.update { it.copy(managing = false, installed = installed) }
            }
        }
    }
}

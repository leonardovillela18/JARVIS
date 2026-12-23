package br.com.jarvis

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.jarvis.ai.AIError
import br.com.jarvis.ai.AIProvider
import br.com.jarvis.hybrid.ProviderOptions
import br.com.jarvis.tool.AgentPhase
import br.com.jarvis.tool.AgentAnswer
import br.com.jarvis.intelligence.Decision
import br.com.jarvis.intelligence.Intent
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
    val listeningStop:Boolean=false,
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

class ChatViewModel internal constructor(
    internal val expansion: Expansion,
    internal val assistant: AssistantVoice,
    private val farewell: () -> String,
    private val repeatMessage: () -> String,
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
        viewModelScope.launch {
            assistant.store.settings.collect { prefs ->
                updateVoice { it.copy(options = prefs.speech, speakTextReplies = prefs.readText) }
            }
        }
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
        expansion.core?.reset()
        agent.clearReferences()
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

    private var cancelListener: Job? = null
    private var spokenApproval: Job? = null
    private val listeningForCancel = MutableStateFlow(false)
    internal val cancelListening = listeningForCancel.asStateFlow()

    fun listenCancel() {
        val active = expansion.plan.value ?: return
        if (listeningForCancel.value || !isForeground()) return
        val parent = generation ?: return
        val ownsAudio = state.value.voice.phase == VoicePhase.Responding
        cancelListener = viewModelScope.launch {
            listeningForCancel.value = true
            try {
                if (spokenApproval != null) {
                    spokenApproval?.join()
                    kotlinx.coroutines.delay(450)
                }
                if (active !== expansion.plan.value) return@launch
                suspend fun recognizeStop() {
                    if (voiceEngine.support().route(false) != RecognitionRoute.OnDevice) {
                        updateVoice { it.copy(failure = VoiceFailure.LocalUnavailable) }
                        return
                    }
                    val heard = kotlinx.coroutines.withTimeoutOrNull(6000) {
                        voiceEngine.recognize(RecognitionRoute.OnDevice, {}, {}, {})
                    } ?: return
                    if (active === expansion.plan.value && br.com.jarvis.utility.normalize(heard) in
                        setOf("pode parar o que esta fazendo", "cancela tudo", "pode cancelar tudo", "cancele tudo", "cancele a rotina", "cancelar rotina", "cancele", "pare", "pode parar")) parent.cancel()
                }
                if (ownsAudio) recognizeStop() else assistant.audio.useAudio { recognizeStop() }
            } catch (failure: VoiceException) {
                updateVoice { it.copy(failure = failure.reason) }
            } finally { listeningForCancel.value = false }
        }
    }

    fun cancel() {
        cancelListener?.cancel()
        generation?.cancel()
    }

    fun confirmTool(approval: ToolApproval, accepted: Boolean) {
        if (state.value.approval === approval) confirmation?.complete(accepted)
    }

    fun declinePendingTool() {
        confirmation?.complete(false)
    }

    private suspend fun awaitApproval(approval: ToolApproval): Boolean = coroutineScope {
        cancelListener?.cancel()
        cancelListener?.join()
        val hideMessage = approval.call.name=="autorizarPessoal" &&
            approval.call.text("tipo") in setOf("whatsapp","reply","mail") && try {
                expansion.organization.profile.values.first()["leitura privada"]=="silenciosa"
            } catch (error: CancellationException) { throw error } catch (_: Exception) { true }
        val decision = CompletableDeferred<Boolean>()
        confirmation = decision
        mutableState.update { it.copy(approval = approval) }
        val prompt = approval.message?.takeUnless { hideMessage }?.takeIf { state.value.voice.phase == VoicePhase.Responding && assistant.store.settings.value.replies }?.let { message ->
            launch {
                try {
                    if (!isForeground()) return@launch
                    assistant.audio.playback { speechEngine.speak(message, state.value.voice.options) {} }
                    if (approval.call.name == "autorizarPessoal" && approval.call.text("tipo") in setOf("whatsapp","maps") &&
                        expansion.plan.value == null && voiceEngine.support().route(false) == RecognitionRoute.OnDevice) {
                        kotlinx.coroutines.delay(500)
                        if (decision.isCompleted || !isForeground()) return@launch
                        val heard = kotlinx.coroutines.withTimeoutOrNull(7500) {
                            voiceEngine.recognize(RecognitionRoute.OnDevice, {}, {}, {}, timeoutMs = 6500)
                        }
                        if (isForeground() && state.value.approval === approval) {
                            when (br.com.jarvis.utility.normalize(heard.orEmpty())) {
                                "sim","confirmo","pode abrir" -> decision.complete(true)
                                "nao","cancelar","cancele" -> decision.complete(false)
                            }
                        }
                    }
                } catch (failure: VoiceException) {
                    updateVoice { it.copy(failure = failure.reason) }
                } catch (failure: SpeechException) {
                    updateVoice { it.copy(speechFailure = failure.reason) }
                }
            }
        }
        spokenApproval = prompt
        try {
            decision.await()
        } finally {
            prompt?.cancel()
            withContext(kotlinx.coroutines.NonCancellable) { prompt?.join() }
            spokenApproval = null
            cancelListener?.cancel()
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

    fun runRoutine(title: String) {
        if (state.value.busy) return
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val answer = runTurn("Execute minha rotina de $title", clearDraft = false)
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

    fun startVoice(testOnly: Boolean = false, initial: String? = null) {
        if (state.value.busy || generation?.isActive == true) return
        updateVoice { it.copy(phase = VoicePhase.Preparing, transcript = "",
            failure = null, recognitionErrorCode = null, speechFailure = null, route = null) }
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                assistant.audio.useAudio { conversation(testOnly, initial) }
            } catch (failure: VoiceException) {
                assistant.audio.failed(failure.androidCode)
                updateVoice {
                    val failedLocally = it.route == RecognitionRoute.OnDevice && failure.reason.allowsAlternative
                    it.copy(failure = failure.reason, recognitionErrorCode = failure.androidCode,
                        localServiceFailed = it.localServiceFailed || failedLocally)
                }
                if (!testOnly && assistant.store.settings.value.replies &&
                    failure.reason in setOf(VoiceFailure.Network, VoiceFailure.Disconnected, VoiceFailure.Service)) {
                    speakResponse(recognitionUnavailableMessage(), after = VoicePhase.Responding)
                }
                if (!testOnly && failure.reason == VoiceFailure.Uncertain && assistant.store.settings.value.replies) {
                    speakResponse(repeatMessage(), after = VoicePhase.Responding)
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

    private suspend fun conversation(testOnly: Boolean, initial: String?) {
        val voice = state.value.voice
        val support = refreshSupport(force = voice.support?.route(voice.allowSystem) == null)
        val route = support.route(initial == null && voice.allowSystem && expansion.core?.offline != true)
            ?: throw VoiceException(if (support.systemAvailable) VoiceFailure.LocalUnavailable else VoiceFailure.Unavailable)
        val settings = assistant.store.settings.value
        val hints = if (route == RecognitionRoute.OnDevice && !testOnly) {
            kotlinx.coroutines.withTimeoutOrNull(600) { localHints() }.orEmpty()
        } else emptyList()
        var previousAnswer: String? = null
        while (isForeground()) {
            val follow = previousAnswer != null
            assistant.audio.phase(if (follow) AudioPhase.FollowUp else AudioPhase.Initializing)
            updateVoice { it.copy(route = route, phase = VoicePhase.Preparing, transcript = "") }
            val started = System.nanoTime()
            val text = if (!follow && initial != null) initial.take(4096) else try {
                kotlinx.coroutines.withTimeoutOrNull(if (follow) settings.seconds * 1000L else 100_000L) {
                    voiceEngine.recognize(route,
                        onListening = {
                            assistant.audio.phase(AudioPhase.Listening)
                            updateVoice { it.copy(phase = VoicePhase.Listening) }
                        },
                        onPartial = { partial ->
                            updateVoice { it.copy(transcript = partial.take(4096)) }
                        },
                        onSpeechEnded = {
                            assistant.audio.phase(AudioPhase.Transcribing)
                            updateVoice { it.copy(phase = VoicePhase.Transcribing) }
                        },
                        hints = hints,
                        timeoutMs = if (follow) settings.seconds * 1000L else 30_000L,
                    ).take(4096)
                } ?: return
            } catch (failure: VoiceException) {
                if (follow && failure.reason in setOf(VoiceFailure.NoSpeech, VoiceFailure.Timeout)) return
                throw failure
            }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!isForeground()) return
            if (initial == null || follow) assistant.audio.transcribed((System.nanoTime() - started) / 1_000_000)
            assistant.audio.phase(AudioPhase.Processing)
            updateVoice { it.copy(phase = VoicePhase.Responding, transcript = text,
                localServiceFailed = it.localServiceFailed && route != RecognitionRoute.OnDevice) }
            if (testOnly) return
            if (follow && br.com.jarvis.voice.endsConversation(text)) {
                if (settings.replies && br.com.jarvis.voice.normalizedSpeech(text).startsWith("obrigad")) {
                    speakResponse(farewell(), after = VoicePhase.Responding, ownsAudio = true)
                }
                return
            }
            var launchAnnouncement: String? = null
            val control = br.com.jarvis.voice.normalizedSpeech(text)
            val response = if (previousAnswer != null && control in playbackControls) {
                val options = state.value.voice.options
                when (control) {
                    "fale mais devagar" -> updateVoice { it.copy(options = options.copy(rate = maxOf(.5f, options.rate - .2f))) }
                    "fale mais rapido" -> updateVoice { it.copy(options = options.copy(rate = minOf(2f, options.rate + .2f))) }
                }
                if (control == "resuma") previousAnswer.substringBefore(". ").take(300) else previousAnswer
            } else withContext(AppLaunchAnnouncement { announcement ->
                if (settings.replies) speakResponse(announcement, after = VoicePhase.Responding, ownsAudio = true)
                launchAnnouncement = announcement
            }) { runTurn(text, clearDraft = false) }
            if (settings.replies && response != launchAnnouncement) {
                if(settings.interruptible && route==RecognitionRoute.OnDevice && response!=null && isForeground()) {
                    val stopped=coroutineScope {
                        val speech=launch { speakResponse(response,after=VoicePhase.Responding,ownsAudio=true) }
                        var stop=false
                        val listener=launch {
                            try {
                                val heard=kotlinx.coroutines.withTimeoutOrNull(8000) {
                                    voiceEngine.recognize(RecognitionRoute.OnDevice,
                                        {updateVoice { it.copy(listeningStop=true) }},{},{},timeoutMs=7500)
                                }
                                if(isForeground() && heard!=null && isSpeechStop(heard)) {
                                    stop=true
                                    speech.cancel()
                                }
                            } catch(_:VoiceException) {
                                // Optional stop recognition never resubmits text or retries a tool.
                            } finally { updateVoice { it.copy(listeningStop=false) } }
                        }
                        speech.join()
                        listener.cancel()
                        listener.join()
                        stop
                    }
                    if(stopped)return
                } else speakResponse(response, after = VoicePhase.Responding, ownsAudio = true)
            }
            if (settings.seconds == 0 || response.isNullOrBlank() || launchAnnouncement != null ||
                state.value.voice.speechFailure != null || !isForeground()) return
            previousAnswer = response
            kotlinx.coroutines.delay(450)
        }
    }

    private val playbackControls = setOf("repita", "resuma", "fale mais devagar", "fale mais rapido")

    private suspend fun localHints(): List<String> {
        val recent = state.value.turns.lastOrNull()?.takeIf { it.carryContext }?.user.orEmpty()
        val context = br.com.jarvis.voice.Transcription.terms.filter { recent.contains(it, ignoreCase = true) }
        return context + assistant.appHints()
    }

    fun stopVoice() {
        cancelListener?.cancel()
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
        if (!state.value.busy) assistant.store.update(assistant.store.settings.value.copy(speech = value))
    }

    fun speakTextReplies(value: Boolean) {
        if (!state.value.busy) assistant.store.update(assistant.store.settings.value.copy(readText = value))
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

    private suspend fun speakResponse(text: String?, after: VoicePhase = VoicePhase.Idle, ownsAudio: Boolean = false) {
        if (text.isNullOrBlank() || !isForeground()) return
        val options = state.value.voice.options
        updateVoice { it.copy(phase = VoicePhase.Speaking, speechFailure = null) }
        try {
            suspend fun play() = assistant.audio.playback { speechEngine.speak(text, options) {} }
            if (ownsAudio) play() else assistant.audio.useAudio { play() }
        } catch (failure: SpeechException) {
            updateVoice { it.copy(speechFailure = failure.reason) }
        } finally {
            updateVoice { it.copy(phase = after) }
        }
    }

    private var addressCount = 0
    private suspend fun runTurn(message: String, clearDraft: Boolean): String? {
        val previous = state.value
        mutableState.update {
            it.copy(pending = message, draft = if (clearDraft) "" else it.draft, partial = "", metrics = null,
                error = null, toolResult = null, memoryNotice = null, unsaved = null)
        }
        var response: String? = null
        var speakPrivate = false
        try {
            val core = expansion.core
            val decision = core?.begin(message) ?: Decision(Intent.Pass,message)
            val input = decision.input
            val answer = if (decision.answer) AgentAnswer(input,null,false,false)
            else if (decision.intent==Intent.Contact) agent.executeLocal(
                namedCall("discarContato","nome" to decision.entity), ::awaitApproval,
                { mutableState.update { it.copy(toolExecuting=true) } },
                { result -> mutableState.update { it.copy(toolExecuting=false,toolResult=result) } })
            else expansion.respond(input, ::awaitApproval, decision.device) {
                mutableState.update { it.copy(toolExecuting = true) }
            } ?: run {
                val options = providerOptions()
                val provider = core?.route(options.provider,previous.hasModel,input) ?: options.provider
                val history = try {
                    memory.observe(MemoryKind.Conversation, 8).first().asReversed().map {
                        ChatTurn(it.title, it.text, it.recall)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    emptyList()
                }
                core?.trace?.update { it.copy(route="${provider.name} · ${core.mode.value.name}") }
                val profile = try { expansion.organization.profile.values.first() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { emptyMap() }
                val depth = if(core?.mode?.value==Processing.Quality)
                    " Verifique a consistência das conclusões e explicite lacunas e incertezas." else ""
                val style = listOf("personalidade","tamanho das respostas","humor").mapNotNull { key ->
                    val value = profile[key] ?: return@mapNotNull null
                    if(value in modes + listOf("curtas","equilibradas","detalhadas","sim","nao")) "$key = $value" else null
                }.joinToString(". ")
                agent.respond(
                    ChatRequest(previous.model.id, input, history, previous.temperature, previous.maxTokens,
                        systemContext = style + depth,
                        provider = provider, maxToolCalls = core?.limit(options.maxCalls) ?: options.maxCalls, shareMemory = options.shareMemory),
                    confirm = ::awaitApproval,
                    onExecuting = {
                        if (state.value.voice.phase == VoicePhase.Responding) assistant.audio.phase(AudioPhase.Executing)
                        mutableState.update { it.copy(toolExecuting = true) }
                    },
                    onResult = { result -> mutableState.update { it.copy(toolExecuting = false, toolResult = result, partial = "") } },
                    onText = { delta -> mutableState.update { it.copy(partial = it.partial + delta) } },
                    modelAvailable = provider == AIProvider.Gemini || provider == AIProvider.OpenAI ||
                        (provider == AIProvider.Llama && previous.hasModel),
                    localModelAvailable = previous.hasModel,
                    onPhase = { phase -> mutableState.update { it.copy(agentPhase = phase) } },
                )
            }
            if (core?.trace?.value?.route=="Regras locais") agent.clearReferences()
            val suggestion = core?.finish(decision).orEmpty()
            cancelListener?.cancel()
            cancelListener?.join()
            val styled = try {
                val prefs = expansion.organization.profile.values.first()
                speakPrivate = prefs["leitura privada"]!="silenciosa"
                val body = if (decision.intent==Intent.Weather && decision.date.isNotBlank() &&
                    core?.trace?.value?.tool=="consultarPrevisao") state.value.toolResult?.forecastFor(decision.date) ?: answer.text
                    else answer.text
                presentation(body + suggestion, if (prefs["frequencia do nome"]!="nunca" && (++addressCount % 4 == 1 || prefs["frequencia do nome"]=="sempre")) prefs
                    else prefs-"tratamento")
            } catch (e: CancellationException) { throw e } catch (_: Exception) { answer.text }
            response = styled
            val notice = try {
                if (!answer.persist || memory.recordTurn(message, styled, answer.carryContext)) null
                else MemoryNotice.Credential
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                MemoryNotice.Storage
            }
            mutableState.update {
                it.copy(metrics = answer.metrics, memoryNotice = notice,
                    unsaved = if (notice != null || !answer.persist) ChatTurn(message, styled, false) else null)
            }
        } catch (error: AIException) {
            expansion.core?.trace?.update { it.copy(state=error.reason.name,failures=(it.failures+error.reason.name).takeLast(4)) }
            mutableState.update { it.copy(error = error.reason) }
        } finally {
            cancelListener?.cancel()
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
        if (!speakPrivate) {
            if (personalCall(message)!=null || expansion.core?.trace?.value?.tool in listOf("consultarPessoal","autorizarPessoal"))
                return "Confira a resposta na tela."
        }
        return response
    }

    fun testTool(call: ToolCall, label: String) {
        if (state.value.busy) return
        generation = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            mutableState.update { it.copy(pending = label, toolResult = null, error = null) }
            try {
                val answer = agent.executeLocal(call, ::awaitApproval,
                    onExecuting = {
                    if (state.value.voice.phase == VoicePhase.Responding) assistant.audio.phase(AudioPhase.Executing)
                    mutableState.update { it.copy(toolExecuting = true) }
                },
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

package br.com.jarvis

import br.com.jarvis.memory.RoomMemoryRepository
import br.com.jarvis.memory.RoomMemoryRepository.VoiceSlot
import br.com.jarvis.speech.SpeechOptions
import br.com.jarvis.voice.WakePhrase
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class VoicePreferences(
    val screenOff: Boolean = false, val locked: Boolean = false, val sensitivity: Float = 1f,
    val seconds: Int = 0, val tone: Boolean = false, val vibrate: Boolean = false,
    val noise: Boolean = false, val energy: Int = 1, val replies: Boolean = true,
    val speech: SpeechOptions = SpeechOptions(), val readText: Boolean = true, val combined: Boolean = false,
    val calibrate: Boolean = false, val interruptible: Boolean = false,
) {
    init {
        require(seconds in windows && energy in 0..2 && sensitivity in .8f..1.15f)
    }

    fun encode(): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use {
            it.writeBoolean(screenOff)
            it.writeBoolean(locked)
            it.writeFloat(sensitivity)
            it.writeInt(seconds)
            it.writeBoolean(tone)
            it.writeBoolean(vibrate)
            it.writeBoolean(noise)
            it.writeInt(energy)
            it.writeBoolean(replies)
            it.writeFloat(speech.rate)
            it.writeFloat(speech.pitch)
            it.writeUTF(speech.voiceId.orEmpty())
            it.writeBoolean(speech.robotic)
            it.writeBoolean(readText)
            it.writeBoolean(combined)
            it.writeBoolean(calibrate)
            it.writeBoolean(interruptible)
        }
    }.toByteArray()

    companion object {
        val windows = listOf(0, 5, 10, 15, 30, 60)
        fun decode(data: ByteArray) = DataInputStream(data.inputStream()).use {
            VoicePreferences(it.readBoolean(), it.readBoolean(), it.readFloat(), it.readInt(),
                it.readBoolean(), it.readBoolean(), it.readBoolean(), it.readInt(), it.readBoolean(),
                SpeechOptions(it.readFloat(), it.readFloat(), it.readUTF().ifEmpty { null }, it.readBoolean()),
                it.readBoolean(), it.readBoolean(), it.readBoolean(), it.available()>0 && it.readBoolean())
        }
    }
}

internal enum class AudioPhase(val label: Int) {
    Disabled(R.string.audio_idle), Initializing(R.string.audio_start), Waiting(R.string.audio_wait),
    Detected(R.string.audio_detected), Listening(R.string.audio_listen), Transcribing(R.string.audio_decode),
    Processing(R.string.audio_process), Executing(R.string.audio_execute), Speaking(R.string.audio_speak),
    FollowUp(R.string.audio_follow), Paused(R.string.audio_pause), Recovering(R.string.audio_retry),
    Error(R.string.audio_error)
}

internal data class VoiceMetrics(
    val phase: AudioPhase = AudioPhase.Disabled, val activations: Int = 0, val failures: Int = 0,
    val latency: Long? = null, val code: Int? = null,
)

internal class AudioSession {
    private val lock = Mutex()
    @Volatile private var owner: Job? = null
    private var quietUntil = 0L

    fun interrupt() { owner?.cancel() }

    private val requests = MutableStateFlow(0)
    val demand = requests.asStateFlow()
    private val stats = MutableStateFlow(VoiceMetrics())
    val metrics = stats.asStateFlow()

    fun phase(value: AudioPhase) = stats.update { it.copy(phase = value) }

    suspend fun <T> playback(block: suspend () -> T): T {
        phase(AudioPhase.Speaking)
        return try {
            block()
        } finally {
            quietUntil = System.nanoTime() + 450_000_000
        }
    }
    fun activated() = stats.update { it.copy(phase = AudioPhase.Detected, activations = it.activations + 1) }
    fun failed(code: Int? = null) = stats.update {
        it.copy(phase = AudioPhase.Error, failures = it.failures + 1, code = code ?: it.code)
    }
    fun transcribed(ms: Long) = stats.update { it.copy(latency = ms) }

    suspend fun <T> useAudio(background: Boolean = false, block: suspend () -> T): T {
        if (!background) requests.update { it + 1 }
        try {
            return lock.withLock {
                currentCoroutineContext().ensureActive()
                owner = currentCoroutineContext()[Job]
                phase(AudioPhase.Initializing)
                try {
                    val quiet = (quietUntil - System.nanoTime()) / 1_000_000
                    if (quiet > 0) delay(quiet)
                    block()
                } finally {
                    owner = null
                    if (stats.value.phase != AudioPhase.Error) phase(AudioPhase.Disabled)
                }
            }
        } finally {
            if (!background) requests.update { it - 1 }
        }
    }
}

internal class VoiceStore(private val memory: RoomMemoryRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writes = Mutex()
    private var saving: Job? = null
    private val preferences = MutableStateFlow(VoicePreferences())
    val settings = preferences.asStateFlow()
    val saved = MutableStateFlow<WakeChoice?>(null)
    val error = MutableStateFlow(false)
    val loaded = MutableStateFlow(false)

    init {
        scope.launch {
            safely {
                memory.loadVoice(VoiceSlot.Settings)?.let { preferences.value = VoicePreferences.decode(it) }
                memory.loadVoice(VoiceSlot.Profile)?.let { saved.value = WakeChoice.entries[it.first().toInt()] }
            }
            loaded.value = true
        }
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            error.value = true
        }
    }

    fun update(value: VoicePreferences) {
        if (!loaded.value) return
        preferences.value = value
        saving?.cancel()
        saving = scope.launch {
            delay(180)
            writes.withLock {
                if (settings.value == value) safely { memory.saveVoice(VoiceSlot.Settings, value.encode()) }
            }
        }
    }

    suspend fun save(choice: WakeChoice, phrase: WakePhrase?) = writes.withLock {
        safely {
            memory.saveVoice(VoiceSlot.Profile, phrase?.let { byteArrayOf(choice.ordinal.toByte()) + it.encode() })
            saved.value = choice.takeIf { phrase != null }
        }
    }

    fun erase() { scope.launch { save(WakeChoice.Portuguese, null) } }

    suspend fun restore(): WakePhrase? {
        var profile: WakePhrase? = null
        safely {
            val bytes = requireNotNull(memory.loadVoice(VoiceSlot.Profile))
            require(bytes.first().toInt() == saved.value?.ordinal)
            profile = withContext(Dispatchers.Default) { WakePhrase.decode(bytes.copyOfRange(1, bytes.size)) }
        }
        return profile
    }
}

/** Only the random identifier travels in an Activity intent. Confined to the main thread. */
internal class InvocationTickets(private val clock: () -> Long) {
    private var token: String? = null
    private var expiry = 0L
    private var invocation: AssistantVoice.Invocation? = null

    fun issue(value: AssistantVoice.Invocation): String {
        val id = java.util.UUID.randomUUID().toString()
        token = id
        expiry = clock() + 8000
        invocation = value
        return id
    }

    fun consume(id: String?): AssistantVoice.Invocation? {
        if (id == null || token != id) return null
        val result = invocation
        clear()
        return result.takeIf { clock() <= expiry }
    }

    fun clear() {
        token = null
        invocation = null
    }
}

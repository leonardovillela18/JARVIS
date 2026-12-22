package br.com.jarvis.voice

enum class OfflineRecognition { Installed, ServiceAvailable, MissingLanguage, Unavailable }
enum class RecognitionRoute { OnDevice, System }
enum class VoiceFailure {
    Busy, Limited, Client, Server, Uncertain, Permission, Unavailable, LocalUnavailable, Language, NoSpeech, Network, Disconnected, Audio, Timeout, Service;

    val allowsAlternative: Boolean
        get() = when (this) {
            Server, Client, Unavailable, LocalUnavailable, Language, Network, Disconnected, Timeout, Service -> true
            Busy, Limited, Uncertain, Permission, NoSpeech, Audio -> false
        }
}

class VoiceException(val reason: VoiceFailure, cause: Throwable? = null, val androidCode: Int? = null) :
    Exception(reason.name, cause)

data class VoiceSupport(val offline: OfflineRecognition, val systemAvailable: Boolean) {
    fun route(allowSystem: Boolean): RecognitionRoute? = when {
        allowSystem && systemAvailable -> RecognitionRoute.System
        offline == OfflineRecognition.Installed || offline == OfflineRecognition.ServiceAvailable -> RecognitionRoute.OnDevice
        else -> null
    }
}

/** One explicitly started utterance. Cancellation releases capture before returning. */
interface VoiceEngine {
    suspend fun recorded(pcm: ByteArray): String? = null
    suspend fun support(): VoiceSupport
    suspend fun recognize(
        route: RecognitionRoute,
        onListening: () -> Unit,
        onPartial: (String) -> Unit,
        onSpeechEnded: () -> Unit,
        hints: List<String> = emptyList(),
        timeoutMs: Long = 30_000,
    ): String
}

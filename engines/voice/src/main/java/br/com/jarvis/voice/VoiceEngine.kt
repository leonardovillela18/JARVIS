package br.com.jarvis.voice

enum class OfflineRecognition { Installed, ServiceAvailable, MissingLanguage, Unavailable }
enum class RecognitionRoute { OnDevice, System }
enum class VoiceFailure {
    Permission, Unavailable, LocalUnavailable, Language, NoSpeech, Network, Disconnected, Audio, Timeout, Service;

    val allowsAlternative: Boolean
        get() = when (this) {
            Unavailable, LocalUnavailable, Language, Network, Disconnected, Timeout, Service -> true
            Permission, NoSpeech, Audio -> false
        }
}

class VoiceException(val reason: VoiceFailure, cause: Throwable? = null, val androidCode: Int? = null) :
    Exception(reason.name, cause)

data class VoiceSupport(val offline: OfflineRecognition, val systemAvailable: Boolean) {
    fun route(allowSystem: Boolean, localFailed: Boolean = false): RecognitionRoute? = when {
        allowSystem && systemAvailable && localFailed -> RecognitionRoute.System
        offline == OfflineRecognition.Installed || offline == OfflineRecognition.ServiceAvailable -> RecognitionRoute.OnDevice
        allowSystem && systemAvailable -> RecognitionRoute.System
        else -> null
    }
}

/** One explicitly started utterance. Cancellation releases capture before returning. */
interface VoiceEngine {
    suspend fun support(): VoiceSupport
    suspend fun recognize(
        route: RecognitionRoute,
        onListening: () -> Unit,
        onPartial: (String) -> Unit,
        onSpeechEnded: () -> Unit,
    ): String
}

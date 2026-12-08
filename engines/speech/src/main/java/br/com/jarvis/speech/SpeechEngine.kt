package br.com.jarvis.speech

data class SpeechOptions(val rate: Float = 1f, val pitch: Float = 1f, val voiceId: String? = null, val robotic: Boolean = false) {
    init {
        require(rate in 0.5f..2f)
        require(pitch in 0.5f..2f)
    }
}

data class SpeechVoice(val id: String)

enum class SpeechFailure { Unavailable, MissingVoice, Playback }

class SpeechException(val reason: SpeechFailure) : Exception(reason.name)

interface SpeechEngine {
    suspend fun voices(): List<SpeechVoice>
    suspend fun speak(text: String, options: SpeechOptions, onStarted: () -> Unit)
}

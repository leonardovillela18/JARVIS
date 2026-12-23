package br.com.jarvis

import br.com.jarvis.voice.normalizedSpeech

internal data class Screen(val interactive: Boolean, val locked: Boolean) {
    val open get() = interactive && !locked
    fun allowed(settings: VoicePreferences) =
        (interactive || settings.screenOff) && (!locked || settings.locked || settings.screenOff && !interactive)
}

// No agent, intents, contacts, history or tool executor on this path.
internal fun safeCommand(input: String): String? {
    val text = normalizedSpeech(input)
    return when (text) {
        "que horas sao", "qual e a hora", "hora" -> "time"
        "qual e a data de hoje", "que dia e hoje", "data de hoje" -> "date"
        "qual e a bateria do celular", "consulte a bateria", "bateria", "quanto de bateria" -> "battery"
        else -> {
            val match = Regex("(?:quanto e )?([0-9]{1,5}) (vezes|mais|menos|x|\\+) ([0-9]{1,5})")
                .matchEntire(input.trim().lowercase().replace("é", "e").removeSuffix("?")) ?: return null
            val left = match.groupValues[1].toLong()
            val right = match.groupValues[3].toLong()
            when (match.groupValues[2]) {
                "mais", "+" -> left + right
                "menos" -> left - right
                else -> left * right
            }.toString()
        }
    }
}

internal fun isSpeechStop(text:String) = normalizedSpeech(text) in setOf(
    "jarvis pare","jarvis pare de falar","jarvis silencio","jarvis pode parar"
)

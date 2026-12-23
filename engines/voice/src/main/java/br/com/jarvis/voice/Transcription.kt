package br.com.jarvis.voice

import java.text.Normalizer

fun normalizedSpeech(value: String): String = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").replace(Regex("[,.!?\\s]+"), " ").trim()

object Transcription {
    val terms = listOf("Jarvis", "YouTube", "WhatsApp", "Instagram", "Spotify", "Discord", "Google Maps",
        "Chrome", "VS Code", "PlayStation", "GitHub", "Valorant", "Steam", "Leonardo", "Vitória", "Ribeirão Preto",
        "abra o Instagram", "abrir aplicativo", "consulte a bateria", "que horas são")
    private val aliases = mapOf("iu tube" to "youtube", "you tube" to "youtube", "zap" to "whatsapp",
        "uats ap" to "whatsapp", "insta" to "instagram", "git hub" to "github", "play station" to "playstation",
        "vs code" to "vs code", "spotifai" to "spotify", "gugol maps" to "google maps")
    private val open = Regex("(?:abra|abrir) (?:o |a )?(?:aplicativo )?(.+)")
    private fun key(text: String): String {
        val normal = normalizedSpeech(text)
        // Only collapse whole integer products. Never conflate decimals, contacts or action arguments.
        Regex("""(?:quanto e )?(\d+) *(?:x|vezes|×|\*) *(\d+)""").matchEntire(
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
                .trim().trimEnd('?', '!', '.')
        )?.let { return it.groupValues[1] + " vezes " + it.groupValues[2] }
        val app = open.matchEntire(normal)?.groupValues?.get(1) ?: return normal
        return "abra " + (aliases[app] ?: app)
    }

    // Reorder only equivalent hypotheses. Never synthesize or promote a different intent.
    fun choose(results: List<String>, scores: FloatArray?, hints: List<String> = emptyList()): String {
        val options = results.take(5).indices.filter { results[it].isNotBlank() }
        val first = options.firstOrNull() ?: throw VoiceException(VoiceFailure.NoSpeech)
        val target = key(results[first])
        fun confidence(i: Int) = scores?.getOrNull(i)?.takeIf { it in 0f..1f }
        val known = (terms + hints).map(::normalizedSpeech)
        val equivalent = options.filter { key(results[it]) == target }
        val best = equivalent.maxBy { i ->
            val text = normalizedSpeech(results[i])
            val bonus = if (known.any { text == it || text.endsWith(" $it") }) .09f else 0f
            val context = if (hints.any { text.endsWith(normalizedSpeech(it)) }) .03f else 0f
            (confidence(i) ?: .5f) + bonus + context - i * .012f
        }
        val strongest = equivalent.mapNotNull(::confidence).maxOrNull()
        if ((confidence(best) ?: strongest ?: 1f) < .45f) throw VoiceException(VoiceFailure.Uncertain)
        // Even a high confidence score cannot resolve differing action targets.
        if (options.size != equivalent.size && !target.startsWith("como ") &&
            !target.startsWith("por que ") && !target.startsWith("o que ")) {
            throw VoiceException(VoiceFailure.Uncertain)
        }
        return results[best].trim()
    }
}

fun endsConversation(text: String) = normalizedSpeech(text) in setOf(
    "pare","pode parar o que esta fazendo","na verdade esquece","nao deixa quieto","pode cancelar tudo",
    "obrigado jarvis", "obrigada jarvis", "pode parar", "encerrar conversa", "ate mais", "era so isso",
    "pode descansar", "jarvis pare", "pare de falar", "silencio", "cancele",
)

fun retryDelay(code: Int?, attempt: Int): Long? = when {
    attempt !in 0..1 || code !in setOf(1, 2, 3, 4, 8, 11) -> null
    else -> 500L shl attempt
}

fun afterWake(text: String, phrase: String): String? {
    val match = Regex("""(?i)^(?:(?:ol[aá]|hello|oi|hey)[,\s]+)?jarvis[,.!?\s]+(.+)$""")
        .matchEntire(text.trim()) ?: return null
    val command = match.groups[1] ?: return null
    if (normalizedSpeech(match.value.take(command.range.first)) != normalizedSpeech(phrase)) return null
    return command.value.trim().takeIf { it.isNotBlank() }
}

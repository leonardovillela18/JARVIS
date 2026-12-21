package br.com.jarvis.vision

import java.text.Normalizer

internal class VisualObjectMatcher(private val labels: List<String>) {
    data class Match(val label: String, val count: Boolean)
    fun match(question: String): Match? {
        val text = normalizeVisual(question)
        val count = text.startsWith("quantos ") || text.startsWith("quantas ") || text.startsWith("conte ")
        val noun = text.replaceFirst(Regex("^(?:encontre|localize|procure|onde esta|onde fica|quantos|quantas|conte) "), "")
            .replaceFirst(Regex("^(?:minha|meu|uma|um|os|as|a|o) "), "")
            .replace(Regex("(?: aparecem| ha| estao)? (?:na imagem|na camera|na visao|aqui|na foto)$"), "")
        if (text == noun) return null
        val label = resolveLabel(noun, labels) ?: resolveLabel(noun.removeSuffix("s"), labels)
            ?: resolveLabel(noun.removeSuffix("es"), labels) ?: return null
        return Match(label, count)
    }
}

internal fun normalizeVisual(input: String) = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").trim().trimEnd('?', '.', '!').replace(Regex("\\s+"), " ")

internal class VisionBudget {
    private val sent = ArrayDeque<Long>()
    private var total = 0
    @Synchronized fun reserve(time: Long): Boolean {
        while (sent.isNotEmpty() && time - sent.first() >= 60_000) sent.removeFirst()
        if (sent.size >= 4 || total >= 20) return false
        sent.addLast(time)
        total++
        return true
    }
}

data class VisualRegion(val name: String, val description: String, val bounds: List<Float>?) {
    internal fun marker(id: Int): Box? {
        val b = bounds ?: return null
        if (b.size != 4 || b.any { it !in 0f..1f } || b[0] >= b[2] || b[1] >= b[3]) return null
        return Box(name, b[1], b[0], b[3], b[2], id)
    }
}

data class VisualReply(val answer: String, val regions: List<VisualRegion> = emptyList())

interface VisualProvider {
    suspend fun available(): Boolean
    suspend fun analyze(question: String, jpeg: ByteArray): VisualReply
}

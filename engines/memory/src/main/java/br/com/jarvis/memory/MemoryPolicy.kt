package br.com.jarvis.memory

import java.text.Normalizer
import java.util.Locale

fun containsLikelyCredential(value: String): Boolean = MemoryPolicy.likelyCredential(value)

internal object MemoryPolicy {
    private val marks = Regex("\\p{M}+")
    private val words = Regex("[\\p{L}\\p{N}]+")
    private val stop = setOf("qual", "quais", "como", "para", "voce", "meu", "minha", "meus", "sobre", "jarvis", "pode", "fale", "diga")
    private val secrets = Regex(
        """(?ix)
        (?<![\p{L}\p{N}])(?:senha|password|passphrase|passwd|credencial|credentials?|token|api[\s_-]?key|access[\s_-]?key|secret|chave\s+(?:privada|de\s+api))(?=\b)
        |\bbearer\s+\S+
        |-----BEGIN\s+[^\r\n-]*PRIVATE\s+KEY-----
        |\beyJ[a-z0-9_-]+\.[a-z0-9_-]+\.[a-z0-9_-]+\b
        |\b(?:sk-[a-z0-9_-]{12,}|gh[pousr]_[a-z0-9_]{12,}|hf_[a-z0-9]{12,}|AKIA[A-Z0-9]{16}|AIza[a-z0-9_-]{20,})\b
        """.trimIndent(),
    )

    fun likelyCredential(vararg values: String): Boolean = values.any { secrets.containsMatchIn(it) }

    fun eligible(kind: MemoryKind): Boolean =
        kind == MemoryKind.ShortTerm || kind == MemoryKind.LongTerm || kind == MemoryKind.Preference

    fun editable(kind: MemoryKind) = kind != MemoryKind.Conversation && kind != MemoryKind.ToolHistory

    fun select(query: String, candidates: List<MemoryItem>, now: Long): List<MemoryMatch> {
        val terms = tokens(query).filter { it.length >= 3 && it !in stop }.toMutableSet()
        if (terms.any { it in setOf("chame", "chamar", "chamado", "chamada", "apelido") }) terms.add("nome")
        if (terms.isEmpty()) return emptyList()
        return candidates.asSequence()
            .filter { it.recall && eligible(it.kind) && (it.expiresAt == null || it.expiresAt > now) }
            .filterNot { likelyCredential(it.title, it.text) }
            .map { item ->
                val title = tokens(item.title).toSet()
                val body = tokens(item.text).toSet()
                item to terms.sumOf { term -> when {
                    term in title -> 4
                    term in body -> 1
                    else -> 0
                } }
            }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<MemoryItem, Int>> { it.second }.thenByDescending { it.first.updatedAt })
            .distinctBy { it.first.title to it.first.text }
            .take(3)
            .map { (item, _) -> MemoryMatch(item.title.take(64), item.text.take(160)) }
            .toList()
    }

    private fun tokens(text: String) =
        words.findAll(marks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT))
            .map { it.value }.toList()
}

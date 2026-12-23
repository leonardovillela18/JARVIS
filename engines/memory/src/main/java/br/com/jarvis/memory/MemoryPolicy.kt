package br.com.jarvis.memory

import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln

fun containsLikelyCredential(value: String): Boolean = MemoryPolicy.likelyCredential(value)

internal object MemoryPolicy {
    private val marks = Regex("\\p{M}+")
    private val words = Regex("[\\p{L}\\p{N}]+")
    private val stop = setOf("qual", "quais", "como", "para", "voce", "meu", "minha", "meus", "sobre", "jarvis", "pode", "fale", "diga", "onde", "quando", "fica", "esta", "estao", "tenho")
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

    private val concepts = listOf(
        "trabalho trabalha trabalhando profissao emprego ocupacao carreira empregado atuo",
        "projeto projetos desenvolvendo desenvolvimento desenvolvo assistente inteligencia",
        "empresa empregador firma companhia", "residencia casa moro moradia endereco",
        "aniversario nascimento nasci", "faculdade universidade curso estudo",
        "almoco almocar intervalo", "computador pc desktop", "celular smartphone telefone"
    ).flatMap { group -> group.split(" ").map { it to group.substringBefore(' ') } }.toMap()

    private fun grams(word: String) = word.windowed(3).toSet()
    private fun related(a: String, b: String): Boolean {
        if (a.length < 7 || b.length < 7 || kotlin.math.abs(a.length-b.length)>1 ||
            a.take(2)!=b.take(2) || a.length>48) return false
        val left = grams(a)
        val right = grams(b)
        return 2.0 * left.intersect(right).size >= 0.70 * (left.size+right.size)
    }

    fun select(query: String, candidates: List<MemoryItem>, now: Long): List<MemoryMatch> {
        val terms = tokens(query).filter { it.length >= 3 && it !in stop && it !in setOf("com","que","uma","estou","daquela","aquele","era","dos","das") }.distinct().take(16).toMutableSet()
        if (terms.any { it in setOf("chame", "chamar", "chamado", "chamada", "apelido") }) terms.add("nome")
        if (terms.isEmpty()) return emptyList()
        val docs = candidates.asSequence()
            .filter { it.recall && eligible(it.kind) && (it.expiresAt == null || it.expiresAt > now) }
            .filterNot { likelyCredential(it.title, it.text) }
            .map { Triple(it, tokens(it.title).toSet(), tokens(it.text).toSet()) }.toList()
        val weights = terms.associateWith { term ->
            val count = docs.count { term in it.second || term in it.third }
            1 + ln((docs.size+1.0)/(count+1))
        }
        return docs.mapNotNull { (item,title,body) ->
            val score = terms.sumOf { term ->
                weights.getValue(term) * when {
                    term in title -> 4.0
                    term in body -> 1.0
                    term in concepts && title.any { concepts[it]==concepts[term] } -> 0.95
                    term in concepts && body.any { concepts[it]==concepts[term] } -> 0.75
                    title.any { related(term,it) } || body.any { related(term,it) } -> 0.55
                    else -> 0.0
                }
            }
            val ageDays = (now-item.updatedAt).coerceAtLeast(0)/86400000.0
            if (score<=0) null else item to score * (1+0.08/(1+ageDays) +
                if (item.kind==MemoryKind.Preference) 0.03 else 0.0)
        }.sortedWith(compareByDescending<Pair<MemoryItem, Double>> { it.second }.thenByDescending { it.first.updatedAt })
            .distinctBy { it.first.title to it.first.text }
            .take(3)
            .map { (item, _) -> MemoryMatch(item.title.take(64), item.text.take(160)) }
            .toList()
    }

    private fun tokens(text: String) =
        words.findAll(marks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT))
            .map { it.value }.toList()
}

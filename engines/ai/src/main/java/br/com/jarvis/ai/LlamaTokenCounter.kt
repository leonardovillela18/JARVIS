package br.com.jarvis.ai

import java.io.File
import java.util.Base64

/** Counts Llama 3 tiktoken pieces to set the native combined sequence limit. */
internal class LlamaTokenCounter(private val ranks: Map<String, Int>) {
    fun count(prompt: String): Int {
        var last = 0
        var tokens = 0
        special.findAll(prompt).forEach {
            tokens += countOrdinary(prompt.substring(last, it.range.first)) + 1
            last = it.range.last + 1
        }
        return tokens + countOrdinary(prompt.substring(last))
    }

    private fun countOrdinary(text: String): Int = pieces.findAll(text).sumOf {
        countPiece(it.value.toByteArray(Charsets.UTF_8).toString(Charsets.ISO_8859_1))
    }

    internal fun countPiece(bytes: String): Int {
        if (bytes in ranks) return 1
        val boundaries = (0..bytes.length).toMutableList()
        while (boundaries.size > 2) {
            var bestRank = Int.MAX_VALUE
            var merge = -1
            for (index in 0 until boundaries.size - 2) {
                val rank = ranks[bytes.substring(boundaries[index], boundaries[index + 2])] ?: continue
                if (rank < bestRank) {
                    bestRank = rank
                    merge = index + 1
                }
            }
            if (merge == -1) break
            boundaries.removeAt(merge)
        }
        return boundaries.size - 1
    }

    companion object {
        private val special = Regex("<\\|(?:begin_of_text|start_header_id|end_header_id|eot_id)\\|>")
        // Match the ExecuTorch tokenizer's RE2 variant, including its ASCII whitespace.
        private val pieces = Regex(
            """(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\r\n\p{L}\p{N}]?\p{L}+|\p{N}{1,3}| ?[^ \t\n\f\r\p{L}\p{N}]+[\r\n]*|[ \t\n\f\r]*[\r\n]+|[ \t\n\f\r]+""",
        )

        fun load(file: File): LlamaTokenCounter {
            val ranks = HashMap<String, Int>(180_000)
            val seen = BooleanArray(128_000)
            try {
                file.useLines { lines ->
                    lines.forEach { line ->
                        val divider = line.indexOf(' ')
                        if (divider <= 0 || divider > 256) throw AIException(AIError.InvalidArtifact)
                        val rank = line.substring(divider + 1).toIntOrNull()
                        if (rank == null || rank !in seen.indices || seen[rank]) throw AIException(AIError.InvalidArtifact)
                        val bytes = Base64.getDecoder().decode(line.substring(0, divider)).toString(Charsets.ISO_8859_1)
                        if (ranks.put(bytes, rank) != null) throw AIException(AIError.InvalidArtifact)
                        seen[rank] = true
                    }
                }
            } catch (error: IllegalArgumentException) {
                throw AIException(AIError.InvalidArtifact, error)
            }
            if (ranks.size != seen.size || (0..255).any { it.toChar().toString() !in ranks }) {
                throw AIException(AIError.InvalidArtifact)
            }
            return LlamaTokenCounter(ranks)
        }
    }
}

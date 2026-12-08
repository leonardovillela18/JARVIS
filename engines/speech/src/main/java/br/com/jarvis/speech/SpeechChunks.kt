package br.com.jarvis.speech

internal fun speechChunks(text: String, limit: Int): Sequence<String> = sequence {
    require(limit >= 2)
    var start = 0
    while (start < text.length) {
        var end = minOf(start + limit, text.length)
        if (end < text.length) {
            val space = text.lastIndexOf(' ', end - 1)
            if (space > start) end = space + 1
            else if (text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
        }
        val chunk = text.substring(start, end).trim()
        if (chunk.isNotEmpty()) yield(chunk)
        start = end
    }
}

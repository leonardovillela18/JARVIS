package br.com.jarvis.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechChunksTest {
    @Test
    fun splitsOnWordBoundariesUnderThePlatformLimit() {
        assertEquals(listOf("Olá", "senhor", "Jarvis"), speechChunks("Olá senhor Jarvis", 8).toList())
    }

    @Test
    fun preservesSurrogatePairsAtChunkBoundaries() {
        assertEquals(listOf("ab", "😀c"), speechChunks("ab😀c", 3).toList())
    }

    @Test
    fun doesNotProduceEmptyUtterances() {
        assertEquals(emptyList<String>(), speechChunks("      ", 2).toList())
    }
}

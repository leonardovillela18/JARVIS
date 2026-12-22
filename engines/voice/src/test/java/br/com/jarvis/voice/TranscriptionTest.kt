package br.com.jarvis.voice

import org.junit.Assert.*
import org.junit.Test

class TranscriptionTest {
    @Test fun ranksEquivalentApps() {
        assertEquals("Abra o YouTube", Transcription.choose(listOf("abrir iu tube", "Abra o YouTube"),
            floatArrayOf(.71f, .74f)))
        assertEquals("Abra o GitHub", Transcription.choose(listOf("abra git hub", "Abra o GitHub"), null))
    }

    @Test fun noInventedAction() {
        assertEquals("Como abrir o Maps?", Transcription.choose(
            listOf("Como abrir o Maps?", "abra o Maps"), floatArrayOf(.65f, .98f)))
        assertEquals("vitoria", normalizedSpeech("Vitória!"))
    }

    @Test fun uncertainTargetsAndConfidence() {
        listOf(listOf("Ligue para Vitória", "Ligue para Vítor"), listOf("abra Instagram", "abra WhatsApp"))
            .forEach {
                assertEquals(VoiceFailure.Uncertain, assertThrows(VoiceException::class.java) {
                    Transcription.choose(it, floatArrayOf(.98f, .7f))
                }.reason)
            }
        assertThrows(VoiceException::class.java) { Transcription.choose(listOf("ligue"), floatArrayOf(.1f)) }
        assertEquals("oi", Transcription.choose(listOf("oi"), floatArrayOf(-1f)))
    }

    @Test fun boundedRecovery() {
        for (code in listOf(1, 2, 3, 4, 8, 11)) {
            assertEquals(500L, retryDelay(code, 0))
            assertEquals(1000L, retryDelay(code, 1))
            assertNull(retryDelay(code, 2))
        }
        for (code in listOf(5, 6, 7, 9, 10, 12, 13)) assertNull(retryDelay(code, 0))
    }

    @Test fun profileRoundTrip() {
        val sample = List(40) { frame -> FloatArray(12) { if (frame < 20) 1f else -1f } }
        val profile = WakePhrase.enroll(List(3) { sample })!!
        assertTrue(WakePhrase.decode(profile.encode()).matches(sample))
        assertThrows(Exception::class.java) { WakePhrase.decode(profile.encode().copyOf(23)) }
    }

    @Test fun equivalentSpokenProductsButDifferentAmountsStayAmbiguous() {
        assertEquals("Quanto é 15 vezes 20?", Transcription.choose(
            listOf("Quanto é 15 vezes 20?", "15 x 20"), null))
        assertThrows(VoiceException::class.java) {
            Transcription.choose(listOf("15 vezes 20", "15 vezes 21"), null)
        }
    }

    @Test fun requiresExactPrefix() {
        assertEquals("abra o Instagram", afterWake("Olá, Jarvis, abra o Instagram", "Olá, Jarvis"))
        assertNull(afterWake("Oi Jarvis abra o Instagram", "Olá, Jarvis"))
        assertNull(afterWake("Jarvis", "Jarvis"))
        assertNull(afterWake("Diga olá Jarvis abra o Instagram", "Olá, Jarvis"))
    }

    @Test fun fullStopCommandsOnly() {
        for (text in listOf("Obrigado, Jarvis.", "Pode parar", "Encerrar conversa", "Até mais", "Era só isso",
            "Pode descansar", "Jarvis, pare", "Silêncio")) assertTrue(endsConversation(text))
        assertFalse(endsConversation("Pode parar a música amanhã?"))
    }
}

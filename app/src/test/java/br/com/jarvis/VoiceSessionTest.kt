package br.com.jarvis

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class VoiceSessionTest {
    @Test fun settingsAndLockDefaults() {
        val defaults = VoicePreferences()
        assertFalse(Screen(false, false).allowed(defaults))
        assertFalse(Screen(true, true).allowed(defaults))
        assertTrue(Screen(true, false).allowed(defaults))
        for (window in VoicePreferences.windows) {
            val prefs = defaults.copy(screenOff = true, locked = true, seconds = window, noise = true,
                speech = defaults.speech.copy(rate = 1.3f, robotic = true, voiceId = "voz"))
            assertEquals(prefs, VoicePreferences.decode(prefs.encode()))
            assertTrue(Screen(false, true).allowed(prefs))
        }
        assertThrows(IllegalArgumentException::class.java) { defaults.copy(seconds = 120) }
    }

    @Test fun onceOnlyEvenAfterRepeatedIntents() {
        var now = 0L
        val tickets = InvocationTickets { now }
        val action = AssistantVoice.Invocation(false, "abra o Instagram")
        val id = tickets.issue(action)
        assertNull(tickets.consume("externo"))
        assertEquals(action, tickets.consume(id))
        assertNull(tickets.consume(id))
        val expired = tickets.issue(action)
        now = 8001
        assertNull(tickets.consume(expired))
        val cancelled = tickets.issue(action)
        tickets.clear()
        assertNull(tickets.consume(cancelled))
    }

    @Test fun closedAllowlist() {
        assertEquals("time", safeCommand("Que horas são?"))
        assertEquals("450", safeCommand("Quanto é 15 vezes 30?"))
        assertEquals("battery", safeCommand("Consulte a bateria"))
        listOf("leia mensagens", "abra a câmera", "ligue para Vitória", "bateria e abra o PC",
            "desligue o computador", "123456 vezes 1", "inicie um temporizador").forEach { assertNull(safeCommand(it)) }
    }

    @Test fun cancelledDetectorReleasesBeforeRecognition() = runBlocking {
        val session = AudioSession()
        val events = mutableListOf<String>()
        val detector = launch(start = CoroutineStart.UNDISPATCHED) {
            session.useAudio(true) {
                session.phase(AudioPhase.Waiting)
                try { awaitCancellation() } finally { events.add("released") }
            }
        }
        val turn = launch(start = CoroutineStart.UNDISPATCHED) {
            session.useAudio {
                events.add("listen")
                session.phase(AudioPhase.Speaking)
                awaitCancellation()
            }
        }
        assertEquals(1, session.demand.value)
        assertEquals(AudioPhase.Waiting, session.metrics.value.phase)
        detector.cancelAndJoin()
        yield()
        assertEquals(AudioPhase.Speaking, session.metrics.value.phase)
        val wake = launch(start = CoroutineStart.UNDISPATCHED) {
            session.useAudio(true) { events.add("wake") }
        }
        assertEquals(listOf("released", "listen"), events)
        turn.cancelAndJoin()
        wake.join()
        assertEquals(listOf("released", "listen", "wake"), events)
        assertEquals(0, session.demand.value)
        assertEquals(AudioPhase.Disabled, session.metrics.value.phase)
    }

    @Test fun failureIsObservableAndNextSessionCanStart() = runBlocking {
        val session = AudioSession()
        session.failed(8)
        assertEquals(AudioPhase.Error, session.metrics.value.phase)
        session.useAudio {
            assertEquals(AudioPhase.Initializing, session.metrics.value.phase)
            session.activated()
        }
        assertEquals(1, session.metrics.value.activations)
        assertEquals(8, session.metrics.value.code)
    }
}

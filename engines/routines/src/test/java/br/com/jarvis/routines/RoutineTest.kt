package br.com.jarvis.routines

import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class RoutineTest {
    @Test fun availabilityAndSequence() {
        val routine = Routine("início", listOf("vamos"), listOf("hora", "ligue a lanterna e me diga a bateria"),
            true, "manha", true)
        val time = LocalTime.of(9, 0)
        assertTrue(routine.available(time))
        assertFalse(routine.available(LocalTime.NOON))
        assertFalse(routine.copy(enabled = false).available(time))
        assertEquals(listOf("hora", "ligue a lanterna", "me diga a bateria"), routine.commands())
    }
}

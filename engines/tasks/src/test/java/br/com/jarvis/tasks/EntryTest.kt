package br.com.jarvis.tasks

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class EntryTest {
    @Test fun recurrenceDoesNotDrift() {
        val now = LocalDateTime.parse("2026-01-31T10:00")
        assertEquals("2026-03-31T09:00", nextMonth(31, now).toString())
        val entry = Entry(kind = "tarefa", title = "Faculdade", due = "2026-02-10T09:00", monthly = 10, remind = true)
        entry.validate()
        assertEquals("2026-03-10T09:00", entry.complete(now).due)
    }
    @Test fun validateAndComplete() {
        val item = Entry(kind = "compra", title = "Leite")
        item.validate()
        assertTrue(item.complete(LocalDateTime.now()).done)
        assertThrows(IllegalArgumentException::class.java) { item.copy(priority = 0).validate() }
        assertThrows(IllegalArgumentException::class.java) { item.copy(remind = true).validate() }
    }
}

package br.com.jarvis.tasks

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class RecurrenceTest {
    @Test fun skipsInvalidDates() {
        val leap=LocalDateTime.parse("2024-02-29T08:00")
        assertEquals(2028,recurrence(leap,"anual",leap).year)
        assertEquals(3,nextMonth(31,leap).monthValue)
    }
    @Test fun custom() {
        val start=LocalDateTime.parse("2026-12-25T08:00")
        assertEquals(start.plusDays(3),recurrence(start,"uteis",start))
        assertEquals(start.plusDays(3),recurrence(start,"1,3,5",start))
        assertEquals(start.plusDays(12),recurrence(start,"intervalo 3",start.plusDays(11)))
        assertTrue(runCatching { recurrence(start,"0",start) }.isFailure)
        assertEquals(start.plusDays(7),recurrence(start,"semanal",start))
        assertEquals(start.plusDays(1),recurrence(start,"diaria",start))
    }
}

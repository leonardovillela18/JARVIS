package br.com.jarvis.vision

import org.junit.Assert.*
import org.junit.Test

class DocumentTest {
    @Test fun monetaryValues() {
        assertEquals(listOf("1234.50", "4.10"), values("Item 99 R$ 1.234,50 e R$ 4,10", true).map { it.toPlainString() })
        assertTrue(values("https://example.com/123", true).isEmpty())
    }
}

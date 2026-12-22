package br.com.jarvis.utility

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class UtilityTest {
    private val u = Utility(Clock.fixed(Instant.parse("2026-12-22T11:36:00Z"), ZoneOffset.UTC))
    @Test fun mandatory() {
        assertEquals("R$ 109,20", u.answer("Quanto é 35% de 312 reais?"))
        assertEquals("R$ 203,06", u.answer("Quanto fica R$ 312,40 com 35% de desconto?"))
        assertEquals("300", u.answer("Quanto é 15 vezes 20?"))
        assertEquals("13:36", u.answer("Que horas serão daqui a duas horas?"))
        assertEquals("80,4672 quilometros", u.answer("Quantos quilômetros são 50 milhas?"))
        assertEquals("33 meses", u.answer("Quantos meses se passaram desde março de 2024?"))
        assertEquals("10 dias", u.answer("Quantos dias faltam para meu aniversário?", parseDate("01/01/2000")))
    }
    @Test fun lunchTime() {
        assertEquals("13:12", lunch("11h36", "uma hora e trinta e seis minutos").toString())
        assertEquals("00:15", u.answer("23:45 mais 30 minutos"))
        assertEquals("2 dias", u.answer("diferença entre 28/02/2024 e 01/03/2024"))
    }
    @Test fun math() {
        for ((query, result) in mapOf("5 + 4" to "9", "3-9" to "-6", "1/2" to "0,5",
            "2^10" to "1024", "média de 1, 2 e 3" to "2", "raiz quadrada de 49" to "7",
            "regra de três 2 6 4" to "12", "1 gib em mib" to "1024 mib", "32 f em c" to "0 c"))
            assertEquals(query, result, u.answer(query))
        assertTrue(u.answer("1/0")!!.contains("Confira"))
        assertEquals(24, password(24).length)
    }
}

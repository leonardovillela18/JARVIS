package br.com.jarvis

import org.junit.Assert.*
import org.junit.Test

class IntelligencePreferenceTest {
    @Test fun forecastUsesOnlyReturnedDates() {
        val today=java.time.LocalDate.of(2026,12,23)
        val result=br.com.jarvis.tool.ToolResult(br.com.jarvis.tool.ToolStatus.Success,"três dias",
            externalData=mapOf("local" to "Franca","dias" to listOf(mapOf("data_local" to "2026-12-24",
                "minima_C" to 15,"maxima_C" to 24,"chuva_pct" to 10))))
        assertTrue(result.forecastFor("amanha",today).contains("15 a 24"))
        assertTrue(result.forecastFor("no sabado",today).contains("não cobre"))
    }
    @Test fun preferencesAndRelationships() {
        val changes=mapOf(
            "Jarvis, meu horário de almoço mudou para uma hora e meia." to ("horario de almoco" to "01:30"),
            "Meu horário de almoço mudou para 01:15" to ("horario de almoco" to "01:15"),
            "Meu projeto de automação de oficinas utiliza Python." to ("projeto automacao de oficinas" to "python"),
            "Prefiro o Waze para dirigir." to ("navegador" to "waze"),
            "Lembre que eu prefiro respostas curtas." to ("tamanho das respostas" to "curtas"),
            "Não quero que leia minhas mensagens em voz alta." to ("leitura privada" to "silenciosa")
        )
        changes.forEach { (sentence,pair) ->
            assertEquals(pair,preference(sentence))
            validateField(pair.first,pair.second)
        }
        assertEquals("salvarApelidoContato",personalCall("Vitória é minha namorada.")?.name)
        assertNull(preference("Talvez eu prefira respostas curtas."))
    }
}

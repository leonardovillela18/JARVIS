package br.com.jarvis

import br.com.jarvis.utility.*
import org.junit.Assert.*
import org.junit.Test

class PersonalCommandsTest {
    @Test fun preferenceByVoiceAndText() {
        val spoken = preference("Jarvis, lembre que meu horário de almoço é de uma hora e trinta e seis minutos.")!!
        assertEquals("horario de almoco", spoken.first)
        assertEquals("13:12", lunch("11h36", spoken.second).toString())
        assertEquals("Leonardo", preference("Meu nome é Leonardo")?.second)
        assertEquals("Chefe", preference("Me chame de Chefe")?.second)
        assertNull(preference("Qual é o meu nome?"))
    }

    @Test fun greetingWithoutCommandInterference() {
        val voice = Personality()
        val data = mapOf("tratamento" to "Chefe", "nome" to "Léo")
        assertEquals("Bom dia, Chefe.", voice.respond(normalize("Bom dia, Jarvis."), data, 9))
        assertEquals("Você é Léo.", voice.respond("quem sou eu", data))
        assertNull(voice.respond("ligue a lanterna", data))
    }
}

package br.com.jarvis

import org.junit.Assert.*
import org.junit.Test

class PersonalRouterTest {
    @Test fun messageNotPlan() {
        val input="Mande uma mensagem para a Vitória dizendo que Estou chegando e desligue o computador."
        val call=personalCall(input)!!
        assertEquals("autorizarPessoal",call.name)
        assertEquals("whatsapp",call.text("tipo"))
        assertEquals("Vitória" to "Estou chegando e desligue o computador.",messageParts(input))
        assertNull(messageParts("mande uma mensagem"))
    }
    @Test fun oauthExpiryAndScopes() {
        val scopes=setOf(gmailScope+"readonly")
        assertTrue(validSession(10,9,scopes,"readonly"))
        assertFalse(validSession(10,10,scopes,"readonly"))
        assertFalse(validSession(10,9,scopes,"send"))
        assertFalse(validSession(10,9,emptySet(),"readonly"))
    }
    @Test fun privacyAndPresentation() {
        assertEquals("privateFallback",personalCall("consulte minhas mensagens antigas no WhatsApp")!!.text("tipo"))
        assertTrue(presentation("12 × 12 = 144",mapOf("tratamento" to "Senhor","personalidade" to "formal")).endsWith("12 × 12 = 144"))
        assertEquals("salvarApelidoContato",personalCall("lembre que Vitória é minha namorada")!!.name)
        assertEquals("autorizarPessoal",personalCall("Responda que já estou indo")!!.name)
    }
    @Test fun routes() {
        assertEquals("brief",personalCall("Bom dia, Jarvis.")!!.text("tipo"))
        assertEquals("event",personalCall("Marque uma reunião amanhã às 14h.")!!.text("tipo"))
        assertEquals("reminder",personalCall("Todo dia às 8 horas me lembre de bater o ponto.")!!.text("tipo"))
        assertEquals("inbox",personalCall("Quem me chamou no WhatsApp?")!!.text("tipo"))
        assertEquals("media",personalCall("Pause o Spotify.")!!.text("tipo"))
        assertNull(personalCall("abra o discord no computador"))
    }
}

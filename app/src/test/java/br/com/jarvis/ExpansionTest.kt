package br.com.jarvis

import br.com.jarvis.memory.ProfileRepository
import br.com.jarvis.tasks.Entry
import br.com.jarvis.tasks.Event
import br.com.jarvis.tasks.OrganizationRepository
import br.com.jarvis.tool.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ExpansionTest {
    private val profile = object : ProfileRepository {
        override val values = MutableStateFlow(emptyMap<String, String>())
        override suspend fun set(key: String, value: String?) {
            values.value = if (value == null) values.value - key else values.value + (key to value)
        }
    }
    private val db = object : OrganizationRepository {
        override val items = MutableStateFlow(emptyList<Entry>())
        override val history = MutableStateFlow(emptyList<Event>())
        override suspend fun routines() = items.value.filter { it.kind == "rotina" }
        override suspend fun log(label: String) { history.value += Event(at = "", label = label) }
        override suspend fun save(item: Entry, prior: Entry?) {
            item.validate()
            items.value = items.value.filterNot { it.id == item.id } + item
        }
        override suspend fun delete(item: Entry) { items.value -= item }
    }
    private val tools = OrganizationTools(db, profile)
    private val registry = ToolRegistry(tools.definitions())
    private val expansion = Expansion(tools, { null }, registry, ToolExecutor(registry, PermissionManager { true }, { true }))
    private suspend fun ask(text: String, yes: Boolean = true) = requireNotNull(expansion.respond(text, { yes }, {})).text

    @Test fun localToolAndVoiceCommands() = runBlocking {
        assertEquals("R$ 203,06", ask("Jarvis, quanto fica R$ 312,40 com 35% de desconto?"))
        assertEquals("300", ask("Quanto é 15 vezes 20?"))
        assertTrue(ask("Explique 20% de 100").contains("Resultado: 20"))
        ask("Salve o site docs como https://example.org/Manual")
        assertEquals("https://example.org/Manual", profile.values.value["site docs"])
        ask("Cadastre destino faculdade como Rua A")
        assertEquals("Rua A", tools.resolve("Me leve para a faculdade", profile.values.value)?.text("destino"))
    }

    @Test fun namedProfileLinksAndUnrelatedRequests() = runBlocking {
        ask("Salve o site errado como http://example.org")
        assertNull(profile.values.value["site errado"])
        assertNull(expansion.respond("Como posso estudar melhor?", { true }, {}))
        assertNull(expansion.respond("Pergunta visual: qual é a cor?", { true }, {}))
        ask("Meu nome é Ana")
        assertEquals("Você é Ana.", ask("Quem sou eu?"))
    }

    @Test fun personalTurn() = runBlocking {
        ask("Jarvis, lembre que meu horário de almoço é de uma hora e trinta e seis minutos.")
        assertTrue(ask("Jarvis, saí para almoçar às 11h36.").contains("13h12"))
        ask("Meu nome é Léo", false)
        assertFalse(profile.values.value.containsKey("nome"))
        ask("Meu nome é Léo")
        assertTrue(ask("Quem sou eu?").contains("Léo"))
    }

    @Test fun organizer() = runBlocking {
        ask("Anote que preciso comprar um cabo HDMI.")
        assertTrue(ask("Minhas anotações").contains("HDMI"))
        ask("Crie uma tarefa academia para hoje.")
        assertTrue(ask("Quais são minhas tarefas de hoje?").contains("academia"))
        ask("Marque a academia como concluída.")
        assertFalse(ask("Tarefas pendentes").contains("academia"))
        ask("Me lembre de pagar a faculdade todo dia 10.")
        assertEquals(10, db.items.value.last().monthly)
    }

    @Test fun routineAndDuplicate() = runBlocking {
        ask("Crie uma rotina chamada Academia com adicione leite e pão à lista de compras.")
        ask("Execute minha rotina de Academia.", false)
        assertEquals(1, db.items.value.size)
        ask("Execute minha rotina de Academia.")
        assertEquals(3, db.items.value.size)
        ask("Execute minha rotina de Academia.")
        assertEquals(3, db.items.value.size)
        assertEquals(3, db.history.value.size)
    }
}

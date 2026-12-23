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

    @Test fun explicitLearning() = runBlocking {
        ask("Meu horário de almoço mudou para 01:00")
        ask("Meu horário de almoço mudou para uma hora e meia",false)
        assertEquals("01:00",profile.values.value["horario de almoco"])
        ask("Meu horário de almoço mudou para uma hora e meia")
        assertEquals("01:30",profile.values.value["horario de almoco"])
        ask("Meu projeto de oficinas utiliza Python")
        assertEquals("oficinas",ask("Quais projetos meus utilizam Python?"))
        ask("Meu projeto de oficinas utiliza Kotlin")
        assertFalse(ask("Quais projetos meus utilizam Python?").contains("oficinas"))
        ask("Quando eu disser modo gamer, abra Discord e Steam.")
        assertEquals("modo gamer",db.routines().single().triggers)
    }

    @Test fun transcribedPlanPreservesPartialResult() = runBlocking {
        val effects=mutableListOf<String>()
        val gateway=object:br.com.jarvis.desktop.DesktopGateway {
            override suspend fun targets()=listOf(br.com.jarvis.desktop.DesktopTarget("1","Teste"))
            override suspend fun request(id:String,action:String):br.com.jarvis.desktop.DesktopReply {
                assertEquals(br.com.jarvis.desktop.desktopAction("launch","discord"),action)
                effects+="launch"
                return br.com.jarvis.desktop.DesktopReply(true,"Discord aberto")
            }
        }
        val all=ToolRegistry(desktopControlTools(gateway)+listOf(
            ToolDefinition("ajustarVolume","Volume",mapOf("percentual" to ToolParameter.Integer("Volume",0..100))) {
                assertEquals(ToolValue.Integer(30),it.parameters["percentual"])
                effects+="volume"
                ToolResult(ToolStatus.Unavailable,"Sem áudio")
            },
            ToolDefinition("consultarBateria","Bateria") { error("Etapa dependente") }
        ))
        val flow=Expansion(tools,{null},all,ToolExecutor(all,PermissionManager { true },{true}))
        val speech=br.com.jarvis.voice.Transcription.choose(listOf(
            "Abra o Discord no computador, coloque o volume em 30% e me diga a bateria do celular."),null)
        val d=br.com.jarvis.intelligence.Dialogue().interpret(speech)
        val answer=requireNotNull(flow.respond(d.input,{true},{})).text
        assertEquals(answer,listOf("launch","volume"),effects)
        assertTrue(answer,answer.contains("Discord aberto") && answer.contains("Sem áudio") && answer.contains("ignorada"))
        assertTrue(db.history.value.single().label.contains("falha"))
    }

    @Test fun contactDraftDeclinedCannotSend() = runBlocking {
        var count=0
        val params=mapOf("tipo" to ToolParameter.Text("tipo",20),"pedido" to ToolParameter.Text("pedido",1000))
        val all=ToolRegistry(listOf(ToolDefinition("autorizarPessoal","prévia",params,prepare={ call ->
            assertEquals("whatsapp",call.text("tipo"))
            assertEquals("Ana" to "vou chegar",messageParts(call.text("pedido")))
            ToolPreparation.Ready("Confirmar?"){ count++; ToolResult.success("abertura solicitada") }
        }){error("não deveria executar")}))
        val flow=Expansion(tools,{null},all,ToolExecutor(all,PermissionManager { true },{true}))
        val answer=flow.respond("Mande uma mensagem para Ana que vou chegar",{ false },{})
        assertTrue(answer!!.text.contains("não foi autorizada"))
        assertEquals(0,count)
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

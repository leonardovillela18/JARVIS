package br.com.jarvis.tool

import br.com.jarvis.ai.AIEngine
import br.com.jarvis.ai.ChatRequest
import br.com.jarvis.ai.GenerationEvent
import br.com.jarvis.ai.GenerationMetrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandEngineTest {
    @Test fun visualQuestionsUsePrivateRouteOnlyInScanner() {
        val router = RequestRouter(LocalCommandEngine(visualActive = { true }))
        listOf("encontre uma garrafa vermelha", "onde está meu controle remoto?", "procure uma chave de carro",
            "identifique esse objeto", "qual é essa peça mecânica?", "leia esse documento",
            "traduza essa placa", "descreva o ambiente", "quantos carros aparecem na imagem?").forEach {
            val local = router.route("Jarvis, $it") as LocalCommand.Execute
            assertEquals("consultarCenaVisual", local.call.name)
        }
        assertEquals("consultarDolar",
            (router.route("Qual a cotação do dólar?") as LocalCommand.Execute).call.name)
        val explicit = router.route("Pergunta visual: abra o aplicativo mapas") as LocalCommand.Execute
        assertEquals("consultarCenaVisual", explicit.call.name)
        assertEquals(LocalCommand.Unknown, LocalCommandEngine().interpret("descreva o ambiente"))
    }

    @Test fun scannerRequiresApprovalAndBypassesInferenceAndHistory() = runTest {
        var executions = 0
        val registry = ToolRegistry(listOf(ToolDefinition(
            "abrirScannerVisual", "Visão", localOnly = true, privateTurn = true, needsConfirmation = true,
        ) {
            executions++
            ToolResult.success("Aberto")
        }))
        assertTrue(registry.cloudFunctions(true).isEmpty())
        val agent = AgentOrchestrator(fakeAi { error("Não enviar comando visual à IA") }, registry,
            ToolExecutor(registry, PermissionManager { true }, { true }), localCommands = LocalCommandEngine())
        val command = request("Jarvis, ative o scanner.")
        assertFalse(agent.respond(command, confirm = { false }).persist)
        assertEquals(0, executions)
        val accepted = agent.respond(command, confirm = { true })
        assertFalse(accepted.persist)
        assertEquals("Aberto", accepted.text)
        assertEquals(1, executions)
    }

    @Test fun visionIsExplicitAndLocal() {
        val engine = LocalCommandEngine()
        mapOf(
            "ativar modo máquina de combate" to "modoScannerAmbiental",
            "voltar ao modo normal" to "modoVisaoNormal",
            "iniciar varredura" to "iniciarVarredura",
            "parar varredura" to "pararAnaliseAmbiente",
            "quantas pessoas estão aqui?" to "contarPessoasVisiveis",
            "identifique os objetos presentes" to "consultarObjetosVisiveis",
            "abra sua visão" to "abrirScannerVisual",
            "ative o scanner" to "abrirScannerVisual",
            "abra a câmera inteligente" to "abrirScannerVisual",
            "analise o ambiente" to "iniciarAnaliseAmbiente",
            "desative a visão" to "fecharScannerVisual",
            "troque a câmera" to "alternarCamera",
            "ative a lanterna da câmera" to "ativarLanternaCamera",
            "o que você vê" to "consultarObjetosVisiveis",
            "conte os objetos" to "contarObjetos",
            "pare a análise do ambiente" to "pararAnaliseAmbiente",
        ).forEach { (phrase, tool) -> assertEquals(tool, engine.call("Jarvis, $phrase.").name) }
        val search = engine.call("Jarvis, procure uma garrafa na imagem.")
        assertEquals("buscarObjetoVisual", search.name)
        assertEquals(ToolValue.Text("garrafa"), search.parameters["objeto"])
        assertFalse(engine.interpret("Não abra sua visão") is LocalCommand.Execute)
    }

    @Test fun homeNavigationRecognizesAnExplicitDestinationAndPreservesTheSavedAddress() {
        val engine = LocalCommandEngine()
        assertEquals("irParaCasa", engine.call("Jarvis, me levar para “casa”!").name)
        assertFalse(isHomeNavigationCommand("Não me leve para casa"))
        assertFalse(isHomeNavigationCommand("Me leve para casa ou para o trabalho"))
        val saved = engine.call("Salve o endereço de casa como Rua São João, 72")
        assertEquals("salvarMemoria", saved.name)
        assertEquals("casa", saved.text("chave"))
        assertEquals("Rua São João, 72", saved.text("valor"))
    }

    @Test fun explicitAppOpeningSkipsApprovalButAModelProposalStillRequiresIt() = runTest {
        var executions = 0
        val registry = ToolRegistry(listOf(ToolDefinition(
            "abrirAplicativo", "Abre um app", mapOf("nome" to ToolParameter.Text("Nome", 80)),
            needsConfirmation = true, directWhenExplicit = true,
        ) {
            executions++
            ToolResult.success("Abrindo Instagram.")
        }))
        val executor = ToolExecutor(registry, PermissionManager { true }, { true })
        val agent = AgentOrchestrator(fakeAi { error("Unexpected inference") }, registry, executor,
            localCommands = LocalCommandEngine())
        val reply = agent.respond(request("Abra o Instagram"), confirm = { error("Unexpected approval") }, modelAvailable = false)
        assertEquals("Abrindo Instagram.", reply.text)
        val proposedCall = LocalCommandEngine().call("Abra o Instagram")
        assertEquals(ToolStatus.Declined, executor.execute(proposedCall, confirm = { false }).status)
        assertEquals(1, executions)
    }

    @Test fun normalizesNaturalCommandsAndTheirArguments() {
        val engine = LocalCommandEngine()
        assertEquals("ligarLanterna", engine.call("Járvis, ligue a lanterna, por favor.").name)
        assertEquals("desligarLanterna", engine.call("Apague a lanterna!").name)
        assertEquals("estadoLanterna", engine.call("A lanterna está ligada?").name)
        assertEquals("mamae", engine.call("Jarvis, liga pra Mamãe.").text("nome"))
        assertEquals("ligacaoDiretaContato", engine.call("Faça uma ligação direta para João.").name)
        assertEquals("wifi", engine.call("Abra as configurações de Wi-Fi").text("tela"))
        assertEquals(35, engine.call("Ajuste o volume para 35 por cento").integer("percentual"))
        assertEquals(7, engine.call("Configure um alarme para as 07:15").integer("hora"))
        assertEquals(15, engine.call("Configure um alarme para as 07:15").integer("minuto"))
        assertEquals(300, engine.call("Inicie um temporizador de 5 minutos").integer("segundos"))
        assertEquals("verificarAtualizacoes", engine.call("Verifique as atualizações do JARVIS").name)
    }

    @Test fun ambiguousNegatedAndOutOfRangeCommandsStopBeforeExecution() {
        val engine = LocalCommandEngine()
        listOf(
            "Não ligue a lanterna", "Ligue a lanterna ou abra a câmera", "Ligue a lanterna e desligue depois",
            "Ajuste o volume para 110%", "Configure um alarme para 29:00",
            "Inicie um temporizador de 30 horas", "Ligue para Mamãe ou Papai",
            "Abra as configurações", "Ligue a lanterna pela metade",
        ).forEach { assertTrue(it, engine.interpret(it) is LocalCommand.Clarify) }
        assertEquals(LocalCommand.Unknown, engine.interpret("Como funciona a gravidade?"))
    }

    @Test fun onlyUsesPendingContactContextForOneExplicitFollowup() {
        var time = 0L
        val engine = LocalCommandEngine { time }
        assertTrue(engine.interpret("Ligue para") is LocalCommand.Clarify)
        assertEquals("mamae", engine.call("Pra mamãe").text("nome"))
        assertEquals(LocalCommand.Unknown, engine.interpret("Pra mamãe"))
        engine.interpret("Ligue")
        time = 31_000_000_000L
        assertEquals(LocalCommand.Unknown, engine.interpret("Para mamãe"))
    }

    @Test fun runsLocalToolsWithoutAModelAndFallsBackOnlyForUnknownRequests() = runTest {
        var inference = 0
        val registry = ToolRegistry(listOf(ToolDefinition("ligarLanterna", "Lanterna", localOnly = true) {
            ToolResult.success("Lanterna confirmada.")
        }))
        val ai = fakeAi {
            flow {
                inference++
                emit(GenerationEvent.Text("Resposta da Llama."))
                emit(GenerationEvent.Completed(metrics))
            }
        }
        val agent = AgentOrchestrator(ai, registry, ToolExecutor(registry, PermissionManager { true }, { true }),
            localCommands = LocalCommandEngine())
        val local = agent.respond(request("Ligue a lanterna"), confirm = { false }, modelAvailable = false)
        assertEquals("Lanterna confirmada.", local.text)
        assertNull(local.metrics)
        agent.respond(request("Explique gravidade"), confirm = { false }, modelAvailable = false)
        agent.respond(request("Ligue a lanterna ou abra a câmera"), confirm = { false })
        assertEquals(0, inference)
        assertEquals("Resposta da Llama.", agent.respond(request("Explique gravidade"), confirm = { false }).text)
        assertEquals(1, inference)
    }

    @Test fun resolvedContactRequiresActualConfirmationAndNeverPersistsDetails() = runTest {
        var executed = 0
        var audited = false
        val registry = ToolRegistry(listOf(ToolDefinition(
            "discarContato", "Privado", mapOf("nome" to ToolParameter.Text("Nome", 80)),
            setOf(ToolPermission.Contacts), needsConfirmation = true, localOnly = true, privateTurn = true,
            prepare = { ToolPreparation.Ready("Contato encontrado. Confirmar discagem?") {
                executed++
                ToolResult.success("Discador solicitado")
            } },
        ) { error("Tool must be prepared") }))
        val agent = AgentOrchestrator(fakeAi { error("Unexpected inference") }, registry,
            ToolExecutor(registry, PermissionManager { true }, { true }), audit = { _, _ -> audited = true },
            localCommands = LocalCommandEngine())
        val prompts = mutableListOf<String?>()
        val answer = agent.respond(request("Ligue para Mamãe"), confirm = {
            prompts.add(it.message)
            it.message == null
        }, modelAvailable = false)
        assertEquals(listOf(null, "Contato encontrado. Confirmar discagem?"), prompts)
        assertEquals(0, executed)
        assertFalse(answer.persist)
        assertFalse(audited)
        agent.respond(request("Ligue para Mamãe"), confirm = { true }, modelAvailable = false)
        assertEquals(1, executed)
    }

    @Test fun modelCannotInvokeLocalOnlyPhoneTools() = runTest {
        val registry = ToolRegistry(listOf(ToolDefinition("discarContato", "Privado", localOnly = true, privateTurn = true) {
            error("Unexpected execution")
        }))
        val ai = fakeAi {
            flow {
                emit(GenerationEvent.Text("""{"name":"discarContato","parameters":{}}"""))
                emit(GenerationEvent.Completed(metrics))
            }
        }
        val agent = AgentOrchestrator(ai, registry, ToolExecutor(registry, PermissionManager { true }, { true }),
            localCommands = LocalCommandEngine())
        val answer = agent.respond(request("Explique algoritmos"), confirm = { error("Unexpected confirmation") })
        assertFalse(answer.persist)
        assertFalse(registry.promptSchema.contains("discarContato"))
    }

    private fun LocalCommandEngine.call(text: String) = (interpret(text) as LocalCommand.Execute).call
    private fun request(message: String) = ChatRequest("test", message)
    private fun fakeAi(response: () -> Flow<GenerationEvent>) = object : AIEngine {
        override fun generate(request: ChatRequest) = response()
    }
    private val metrics = GenerationMetrics(1, 2, 3, null, null, null, 0, 0, 0)
}

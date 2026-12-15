package br.com.jarvis

import br.com.jarvis.ai.*
import br.com.jarvis.desktop.*
import br.com.jarvis.tool.*
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DesktopToolsTest {
    private val sent = mutableListOf<String>()
    private var computers = listOf(DesktopTarget("abcdef123456", "NomePrivado"))
    private val gateway = object : DesktopGateway {
        override suspend fun targets() = computers
        override suspend fun request(id: String, action: String): DesktopReply {
            sent += "$id:$action"
            return DesktopReply(true, "RAM em uso: 4 de 8 GiB.")
        }
    }
    private val registry = ToolRegistry(DesktopTools(gateway) { action, pc -> "$action $pc" }.definitions())
    private val executor = ToolExecutor(registry, PermissionManager { true }, { true })
    private val target = mapOf("computador" to ToolValue.Text("unico"))

    @Test fun desktopCommandsNeverUsePhoneLauncherOrPowerCut() {
        val local = LocalCommandEngine()
        fun name(input: String) = (local.interpret(input) as LocalCommand.Execute).call.name
        assertEquals("abrirAplicativoPC", name("Abra o VS Code no meu computador."))
        assertEquals("desligarComputador", name("Desligue meu computador."))
        assertEquals("ligarComputador", name("Ligue meu computador."))
    }

    @Test fun rejectsInjectionAmbiguityAndDeniedActions() = runTest {
        for (input in listOf("cmd", "pwsh", "vscode ", "file://", "vscode;")) {
            val call = ToolCall("abrirAplicativoPC", target + ("aplicativo" to ToolValue.Text(input)))
            assertEquals(ToolStatus.InvalidCall, executor.execute(call, { error("sem aprovação") }).status)
        }
        for (name in listOf("reiniciarComputador","desligarComputador","bloquearComputador","abrirAcessoRemoto")) {
            val result = executor.execute(ToolCall(name,target), { assertTrue(it.message!!.contains("NomePrivado")); false })
            assertEquals(ToolStatus.Declined, result.status)
        }
        computers = computers + DesktopTarget("012345abcdef", "Outro")
        assertEquals(ToolStatus.Unavailable, executor.execute(ToolCall("desligarComputador",target), { true }).status)
        assertTrue(sent.isEmpty())
    }

    @Test fun remoteToolOpensOnlyApprovedPickerWithoutSharingTheAddress() = runTest {
        val selected = mutableListOf<String>()
        val tools = DesktopTools(gateway, showRemote = { selected.add(it) }) { action, pc -> "$action $pc" }
        val catalog = ToolRegistry(tools.definitions())
        val runner = ToolExecutor(catalog, PermissionManager { true }, { true })
        val call = ToolCall("abrirAcessoRemoto", target)
        runner.execute(call, { false })
        assertTrue(selected.isEmpty())
        val receipt = runner.execute(call, { true })
        assertEquals(listOf("abcdef123456"), selected)
        assertFalse(receipt.message.contains("NomePrivado"))
        assertTrue(sent.isEmpty())
    }

    @Test fun approvalBindsTargetAndProgram() = runTest {
        val call = ToolCall("abrirAplicativoPC",target + ("aplicativo" to ToolValue.Text("vscode")))
        executor.execute(call, {
            assertTrue(it.message!!.startsWith("open-vscode"))
            computers = emptyList()
            true
        })
        assertEquals(listOf("abcdef123456:open-vscode"), sent)
    }

    @Test fun geminiReceivesOnlyMeasurementAndDuplicateIsRejected() = runTest {
        val engine = object : AIEngine {
            override fun generate(request: ChatRequest) = flow {
                assertEquals(14, request.functions.size)
                val plan = request.functionRounds.isEmpty()
                val call = """{"name":"consultarUsoRAM","parameters":{"computador":"unico"}}"""
                if (!plan) {
                    val results = request.functionRounds.single().results
                    assertTrue(results.first().contains("4 de 8 GiB"))
                    assertTrue(results.last().contains("Declined"))
                    assertFalse(results.toString().contains("NomePrivado"))
                }
                emit(GenerationEvent.Text(if (plan) "[$call,$call]" else "Metade da RAM está em uso."))
                emit(GenerationEvent.Completed(GenerationMetrics(0,null,1,null,null,null,0,0,0),
                    nativeReply = if (plan) "native" else null))
            }
        }
        val answer = AgentOrchestrator(engine,registry,executor).respond(
            ChatRequest("local","Quanto de RAM meu computador usa?",provider = AIProvider.Gemini,maxToolCalls = 3),
            confirm = { error("consulta") })
        assertTrue(answer.text.contains("Metade"))
        assertEquals(listOf("abcdef123456:ram"), sent)
    }
}
package br.com.jarvis.planner

import br.com.jarvis.tool.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class PlannerTest {
    private var executions = 0
    private val registry = ToolRegistry(listOf(
        ToolDefinition("read", "Ler") { executions++; ToolResult.success("ok") },
        ToolDefinition("write", "Salvar", permissions = setOf(ToolPermission.Notifications),
            needsConfirmation = true) { executions++; ToolResult.success("ok") },
        ToolDefinition("fail", "Erro") { error("erro") },
    ))
    private fun plan(vararg names: String) = Plan(names.map { it to ToolCall(it, emptyMap()) }, registry)
    private fun executor(allow: Boolean = true) = ToolExecutor(registry, PermissionManager { allow }, { true })

    @Test fun orderingAndDenial() = runBlocking {
        val p = plan("read", "write", "read")
        val result = p.run(executor(), {
            assertEquals(Stage.WAITING_CONFIRMATION, p.steps.value[1].stage)
            false
        })
        assertEquals(listOf(Stage.SUCCESS, Stage.FAILED, Stage.SKIPPED), result.map { it.stage })
        assertEquals(ToolStatus.Declined, result[1].result?.status)
        assertEquals(1, executions)
        assertTrue(runCatching { p.run(executor(), { true }) }.isFailure)
        assertEquals(1, executions)
    }

    @Test fun permissionAndFailure() = runBlocking {
        assertEquals(ToolStatus.PermissionDenied, plan("write").run(executor(false), { true }).first().result?.status)
        assertEquals(Stage.SKIPPED, plan("fail", "read").run(executor(), { true }).last().stage)
        assertEquals(0, executions)
    }

    @Test fun cancellation() = runBlocking {
        val p = plan("write", "read")
        val waiting = CompletableDeferred<Unit>()
        val job = launch { p.run(executor(), { waiting.complete(Unit); awaitCancellation() }) }
        waiting.await()
        job.cancelAndJoin()
        assertEquals(listOf(Stage.CANCELLED, Stage.SKIPPED), p.steps.value.map { it.stage })
        assertEquals(0, executions)
    }

    @Test fun optionalWeatherDoesNotSuppressTasks() = runBlocking {
        val steps = Plan(listOf("previsão" to ToolCall("fail", emptyMap()), "tarefas" to ToolCall("read", emptyMap())),
            registry, setOf(1)).run(executor(), { true })
        assertEquals(listOf(Stage.FAILED, Stage.SUCCESS), steps.map { it.stage })
        assertNull(steps.last().depends)
    }

    @Test fun shoppingAndCommands() {
        assertEquals(2, splitCommands("adicione leite e pao a lista de compras").size)
        assertEquals(2, splitCommands("abra o youtube e coloque o volume em 30%").size)
        assertEquals(3, splitCommands("me diga a hora, a bateria e a previsao do tempo").size)
        assertEquals(1, splitCommands("anote agua e ligue a lanterna").size)
    }
}

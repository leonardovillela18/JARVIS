package br.com.jarvis.tool

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class IntelligencePolicyTest {
    @Test fun revokedDuringApproval() = runTest {
        var executions=0
        var enabled=true
        val registry=ToolRegistry(listOf(ToolDefinition("teste","Teste",needsConfirmation=true) {
            executions++
            ToolResult.success("ok")
        }))
        val executor=ToolExecutor(registry,PermissionManager { true },{ true })
        executor.permitted={ enabled }
        val call=ToolCall("teste",emptyMap())
        assertEquals(ToolStatus.PermissionDenied,executor.execute(call,{ enabled=false; true }).status)
        assertEquals(ToolStatus.PermissionDenied,executor.execute(call,{ error("não deve pedir") }).status)
        enabled=true
        assertEquals(ToolStatus.Declined,executor.execute(call,{false}).status)
        assertEquals(ToolStatus.InvalidCall,executor.execute(call.copy(parameters=mapOf("extra" to ToolValue.Text("x"))),{true}).status)
        assertEquals(0,executions)
    }

    @Test fun catalogDoesNotExposePrivateOrUnrelatedEntries() {
        val all=(1..120).map { i ->
            ToolDefinition("tool$i",if(i<=2)"bateria" else "outra",privateTurn=i==1) { error("execução") }
        }
        val selected=ToolRegistry(all).shortlist("Confira a bateria")
        assertEquals(listOf("tool2"),selected.catalog.map { it.name })
    }
}

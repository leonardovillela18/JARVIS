package br.com.jarvis.planner

import br.com.jarvis.tool.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class GoalTest {
    @Test fun overlapBoundedAndOnce() = runTest {
        val names=listOf("consultarHora","consultarData")
        var active=0
        var peak=0
        val registry=ToolRegistry(names.map { name -> ToolDefinition(name,"teste") {
            active++
            peak=maxOf(active,peak)
            delay(20)
            active--
            ToolResult.success("ok")
        } })
        val executor=ToolExecutor(registry,PermissionManager { true },{true})
        val commands=names.map { it to ToolCall(it,emptyMap()) }
        val plan=Plan(commands,registry,parallel=true)
        assertTrue(plan.run(executor,{false}).all { it.stage==Stage.SUCCESS && it.depends==null })
        assertEquals(2,peak)
        assertTrue(runCatching { plan.run(executor,{true}) }.isFailure)
        assertTrue(runCatching { Plan(commands+commands,registry,parallel=true) }.isFailure)
        assertTrue(runCatching { Plan(listOf("x" to ToolCall("envio",emptyMap())),registry,parallel=true) }.isFailure)
    }
}

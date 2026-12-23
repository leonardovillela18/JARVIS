package br.com.jarvis.planner

import br.com.jarvis.tool.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.atomic.AtomicBoolean

enum class Stage { PENDING, RUNNING, WAITING_CONFIRMATION, SUCCESS, FAILED, CANCELLED, SKIPPED }

data class Step(
    val id: Int, val intent: String, val call: ToolCall, val permissions: Set<ToolPermission>,
    val confirmation: Boolean, val depends: Int? = if (id > 1) id - 1 else null,
    val stage: Stage = Stage.PENDING, val result: ToolResult? = null,
)

class Plan(commands: List<Pair<String, ToolCall>>, registry: ToolRegistry,
           private val optional: Set<Int> = emptySet(), private val parallel: Boolean = false) {
    val id = java.util.UUID.randomUUID().toString()
    init {
        if (parallel) require(commands.size <= 5 && commands.all { (_,call) ->
            call.name in setOf("consultarHora","consultarBateria","consultarData") ||
                call.name=="organizar" && call.text("pedido") in setOf("tarefas de hoje","meus lembretes","tarefas pendentes") ||
                call.name=="consultarPessoal" && call.text("tipo")=="agenda"
        } && commands.distinctBy { it.second }.size==commands.size)
    }
    init { require(commands.size in 1..20) }
    private val started = AtomicBoolean()
    private val mutable = MutableStateFlow(commands.mapIndexed { i, (text, call) ->
        val tool = registry.lookup(call.name)
        Step(i + 1, text, call, tool?.permissions.orEmpty(), tool?.needsConfirmation == true || tool?.prepare != null,
            depends = if (parallel) null else (i downTo 1).firstOrNull { it !in optional })
    })
    val steps = mutable.asStateFlow()

    suspend fun run(executor: ToolExecutor, confirm: suspend (ToolApproval) -> Boolean,
                    executing: () -> Unit = {}, explicit: Boolean = false): List<Step> {
        check(started.compareAndSet(false, true))
        fun change(id: Int, stage: Stage, result: ToolResult? = null) {
            mutable.update { list -> list.map { if (it.id == id) it.copy(stage = stage, result = result) else it } }
        }
        suspend fun process(step: Step): Boolean {
                currentCoroutineContext().ensureActive()
                change(step.id, Stage.RUNNING)
                fun retryable() = step.call.name in setOf("consultarHora","consultarData","consultarBateria")
                var result = executor.execute(step.call, {
                    change(step.id, Stage.WAITING_CONFIRMATION)
                    confirm(it)
                }, {
                    change(step.id, Stage.RUNNING)
                    executing()
                }, explicitLocal = explicit)
                if (result.status==ToolStatus.Timeout && retryable()) {
                    currentCoroutineContext().ensureActive()
                    result=executor.execute(step.call,confirm,executing)
                }
                val ok = result.status == ToolStatus.Success
                change(step.id, if (ok) Stage.SUCCESS else Stage.FAILED, result)
                return ok || step.id in optional
        }
        try {
            if (parallel) coroutineScope {
                steps.value.map { async { process(it) } }.awaitAll()
            } else for (step in steps.value) if (!process(step)) break
        } finally {
            mutable.update { list -> list.map {
                when (it.stage) {
                    Stage.PENDING -> it.copy(stage = Stage.SKIPPED)
                    Stage.RUNNING, Stage.WAITING_CONFIRMATION -> it.copy(stage = Stage.CANCELLED)
                    else -> it
                }
            } }
        }
        return steps.value
    }
}

fun splitCommands(text: String): List<String> {
    if (text == "me diga a hora, a bateria e a previsao do tempo")
        return listOf("hora", "bateria", "previsao do tempo")
    Regex("adicione (.+) a lista de compras").matchEntire(text)?.let { match ->
        return match.groupValues[1].split(" e ").map { "adicione $it a lista de compras" }
    }
    if (text.startsWith("anote ") || text.startsWith("lembre ") || text.startsWith("me lembre ")) return listOf(text)
    return text.split(Regex("(?:, | e )(?:depois )?(?=(?:abra|coloque|ajuste|ligue|desligue|me diga|me leve|adicione|consulte|pause|retome) )"))
}

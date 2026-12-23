package br.com.jarvis.tool

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

class PermissionManager(private val granted: (ToolPermission) -> Boolean) {
    fun permits(tool: ToolDefinition) = tool.permissions.all(granted)
}

class ToolExecutor(
    private val registry: ToolRegistry,
    private val permissions: PermissionManager,
    private val isForeground: () -> Boolean,
    private val executionMillis: Long = 5_000,
    private val approvalMillis: Long = 60_000,
) {
    var permitted: (ToolCall) -> Boolean = { true }
    var report: (ToolCall, ToolResult, Long) -> Unit = { _,_,_ -> }
    suspend fun execute(
        call: ToolCall, confirm: suspend (ToolApproval) -> Boolean,
        onExecuting: () -> Unit = {}, explicitLocal: Boolean = false,
    ): ToolResult {
        val start = System.nanoTime()
        return checked(call, confirm, onExecuting, explicitLocal).also {
            report(call,it,(System.nanoTime()-start)/1_000_000)
        }
    }

    private fun restricted() = ToolResult(ToolStatus.PermissionDenied,"A Central de Inteligência restringe esta operação.")
    private suspend fun checked(
        call: ToolCall,
        confirm: suspend (ToolApproval) -> Boolean,
        onExecuting: () -> Unit = {},
        explicitLocal: Boolean = false,
    ): ToolResult {
        val tool = registry.lookup(call.name)
            ?: return ToolResult(ToolStatus.UnknownTool, "Ferramenta indisponível.")
        val validated = call.copy(parameters = call.parameters.toMap())
        if (validated.parameters.keys != tool.parameters.keys ||
            validated.parameters.any { (name, value) -> !tool.parameters.getValue(name).accepts(value) }
        ) return ToolResult(ToolStatus.InvalidCall, "Os argumentos não correspondem ao esquema da ferramenta.")

        if (!permitted(validated)) return restricted()
        if (!isForeground()) return unavailable()
        if (tool.needsConfirmation && !(explicitLocal && tool.directWhenExplicit)) {
            when (withTimeoutOrNull(approvalMillis) { confirm(ToolApproval(validated, tool.permissions)) }) {
                null -> return ToolResult(ToolStatus.Timeout, "O prazo para confirmar a ação terminou.")
                false -> return ToolResult(ToolStatus.Declined, "A ação não foi autorizada.")
                true -> Unit
            }
        }
        if (!isForeground()) return unavailable()
        if (!permitted(validated)) return restricted()
        if (!permissions.permits(tool)) {
            return ToolResult(ToolStatus.PermissionDenied, "O Android não concedeu a permissão necessária.")
        }
        return try {
            val prepared = if (tool.prepare != null) {
                when (val proposal = withTimeoutOrNull(executionMillis) { tool.prepare.invoke(validated) }) {
                    null -> return ToolResult(ToolStatus.Timeout, "A consulta excedeu o prazo.")
                    is ToolPreparation.Rejected -> return proposal.result
                    is ToolPreparation.Ready -> {
                        when (withTimeoutOrNull(approvalMillis) { confirm(ToolApproval(validated, emptySet(), proposal.message)) }) {
                            null -> return ToolResult(ToolStatus.Timeout, "O prazo para confirmar a ação terminou.")
                            false -> return ToolResult(ToolStatus.Declined, "A ação não foi autorizada.")
                            true -> Unit
                        }
                        if (!isForeground()) return unavailable()
                        if (!permissions.permits(tool)) return ToolResult(ToolStatus.PermissionDenied, "A permissão foi revogada.")
                        proposal.execute
                    }
                }
            } else null
            withTimeoutOrNull(tool.timeoutMillis ?: executionMillis) {
                currentCoroutineContext().ensureActive()
                if (!permitted(validated)) return@withTimeoutOrNull restricted()
                onExecuting()
                if (prepared != null) prepared() else tool.execute(validated)
            } ?: ToolResult(ToolStatus.Timeout, "A execução excedeu o prazo. O efeito não pôde ser confirmado.")
        } catch (error: CancellationException) {
            throw error
        } catch (_: SecurityException) {
            ToolResult(ToolStatus.PermissionDenied, "O Android bloqueou a operação.")
        } catch (_: Exception) {
            ToolResult(ToolStatus.Failed, "A operação falhou e o efeito não pôde ser confirmado.")
        }
    }

    private fun unavailable() = ToolResult(ToolStatus.Unavailable, "A ação exige que o JARVIS esteja em primeiro plano.")
}

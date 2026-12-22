package br.com.jarvis

import br.com.jarvis.desktop.DesktopGateway
import br.com.jarvis.smarthome.OutletState
import br.com.jarvis.tool.*
import kotlinx.coroutines.delay

/** Electrical state and authenticated desktop reachability are separate checks. */
internal class WorkComputer(
    private val gateway: DesktopGateway, private val home: SmartHomeSession, private val foreground: () -> Boolean,
) {
    fun definitions() = listOf(
        ToolDefinition("prepararComputador", "Verificar o PC e solicitar energia se a tomada estiver desligada",
            localOnly = true, privateTurn = true, needsConfirmation = true, timeoutMillis = 35000) {
            val pc = gateway.targets().singleOrNull()
                ?: return@ToolDefinition ToolResult(ToolStatus.Unavailable, "É necessário um único PC pareado.")
            val reply = gateway.request(pc.id, "state")
            if (reply.ok) return@ToolDefinition ToolResult.success(reply.message)
            val linked = home.linked.value
                ?: return@ToolDefinition ToolResult(ToolStatus.Unavailable, reply.message)
            if (!foreground()) return@ToolDefinition ToolResult(ToolStatus.Unavailable, "Volte ao JARVIS.")
            when (linked.automation.computerState()) {
                OutletState.Off -> {
                    if (!foreground()) return@ToolDefinition ToolResult(ToolStatus.Unavailable, "Volte ao JARVIS.")
                    ToolResult.success(linked.automation.startComputer().computerMessage())
                }
                OutletState.On -> ToolResult.success("Tomada já ligada. Vou aguardar o Desktop.")
                OutletState.Unknown -> ToolResult(ToolStatus.Unavailable, "Estado elétrico desconhecido.")
            }
        },
        ToolDefinition("aguardarComputador", "Aguardar conexão autenticada", localOnly = true, privateTurn = true,
            timeoutMillis = 75000) {
            val pc = gateway.targets().singleOrNull()
                ?: return@ToolDefinition ToolResult(ToolStatus.Unavailable, "Confira o pareamento.")
            repeat(6) { attempt ->
                if (attempt > 0) delay(5000)
                if (!foreground()) return@ToolDefinition ToolResult(ToolStatus.Unavailable, "Volte ao JARVIS.")
                val reply = gateway.request(pc.id, "state")
                if (reply.ok) return@ToolDefinition ToolResult.success(reply.message)
            }
            ToolResult(ToolStatus.Unavailable, "Conexão com o Desktop não confirmada.")
        },
    )
}

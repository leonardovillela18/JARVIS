package br.com.jarvis

import br.com.jarvis.desktop.DesktopGateway
import br.com.jarvis.desktop.DesktopTarget
import br.com.jarvis.tool.*

internal class DesktopTools(
    private val gateway: DesktopGateway,
    private val showRemote: (String) -> Boolean = { false },
    private val approval: (String, String) -> String,
) {
    private val target = mapOf("computador" to ToolParameter.Text(
        "Use unico se houver um só PC ou o identificador retornado por listarComputadores",
        12, Regex("unico|[a-f0-9]{12}"),
    ))

    fun definitions() = listOf(
        ToolDefinition("listarComputadores", "Lista identificadores dos PCs pareados, sem consultar energia") {
            val ids = gateway.targets().map { it.id }
            ToolResult.success(if (ids.isEmpty()) "Nenhum computador pareado." else ids.joinToString())
        },
        tool("consultarEstadoComputador", "Verifica se o PC ligou e o estado da sessão Windows", "state"),
        tool("consultarHardwareComputador", "Arquitetura, processadores lógicos e RAM do PC", "hardware"),
        tool("consultarUsoCPU", "Uso atual da CPU do PC", "cpu"),
        tool("consultarUsoRAM", "RAM usada e total do PC", "ram"),
        tool("consultarArmazenamentoPC", "Espaço livre e total em discos fixos", "storage"),
        tool("consultarTemperaturaPC", "Temperatura do PC se houver sensor ACPI", "temperature"),
        tool("consultarTempoAtividade", "Tempo desde a inicialização do PC", "uptime"),
        tool("listarAplicativosAutorizados", "Lista permitida no painel da sessão desbloqueada", "apps"),
        tool("abrirAplicativoPC", "Abrir aplicativo autorizado no Windows", "open", true),
        tool("bloquearComputador", "Bloquear a sessão do Windows", "lock", true),
        tool("reiniciarComputador", "Reiniciar o Windows", "restart", true),
        tool("desligarComputador", "Desligar pelo Windows sem cortar energia", "shutdown", true),
        tool("abrirAcessoRemoto", "Abrir a tela de acesso remoto ao PC para escolher RustDesk ou RDP, sem autenticar", "remote", true),
    ) + desktopControlTools(gateway)

    private suspend fun resolve(call: ToolCall): DesktopTarget? {
        val id = call.text("computador")
        return gateway.targets().singleOrNull { id == "unico" || it.id == id }
    }

    private fun unavailable() = ToolResult(ToolStatus.Unavailable,
        "Selecione um único computador pareado pelo identificador de listarComputadores.")

    private fun tool(name: String, description: String, operation: String, sensitive: Boolean = false): ToolDefinition {
        val params = if (operation == "open") target + ("aplicativo" to
            ToolParameter.Text("vscode para VS Code ou notepad para Bloco de Notas", 7, Regex("vscode|notepad"))) else target
        fun action(call: ToolCall) = if (operation == "open") "open-" + call.text("aplicativo") else operation
        suspend fun run(pc: DesktopTarget, call: ToolCall): ToolResult {
            if (operation == "remote") {
                return if (showRemote(pc.id)) ToolResult.success("Tela de acesso remoto solicitada. Escolha o cliente e autentique-se nele.", true)
                else ToolResult(ToolStatus.Unavailable, "Abra o JARVIS em primeiro plano para acessar o PC.")
            }
            val reply = gateway.request(pc.id, action(call))
            return if (reply.ok) ToolResult.success(reply.message, reportVerbatim = sensitive)
            else ToolResult(ToolStatus.Unavailable, reply.message)
        }
        return ToolDefinition(name, description, params, timeoutMillis = 18_000,
            prepare = if (!sensitive) null else { call ->
                val pc = resolve(call)
                if (pc == null) ToolPreparation.Rejected(unavailable())
                else ToolPreparation.Ready(approval(action(call), "${pc.name} (${pc.id})")) { run(pc, call) }
            },
        ) { call ->
            check(!sensitive)
            resolve(call)?.let { run(it, call) } ?: unavailable()
        }
    }
}
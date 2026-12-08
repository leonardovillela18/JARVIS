package br.com.jarvis

import br.com.jarvis.automation.PowerOutcome
import br.com.jarvis.smarthome.Consumption
import br.com.jarvis.smarthome.OutletState
import br.com.jarvis.smarthome.SmartHomeException
import br.com.jarvis.smarthome.SmartHomeFailure
import br.com.jarvis.tool.ToolDefinition
import br.com.jarvis.tool.ToolParameter
import br.com.jarvis.tool.ToolResult
import br.com.jarvis.tool.ToolStatus
import java.util.Locale

internal class SmartHomeTools(private val session: SmartHomeSession) {
    fun definitions() = listOf(
        tool("ligarComputador", "Energiza a tomada protegida do computador, somente se estiver desligada") { home ->
            val result = home.automation.startComputer()
            ToolResult.success(result.computerMessage(), reportVerbatim = true)
        },
        tool("consultarEstadoTomada", "Consulta o estado elétrico da tomada do computador") { home ->
            val state = home.automation.computerState()
            if (state == OutletState.Unknown) throw SmartHomeException(SmartHomeFailure.StateUnknown)
            ToolResult.success("Tomada do computador: ${state.portuguese()}.")
        },
        tool("consultarConsumo", "Consulta potência e energia da tomada do computador, se houver sensores") { home ->
            ToolResult.success(home.automation.computerConsumption().portuguese())
        },
        tool("listarDispositivos", "Lista tomadas autorizadas e seus estados") { home ->
            val outlets = home.automation.listDevices()
            ToolResult.success(outlets.joinToString("\n") { "${it.id}: ${it.state.portuguese()}" })
        },
        ToolDefinition(
            "controlarDispositivo", "Liga ou desliga uma tomada autorizada. A do computador só pode receber ligar",
            mapOf(
                "id" to ToolParameter.Text("Entidade exata switch.* configurada", 103, Regex("switch\\.[a-z0-9_]{1,96}")),
                "acao" to ToolParameter.Text("ligar ou desligar", 8, Regex("ligar|desligar")),
            ),
            needsConfirmation = true,
            timeoutMillis = 15_000,
        ) { call ->
            withConnection { home ->
                val target = call.text("id")
                val on = call.text("acao") == "ligar"
                val outcome = home.automation.control(target, on)
                val message = if (target == home.computer) outcome.computerMessage()
                else "$target: ${if (on) "ligada" else "desligada"} (estado informado pelo Home Assistant)."
                ToolResult.success(message, reportVerbatim = true)
            }
        },
    )

    private fun tool(name: String, description: String, action: suspend (LinkedHome) -> ToolResult) =
        ToolDefinition(name, description, needsConfirmation = true, timeoutMillis = 15_000) {
            withConnection(action)
        }

    private suspend fun withConnection(action: suspend (LinkedHome) -> ToolResult): ToolResult {
        val home = session.linked.value
            ?: return ToolResult(ToolStatus.Unavailable, "Configure uma integração real em Dispositivos.")
        return try {
            action(home)
        } catch (error: SmartHomeException) {
            ToolResult(ToolStatus.Unavailable, error.reason.portuguese())
        }
    }
}

internal fun PowerOutcome.computerMessage() = when (this) {
    PowerOutcome.AlreadyInState -> "A tomada já estava ligada. Nenhum comando foi enviado. O estado do computador não foi verificado."
    PowerOutcome.Confirmed -> "Tomada ligada e estado confirmado pelo Home Assistant. O estado do computador não foi verificado."
}

internal fun OutletState.portuguese() = when (this) {
    OutletState.On -> "ligada"
    OutletState.Off -> "desligada"
    OutletState.Unknown -> "estado desconhecido"
}

internal fun Consumption.portuguese(): String {
    val locale = Locale.forLanguageTag("pt-BR")
    return listOfNotNull(
        powerWatts?.let { String.format(locale, "Potência: %.2f W", it) },
        energyKWh?.let { String.format(locale, "Energia medida pelo sensor: %.3f kWh", it) },
    ).joinToString(" · ")
}

internal fun SmartHomeFailure.portuguese() = when (this) {
    SmartHomeFailure.Configuration -> "Configuração inválida. Informe um endereço HTTPS, um token e entidades válidas."
    SmartHomeFailure.Authentication -> "O Home Assistant recusou a autenticação ou a autorização."
    SmartHomeFailure.Network -> "Não foi possível concluir a comunicação HTTPS. O efeito da operação não está confirmado."
    SmartHomeFailure.Service -> "O Home Assistant retornou uma resposta inesperada."
    SmartHomeFailure.UnknownDevice -> "A entidade não está autorizada ou não foi encontrada no Home Assistant."
    SmartHomeFailure.StateUnknown -> "O Home Assistant não informou um estado conhecido. A consulta ou ação foi interrompida."
    SmartHomeFailure.Unconfirmed -> "O comando foi enviado, mas o estado esperado não foi confirmado."
    SmartHomeFailure.Unsupported -> "Os sensores de consumo desta tomada não estão configurados."
    SmartHomeFailure.ProtectedOutlet -> "Desligar a tomada protegida do computador é bloqueado."
}

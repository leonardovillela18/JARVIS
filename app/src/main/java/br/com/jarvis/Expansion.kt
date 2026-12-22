package br.com.jarvis

import br.com.jarvis.planner.*
import br.com.jarvis.tool.*
import br.com.jarvis.utility.normalize
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalTime

internal class Expansion(
    val organization: OrganizationTools,
    private val phone: (String) -> ToolCall?,
    private val registry: ToolRegistry,
    private val executor: ToolExecutor,
) {
    private val active = MutableStateFlow<Plan?>(null)
    val plan = active.asStateFlow()
    private val local = LocalCommandEngine()
    private fun reply(value: String) = AgentAnswer(value, null, false, false)

    suspend fun respond(input: String, confirm: suspend (ToolApproval) -> Boolean,
                        executing: () -> Unit): AgentAnswer? {
        if (input.startsWith("Pergunta visual: ")) return null
        return try {
            route(input, confirm, executing)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            reply("Não consegui concluir o pedido local. Confira os dados em Organização.")
        }
    }

    private suspend fun route(input: String, confirm: suspend (ToolApproval) -> Boolean,
                              executing: () -> Unit): AgentAnswer? {
        val text = normalize(input)
        val profile = organization.profile.values.first()
        val requested = Regex("""(?:execute|inicie) (?:minha |a )?rotina (?:de )?(.+)""")
            .matchEntire(text)?.groupValues?.get(1)
        val candidates = organization.store.routines().map { it.routine() }
            .filter { if (requested != null) normalize(it.name) == requested else it.enabled && text in it.triggers }
        if (candidates.size > 1) return reply("Mais de uma rotina corresponde. Use o nome completo.")
        val routine = candidates.singleOrNull()
        if (requested != null && routine == null) return reply("Rotina não encontrada.")
        if (routine != null && !routine.available(LocalTime.now())) return reply("Rotina desativada ou fora do período configurado.")
        if (text == "cancele a rotina") return reply("Não há rotina em execução.")

        val single = if (routine == null) organization.resolve(input, profile) else null
        val parts = when {
            routine != null -> routine.commands()
            single != null && !text.startsWith("adicione ") -> listOf(input)
            else -> splitCommands(text)
        }
        if (parts.size !in 1..18) return reply("Configure entre uma e dezoito ações.")
        val compound = routine != null || parts.size > 1
        val commands = mutableListOf<Pair<String, ToolCall>>()
        if (routine?.confirm == true) commands += "Confirmação" to namedCall("confirmarRotina", "nome" to routine.name)
        for (part in parts) {
            val key = normalize(part)
            val call = (if (!compound) single else organization.resolve(part, profile)) ?: phone(key)
                ?: when {
                    key in listOf("leia o qr code", "leia o codigo de barras", "leia o codigo qr") ->
                        namedCall("consultarCenaVisual", "pergunta" to key)
                    key == "previsao do tempo" && profile["cidade"] != null ->
                        namedCall("consultarPrevisao", "cidade" to profile.getValue("cidade"))
                    key == "hora" || key == "me diga a hora" -> namedCall("consultarHora")
                    key == "prepare o computador" -> namedCall("prepararComputador")
                    key == "aguarde o computador" -> namedCall("aguardarComputador")
                    key == "data" -> namedCall("consultarData")
                    key == "me diga a bateria" || key == "bateria" -> namedCall("consultarBateria")
                    key.startsWith("me leve para a faculdade") || key.startsWith("abra o site ") ||
                        key == "lembre meu retorno" || key == "previsao do tempo" ->
                        namedCall("dadosAusentes")
                    key.matches(Regex("(ligue|desligue) a tomada switch\\.[a-z0-9_]+")) ->
                        namedCall("controlarDispositivo", "id" to key.substringAfterLast(' '),
                            "acao" to if (key.startsWith("ligue")) "ligar" else "desligar")
                    compound -> (local.interpret(key) as? LocalCommand.Execute)?.call
                    else -> null
                }
            if (call == null) {
                if (compound) return reply("Não reconheci “$part”. Nenhuma etapa foi executada.")
                return organization.answer(text, profile)?.let(::reply)
            }
            if (compound && call.name in setOf("definirPerfil", "alterarOrganizacao", "gerarSenha"))
                return reply("Faça essa alteração separadamente.")
            commands += part to call
        }
        // An Intent can put the Activity in the background. Run in-app controls before leaving it.
        if (routine == null && commands.size == 2 && commands.first().second.name == "abrirAplicativo") {
            when (commands.last().second.name) {
                "ajustarVolume" -> commands.reverse()
                "abrirDestino", "irParaCasa" -> if (commands.first().second.text("nome") in setOf("maps", "google maps"))
                    commands.removeAt(0)
            }
        }
        if (commands.map { it.second }.distinct().size != commands.size)
            return reply("Há uma etapa repetida. Confira a sequência.")
        val optional = commands.mapIndexedNotNull { index, pair ->
            (index + 1).takeIf { routine != null && pair.first == "previsao do tempo" }
        }.toSet()
        val plan = Plan(commands, registry, optional)
        if (compound && !active.compareAndSet(null, plan)) return reply("Já existe uma sequência em execução.")
        try {
            val results = plan.run(executor, confirm, executing, explicit = !compound)
            return reply(results.joinToString("\n") { step ->
                val prefix = if (compound) "${step.id}. ${step.intent} — " else ""
                prefix + when (step.stage) {
                    Stage.SUCCESS -> step.result!!.message
                    Stage.FAILED -> "Falhou. " + step.result!!.message
                    else -> "Etapa ignorada."
                }
            })
        } finally {
            if (compound) {
                active.compareAndSet(plan, null)
                val summary = plan.steps.value.joinToString(" · ") {
                    when (it.stage) {
                        Stage.SUCCESS -> "concluída"
                        Stage.FAILED -> "falha"
                        Stage.CANCELLED -> "cancelada"
                        else -> "ignorada"
                    }
                }
                withContext(NonCancellable) {
                    organization.store.log((routine?.name ?: "Sequência") + " · " + summary)
                }
            }
        }
    }
}

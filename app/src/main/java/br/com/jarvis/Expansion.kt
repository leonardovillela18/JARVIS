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
    val registry: ToolRegistry,
    private val executor: ToolExecutor,
    val core: Intelligence? = null,
) {
    private val active = MutableStateFlow<Plan?>(null)
    val plan = active.asStateFlow()
    private val local = LocalCommandEngine()
    private fun reply(value: String) = AgentAnswer(value, null, false, false)

    suspend fun respond(input: String, confirm: suspend (ToolApproval) -> Boolean, executing: () -> Unit) =
        respond(input,confirm,"",executing)

    suspend fun respond(input: String, confirm: suspend (ToolApproval) -> Boolean, device: String,
                        executing: () -> Unit): AgentAnswer? {
        if (input.startsWith("Pergunta visual: ")) return null
        return try {
            route(input, confirm, executing,device)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            reply("Não consegui concluir o pedido local. Confira os dados em Organização.")
        }
    }

    private suspend fun route(input: String, confirm: suspend (ToolApproval) -> Boolean,
                              executing: () -> Unit, device: String = ""): AgentAnswer? {
        val text = normalize(input)
        val profile = organization.profile.values.first()
        if (text=="pc" && profile["referencia pc"]=="computador principal")
            return route("desempenho do pc",confirm,executing)
        if (text=="faculdade" && profile["atalho faculdade"]=="destino")
            return route("me leve para a faculdade",confirm,executing)
        if (text=="pare de sugerir isso" && core!=null) {
            core.configure(suggestions=false)
            return reply("Desativei as sugestões contextuais.")
        }
        if (text=="quanto tempo falta para eu voltar do almoco") return reply(organization.remaining())
        Regex("quais projetos meus utilizam ([a-z0-9+#. -]+)").matchEntire(text)?.let { match ->
            val names = profile.filter { (key,value) -> key.startsWith("projeto ") && normalize(value)==match.groupValues[1] }
                .keys.map { it.removePrefix("projeto ") }
            core?.trace?.update { it.copy(memories=names.size) }
            return reply(names.joinToString(", ").ifEmpty { "Não encontrei projetos com essa tecnologia no perfil." })
        }
        if (text in listOf("com o que eu trabalho","qual minha profissao","qual e o nome daquela inteligencia artificial que estou desenvolvendo") && core!=null)
            return reply(core.recall(input))
        if (text=="quando eu disser modo gamer, abra discord e steam" || text=="quando eu disser modo gamer abra discord e steam")
            return route("crie uma rotina chamada modo gamer com abra o discord no pc;abra o steam no pc",confirm,executing)
        val morning = text=="organize minha manha"
        val project = Regex("prepare (?:meu |o )?(?:computador|pc) para trabalhar no projeto (?:de )?([a-z0-9 -]{1,48})")
            .matchEntire(text)?.groupValues?.get(1)
        val requested = Regex("""(?:execute|inicie) (?:minha |a )?rotina (?:de )?(.+)""")
            .matchEntire(text)?.groupValues?.get(1)
        val candidates = organization.store.routines().map { it.routine() }
            .filter { if (requested != null) normalize(it.name) == requested else it.enabled && text in it.triggers }
        if (candidates.size > 1) return reply("Mais de uma rotina corresponde. Use o nome completo.")
        val routine = candidates.singleOrNull()
        if (requested != null && routine == null) return reply("Rotina não encontrada.")
        if (routine != null && !routine.available(LocalTime.now())) return reply("Rotina desativada ou fora do período configurado.")
        if (text == "cancele a rotina") return reply("Não há rotina em execução.")

        if (routine!=null && core?.level?.value==1) return reply("O modo consultivo não inicia rotinas.")
        val single = when {
            routine!=null -> null
            device=="celular" && text.startsWith("abra o ") && text!="abra o whatsapp" ->
                namedCall("abrirAplicativo","nome" to text.removePrefix("abra o "))
            text.startsWith("me leve para ") && profile["navegador"]=="waze" && " no " !in text -> personalCall("$text no waze")
            else -> personalCall(input) ?: organization.resolve(input, profile)
        }
        val parts = when {
            routine != null -> routine.commands()
            morning -> listOf("hora","agenda de hoje pela manha","tarefas de hoje","meus lembretes")
            project!=null -> listOf("prepare o computador","aguarde o computador","abra meu projeto $project no vs code","git do projeto $project","tarefas pendentes")
            single != null && !text.startsWith("adicione ") -> listOf(input)
            text == "prepare meu ambiente de desenvolvimento" -> listOf("prepare o computador", "aguarde o computador",
                "abra meu projeto unico no vs code", "abra o site do projeto unico", "tenho alteracoes pendentes")
            text.matches(Regex("abra o [a-z0-9 -]+(?:, [a-z0-9 -]+)+ e [a-z0-9 -]+")) ->
                text.removePrefix("abra o ").split(", ", " e ").map { "abra o $it no pc" }
            else -> splitCommands(text)
        }
        if (parts.size !in 1..18) return reply("Configure entre uma e dezoito ações.")
        val compound = routine != null || parts.size > 1
        val commands = mutableListOf<Pair<String, ToolCall>>()
        if (routine != null && (routine.confirm || core?.level?.value==2)) commands += "Confirmação" to namedCall("confirmarRotina", "nome" to routine.name)
        for (part in parts) {
            val key = normalize(part)
            val call = (if (!compound) single else personalCall(part) ?: organization.resolve(part, profile)) ?: controlCall(key) ?: phone(key)
                ?: when {
                    key in listOf("leia o qr code", "leia o codigo de barras", "leia o codigo qr") ->
                        namedCall("consultarCenaVisual", "pergunta" to key)
                    key == "previsao do tempo" && profile["cidade"] != null ->
                        namedCall("consultarPrevisao", "cidade" to profile.getValue("cidade"))
                    project!=null && key=="git do projeto $project" -> namedCall("pcControlchanges","valor" to project)
                    key == "hora" || key == "me diga a hora" -> namedCall("consultarHora")
                    key == "prepare o computador" -> namedCall("prepararComputador")
                    key == "aguarde o computador" -> namedCall("aguardarComputador")
                    key == "data" -> namedCall("consultarData")
                    key in setOf("me diga a bateria","bateria","me diga a bateria do celular") -> namedCall("consultarBateria")
                    key.startsWith("me leve para a faculdade") || key.startsWith("abra o site ") ||
                        key == "lembre meu retorno" || key == "previsao do tempo" ->
                        namedCall("dadosAusentes")
                    key.matches(Regex("(ligue|desligue) a tomada switch\\.[a-z0-9_]+")) ->
                        namedCall("controlarDispositivo", "id" to key.substringAfterLast(' '),
                            "acao" to if (key.startsWith("ligue")) "ligar" else "desligar")
                    compound && key.matches(Regex("coloque o volume em [0-9]{1,3}%")) ->
                        (local.interpret(key.replaceFirst("coloque","ajuste")) as? LocalCommand.Execute)?.call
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
        val plan = Plan(commands, registry, optional, parallel=morning && routine==null)
        if (compound && !active.compareAndSet(null, plan)) return reply("Já existe uma sequência em execução.")
        try {
            val results = plan.run(executor, confirm, executing, explicit = !compound)
            val advice = if (morning && routine==null && results.any { it.stage==Stage.SUCCESS })
                "\nSugestão para a manhã. Reserve os horários dos compromissos e priorize tarefas com prazo hoje." else ""
            if(compound) core?.trace?.update { it.copy(state="${results.count { s -> s.stage==Stage.SUCCESS }}/${results.size} etapas") }
            return reply(results.joinToString("\n") { step ->
                val prefix = if (compound) "${step.id}. ${step.intent} — " else ""
                prefix + when (step.stage) {
                    Stage.SUCCESS -> step.result!!.message
                    Stage.FAILED -> "Falhou. " + step.result!!.message
                    else -> "Etapa ignorada."
                }
            } + advice)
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

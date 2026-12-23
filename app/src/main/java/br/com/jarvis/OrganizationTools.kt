package br.com.jarvis

import br.com.jarvis.tasks.Entry
import br.com.jarvis.tasks.OrganizationRepository
import br.com.jarvis.tasks.nextMonth
import br.com.jarvis.memory.ProfileRepository
import br.com.jarvis.routines.*
import br.com.jarvis.tool.*
import br.com.jarvis.utility.*
import kotlinx.coroutines.flow.*
import java.time.*
import java.time.format.DateTimeFormatter

internal fun namedCall(name: String, vararg arguments: Pair<String, String>) =
    ToolCall(name, arguments.associate { it.first to ToolValue.Text(it.second) })

internal fun Entry.routine() = Routine(title, triggers.split(';').map(::normalize).filter(String::isNotBlank),
    actions.split(';').map(::normalize).filter(String::isNotBlank), enabled, condition, confirm)

internal class OrganizationTools(val store: OrganizationRepository, val profile: ProfileRepository) {
    private val personality = Personality()
    private val calculation = Utility()
    val secret = MutableStateFlow<String?>(null)
    val editing = MutableStateFlow<String?>(null)
    private var lunchReminder: LocalDateTime? = null

    fun remaining(): String {
        val end=lunchReminder ?: return "Informe a saída e a duração do almoço primeiro."
        val minutes=Duration.between(LocalDateTime.now(),end).toMinutes()
        return if(minutes>0) "Faltam cerca de $minutes minutos para o retorno." else "O prazo de retorno já chegou."
    }

    fun definitions() = listOf(
        ToolDefinition("dadosAusentes", "Dados locais ausentes", localOnly = true, privateTurn = true) {
            ToolResult(ToolStatus.Unavailable, "Verifique a cidade, o destino ou o horário de retorno no perfil.")
        },
        ToolDefinition("definirPerfil", "Alterar preferência pessoal", mapOf(
            "campo" to ToolParameter.Text("Campo", 70), "valor" to ToolParameter.Text("Valor", 500)),
            needsConfirmation = true, localOnly = true, privateTurn = true) {
            val key = it.text("campo")
            val value = it.text("valor")
            validateField(key, value)
            profile.set(key, value)
            ToolResult.success("Preferência atualizada.")
        },
        ToolDefinition("calcularLocal", "Cálculo determinístico", mapOf("pedido" to ToolParameter.Text("Expressão", 400)),
            localOnly = true, privateTurn = true) { call ->
            answer(call.text("pedido"), profile.values.first())?.let { ToolResult.success(it) }
                ?: ToolResult(ToolStatus.InvalidCall, "Confira a expressão. Use uma operação por vez.")
        },
        ToolDefinition("gerarSenha", "Gerar senha para exibir uma vez", localOnly = true, privateTurn = true) {
            secret.value = password()
            ToolResult.success("Senha gerada. Feche a janela após usá-la.")
        },
        ToolDefinition("confirmarRotina", "Iniciar rotina", mapOf("nome" to ToolParameter.Text("Nome", 100)),
            needsConfirmation = true, localOnly = true, privateTurn = true) { ToolResult.success("Rotina autorizada.") },
    ) + listOf("organizar", "alterarOrganizacao", "agendarMensal").map { name ->
        ToolDefinition(name, "Organização local", mapOf("pedido" to ToolParameter.Text("Pedido", 3000)),
            permissions = if (name == "agendarMensal") setOf(ToolPermission.Notifications) else emptySet(),
            needsConfirmation = name != "organizar", localOnly = true, privateTurn = true) {
            perform(it.text("pedido"))
        }
    }

    private val lists = setOf("quais sao minhas tarefas de hoje", "tarefas de hoje", "tarefas de amanha",
        "quais tarefas estao atrasadas", "tarefas pendentes", "minhas tarefas", "leia minha lista de compras",
        "minhas anotacoes", "meus lembretes", "quais rotinas eu tenho", "minhas rotinas")
    private val monthly = Regex("""me lembre de (.+) todo dia (\d{1,2})""")
    private val completed = Regex("""marque (?:a |o )?(.+) como concluid[ao]""")
    private val lunchPattern = Regex("""sai para almocar as (\d{1,2}[h:]\d{2})""")
    private val create = Regex("""crie (?:uma )?rotina chamada (.+?)(?: com (.+))?""")
    private val add = Regex("""adicione (.+) a lista de compras""")
    private val task = Regex("""(?:crie (?:uma )?tarefa|adicione a tarefa) (.+?)(?: para (hoje|amanha))?""")
    private val update = Regex("""altere (?:minha |a )?rotina (?:de )?(.+?)(?: para (.+))?""")
    private val note = Regex("""anote (?:que )?(.+)""")
    private val alias = Regex("""(?:cadastre|salve|defina) (?:o )?(site|destino|apelido de aplicativo) (.+?) (?:como|para) (.+)""")

    fun resolve(input: String, profile: Map<String, String>): ToolCall? {
        val text = normalize(input)
        val raw = input.trim().replace(Regex(" +"), " ").replaceFirst(Regex("(?i)^jarvis,? +"), "").trimEnd('.', '?', '!')
        preference(input)?.let { return namedCall("definirPerfil", "campo" to it.first, "valor" to it.second) }
        alias.matchEntire(text)?.let {
            val key = it.groupValues[1] + " " + it.groupValues[2]
            return namedCall("definirPerfil", "campo" to key, "valor" to raw.substring(it.groups[3]!!.range.first))
        }
        if (text in listOf("gere uma senha segura", "gere uma senha", "gerar senha segura")) return namedCall("gerarSenha")
        if (text.startsWith("abra o site ")) {
            val url = profile["site " + text.removePrefix("abra o site ")] ?: return null
            return namedCall("abrirDestino", "tipo" to "site", "destino" to url)
        }
        if (text.startsWith("abra ")) {
            profile["apelido de aplicativo " + text.drop(5)]?.let { return namedCall("abrirAplicativo", "nome" to it) }
        }
        Regex("me leve (?:para |a )(?:a |o )?(.+)").matchEntire(text)?.let {
            val place = it.groupValues[1]
            val address = profile["destino $place"] ?: profile[when (place) {
                "casa" -> "endereco residencial"
                "trabalho" -> "endereco profissional"
                "faculdade" -> "faculdade"
                else -> ""
            }]
            if (address != null) return namedCall("abrirDestino", "tipo" to "rota", "destino" to address)
        }
        if (text == "lembre meu retorno") {
            val time = lunchReminder?.takeIf { it > LocalDateTime.now() } ?: return null
            return namedCall("criarLembrete", "titulo" to "Retorno do almoço",
                "quando" to time.format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm")))
        }
        val calculationPrefix = Regex("""^(?:explique )?(?:calcule |quanto (?:e|fica) (?:r\$ *)?-?\d|quantos (?:anos tenho|meses se passaram desde|dias faltam para|dias entre)|quant[oa]s [a-z]+ (?:sao|tem em) \d|raiz quadrada |regra de tres |media (?:aritmetica )?de |converta \d|converter \d|sorteie (?:um numero )?(?:de|entre) \d|contagem regressiva para |diferenca entre \d|que horas serao daqui |(?:qual e a )?minha idade$|(?:r\$ *)?-?\d+(?:[.,]\d+)? *(?:[+*/^%-]|vezes |mais |menos |dividido por ))""")
        if (calculationPrefix.containsMatchIn(text)) return namedCall("calcularLocal", "pedido" to text)
        val kind = when {
            monthly.matches(text) -> "agendarMensal"
            completed.matches(text) || create.matches(text) || update.matches(text) -> "alterarOrganizacao"
            text in lists || add.matches(text) || task.matches(text) || note.matches(text) ||
                lunchPattern.matches(text) || text == "cumprimentar" -> "organizar"
            else -> return null
        }
        return namedCall(kind, "pedido" to input.trim().replaceFirst(Regex("(?i)^jarvis,? +"), "").trimEnd('.', '?', '!'))
    }

    fun answer(text: String, profile: Map<String, String>): String? {
        val birth = profile["data de nascimento"]?.let { runCatching { parseDate(it) }.getOrNull() }
        val explain = text.startsWith("explique ") || text.endsWith(" passo a passo")
        val query = text.removePrefix("explique ").removeSuffix(" passo a passo")
        val result = calculation.answer(query, birth)
        if (result != null) {
            if (!explain || result.startsWith("Confira")) return result
            val method = when {
                "desconto" in query -> "Multiplique o preço pela taxa dividida por 100 e subtraia essa parte do preço."
                "acrescimo" in query -> "Divida a taxa por 100, multiplique pelo valor inicial e some a parcela ao total."
                "%" in query -> "Divida a porcentagem por 100 e multiplique pelo valor informado."
                "media" in query -> "Some os valores e divida pelo número de elementos."
                "regra de tres" in query -> "Multiplique o segundo termo pelo terceiro e divida pelo primeiro."
                else -> "Usei a operação local solicitada em “$query”."
            }
            return "$method Resultado: $result."
        }
        if (Regex("""(?:quanto e |quanto fica |calcule )?(?:r\$ *)?-?\d[\d\s,+*/^%.()-]*""").matches(query) &&
            query.any { it in "+*/^%-" }) return "Use uma operação por vez, com vírgula para decimais."
        return personality.respond(text, profile)
    }

    private suspend fun perform(input: String): ToolResult {
        val text = normalize(input)
        val items = store.items.first()
        val now = LocalDateTime.now()
        val today = now.toLocalDate().toString()
        fun fail(message: String) = ToolResult(ToolStatus.InvalidCall, message)
        fun ok(message: String) = ToolResult.success(message)
        suspend fun insert(item: Entry): ToolResult {
            if (items.any { !it.done && it.kind == item.kind && normalize(it.title) == normalize(item.title) })
                return fail("Já existe um item com esse nome.")
            store.save(item)
            return ok("Salvei ${item.title}." + if (item.remind) " Lembrete mensal às 09h, sujeito a atrasos do Android." else "")
        }
        if (text == "cumprimentar") return ok(requireNotNull(answer(text, profile.values.first())))
        lunchPattern.matchEntire(text)?.let { match ->
            val prefs = profile.values.first()
            val duration = prefs["horario de almoco"] ?: return fail("Cadastre a duração do almoço no perfil.")
            val start = match.groupValues[1]
            val time = lunch(start, duration)
            val returnAt = now.toLocalDate().atTime(clockTime(start)).plusMinutes(requireNotNull(minutes(duration)).toLong())
            lunchReminder = returnAt
            val name = prefs["tratamento"] ?: "Senhor"
            return ok("$name, você deve retornar às ${time.toString().replace(':','h')}." +
                if (returnAt > now) " Para criar um lembrete, diga “lembre meu retorno”." else "")
        }
        if (text in lists) {
            val selected = items.filter { item ->
                when {
                    "rotinas" in text -> item.kind == "rotina"
                    item.done -> false
                    "compras" in text -> item.kind == "compra"
                    "anotacoes" in text -> item.kind == "nota"
                    "lembretes" in text -> item.remind
                    item.kind != "tarefa" -> false
                    "atrasadas" in text -> item.due.isNotBlank() && LocalDateTime.parse(item.due) < now
                    "hoje" in text -> item.due.startsWith(today)
                    "amanha" in text -> item.due.startsWith(now.plusDays(1).toLocalDate().toString())
                    else -> true
                }
            }
            val sorted=if(text.startsWith("tarefas")) selected.sortedWith(compareByDescending<Entry> { it.priority }
                .thenBy { it.due.ifEmpty { "9999" } }) else selected
            return ok(sorted.take(30).joinToString("\n") {
                (if(text.startsWith("tarefas")) "P${it.priority} · " else "") + it.title + " " + it.due }.ifBlank { "Lista vazia." })
        }
        completed.matchEntire(text)?.let { match ->
            val item = items.singleOrNull { it.kind in setOf("tarefa", "compra") && !it.done &&
                normalize(it.title) == match.groupValues[1] } ?: return fail("Indique um único item pendente.")
            store.save(item.complete(now), item)
            return ok("Concluído. " + item.title)
        }
        create.matchEntire(text)?.let {
            val name = it.groupValues[1]
            val actions = it.groupValues[2].ifBlank { templates[name].orEmpty() }
            return insert(Entry(kind = "rotina", title = name, actions = actions, triggers = if(name=="modo gamer") name else "", enabled = actions.isNotBlank()))
        }
        update.matchEntire(text)?.let { match ->
            val routine = items.singleOrNull { it.kind == "rotina" && normalize(it.title) == match.groupValues[1] }
                ?: return fail("Rotina não encontrada.")
            val actions = match.groupValues[2]
            if (actions.isBlank()) {
                editing.value = routine.id
                return ok("Abra Mais, Organização para editar a rotina selecionada.")
            }
            store.save(routine.copy(actions = actions, enabled = true), routine)
            return ok("Rotina atualizada.")
        }
        monthly.matchEntire(text)?.let {
            val day = it.groupValues[2].toInt()
            if (day !in 1..31) return fail("Informe um dia de 1 a 31.")
            return insert(Entry(kind = "tarefa", title = it.groupValues[1], monthly = day,
                due = nextMonth(day, now).toString(), remind = true))
        }
        note.matchEntire(text)?.let { return insert(Entry(kind = "nota", title = input.drop(it.groups[1]!!.range.first))) }
        task.matchEntire(text)?.let {
            val due = when (it.groupValues[2]) {
                "hoje" -> today + "T23:59"
                "amanha" -> now.plusDays(1).toLocalDate().toString() + "T23:59"
                else -> ""
            }
            return insert(Entry(kind = "tarefa", title = it.groupValues[1], due = due))
        }
        add.matchEntire(text)?.let { return insert(Entry(kind = "compra", title = it.groupValues[1])) }
        return fail("Não reconheci o pedido.")
    }
}

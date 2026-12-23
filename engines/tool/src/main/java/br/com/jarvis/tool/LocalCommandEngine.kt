package br.com.jarvis.tool

import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

fun isHomeNavigationCommand(input: String): Boolean =
    normalizeCommand(input).replaceFirst(Regex("^jarvis[,!:.]?\\s+"), "")
        .trimEnd('.', '?', '!').replace(Regex("[\"“”]"), "") in homeNavigationCommands

private val homeNavigationCommands = setOf(
    "me leve para casa", "me levar para casa", "me leve pra casa", "me levar pra casa",
    "ir para casa", "ir pra casa", "navegar para casa", "navegue para casa",
    "tracar rota para casa", "trace uma rota para casa",
)

sealed interface LocalCommand {
    data class Execute(val call: ToolCall) : LocalCommand
    data class Clarify(val message: String, val privateTurn: Boolean = false) : LocalCommand
    data object Unknown : LocalCommand
}

class LocalCommandEngine(private val visualActive: () -> Boolean = { false }, private val elapsedNanos: () -> Long = System::nanoTime) {
    private val waitingForContact = AtomicLong(Long.MIN_VALUE)

    fun clearReferences() { waitingForContact.set(Long.MIN_VALUE) }
    fun interpret(input: String): LocalCommand {
        val text = normalizeCommand(input).replaceFirst(Regex("^jarvis(?:[,!:.]+\\s*|\\s+|$)"), "")
            .trimEnd('.', '?', '!').replace(Regex("(?:,? por favor)$"), "")
            .replaceFirst(Regex("^(?:por favor,? |pode |voce pode )"), "").trim()
        fun visual(question: String): LocalCommand =
            if (question.length !in 1..480) clarify("Faça uma pergunta visual mais curta.", privateTurn = true)
            else call("consultarCenaVisual", "pergunta" to ToolValue.Text(question))
        if (input.startsWith("Pergunta visual: ")) return visual(input.removePrefix("Pergunta visual: ").trim())
        val now = elapsedNanos()
        val askedAt = waitingForContact.getAndSet(Long.MIN_VALUE)
        if (text.isBlank()) return clarify("Diga o que deseja fazer, senhor.")
        homeAddress.matchEntire(input.trim())?.groupValues?.get(1)?.trim()?.let { address ->
            if (address.length !in 5..240) return clarify("Informe o endereço completo da sua casa.", privateTurn = true)
            return call("salvarMemoria", "chave" to ToolValue.Text("casa"), "valor" to ToolValue.Text(address))
        }
        if (text.startsWith("nao ") || text.contains(" ou ")) {
            return clarify("Diga uma única ação que deseja executar.", privateTurn = true)
        }
        fun captured(pattern: String) = Regex(pattern).matchEntire(text)?.groupValues?.get(1)
        if (!text.startsWith("nao ") && Regex("\\b(?:e (?:ligue|liga|desligue|desliga|abra|abre|configure|ative|desative|ajuste)|depois)\\b")
                .containsMatchIn(text)) return clarify("Peça uma ação de cada vez, senhor.")
        when (text) {
            "ativar modo maquina de combate", "ative o modo maquina de combate" -> return call("modoScannerAmbiental")
            "voltar ao modo normal", "volte ao modo normal" -> return call("modoVisaoNormal")
            "iniciar varredura", "inicie a varredura" -> return call("iniciarVarredura")
            "parar varredura", "pare a varredura" -> return call("pararAnaliseAmbiente")
            "quantas pessoas estao aqui" -> return call("contarPessoasVisiveis")
            "identifique os objetos presentes" -> return call("consultarObjetosVisiveis")
            "abra sua visao", "abra a visao", "ative o scanner", "abra a camera inteligente" -> return call("abrirScannerVisual")
            "desative a visao", "feche o scanner" -> return call("fecharScannerVisual")
            "alterne a camera", "troque a camera" -> return call("alternarCamera")
            "ative a lanterna da camera" -> return call("ativarLanternaCamera")
            "quais objetos estao visiveis", "o que voce ve" -> return call("consultarObjetosVisiveis")
            "conte os objetos", "quantos objetos voce ve" -> return call("contarObjetos")
            "analise o ambiente" -> return call("iniciarAnaliseAmbiente")
            "pare a analise do ambiente" -> return call("pararAnaliseAmbiente")
        }
        captured("(?:procure|localize|encontre) (?:um |uma |o |a )?([a-z -]{2,40}?) (?:na imagem|na camera|na visao)")?.let {
            return call("buscarObjetoVisual", "objeto" to ToolValue.Text(it))
        }
        if (visualActive() && Regex("^(?:encontre|localize|procure|onde esta|onde fica|quantos|quantas|identifique|qual e essa|qual e esse|leia|ler|transcreva|traduza|descreva|o que esta escrito|cancelar busca|cancele a busca)\\b").containsMatchIn(text)) {
            return visual(text)
        }
        val pc = "computador" to ToolValue.Text("unico")
        when (text) {
            "meu computador ja ligou", "meu computador esta ligado" -> return call("consultarEstadoComputador", pc)
            "quanto de memoria ram meu computador esta usando" -> return call("consultarUsoRAM", pc)
            "meu computador esta muito quente" -> return call("consultarTemperaturaPC", pc)
            "quero acessar meu computador" -> return call("abrirAcessoRemoto", pc)
            "desligue meu computador", "desligue o computador" -> return call("desligarComputador", pc)
            "reinicie meu computador" -> return call("reiniciarComputador", pc)
            "bloqueie meu computador" -> return call("bloquearComputador", pc)
            "ligue meu computador", "ligue o computador" -> return call("ligarComputador")
        }
        captured("(?:abra|abrir|abre) (?:o )?(.+) no (?:meu )?(?:pc|computador)")?.let {
            val app = when (it) {
                "vs code", "vscode", "visual studio code" -> "vscode"
                "bloco de notas", "notepad" -> "notepad"
                else -> return clarify("Consulte a lista de aplicativos autorizados do computador.")
            }
            return call("abrirAplicativoPC", pc, "aplicativo" to ToolValue.Text(app))
        }
        if (text in setOf("ligue", "ligar", "ligue para", "liga pra", "ligar para")) {
            waitingForContact.set(now)
            return clarify("Para quem devo ligar? Diga «para» e o nome do contato.", privateTurn = true)
        }
        if (askedAt != Long.MIN_VALUE && now - askedAt in 0..30_000_000_000L) {
            captured("(?:para|pra) (.+)")?.let {
                if (personPattern.matches(it)) return call("discarContato", "nome" to ToolValue.Text(it))
            }
        }
        if (isHomeNavigationCommand(text)) return call("irParaCasa")
        when (text) {
            "ligar lanterna", "ligar a lanterna", "ligue a lanterna", "liga a lanterna", "ative a lanterna", "ativar a lanterna",
            "acenda a lanterna", "ligue lanterna" -> return call("ligarLanterna")
            "desligar lanterna", "desligar a lanterna", "desligue a lanterna", "desliga a lanterna", "apague a lanterna",
            "desative a lanterna", "desligue lanterna", "apagar a lanterna" -> return call("desligarLanterna")
            "a lanterna esta ligada", "a lanterna esta desligada", "estado da lanterna", "consultar lanterna" ->
                return call("estadoLanterna")
            "abra o discador", "abrir discador", "abre o discador", "abra o telefone" -> return call("abrirDiscador")
            "abra a camera", "abre a camera", "abrir camera", "abrir a camera" -> return call("abrirCamera")
            "modo silencioso", "ativar modo silencioso", "ative o modo silencioso", "coloque no modo silencioso" ->
                return call("ativarSilencioso")
            "verificar atualizacoes", "verifique atualizacoes", "verifique as atualizacoes do jarvis",
            "verificar atualizacoes do jarvis", "tem atualizacao do jarvis" -> return call("verificarAtualizacoes")
            "bateria", "consultar bateria", "consulte a bateria", "como esta a bateria", "quanto de bateria resta", "qual o nivel da bateria" ->
                return call("consultarBateria")
            "armazenamento", "consultar armazenamento", "consulte o armazenamento", "quanto espaco livre", "quanto espaco livre tenho" ->
                return call("consultarArmazenamento")
            "que horas sao", "qual a hora", "consultar hora" -> return call("consultarHora")
            "qual a data", "que dia e hoje", "consultar data" -> return call("consultarData")
        }
        captured("(?:faca|inicie) (?:uma )?ligacao direta (?:para|pra) (.+)")?.let {
            if (personPattern.matches(it)) return call("ligacaoDiretaContato", "nome" to ToolValue.Text(it))
            return clarify("Informe o nome exato de um contato salvo no aparelho.", privateTurn = true)
        }
        captured("(?:ligue|liga|ligar|telefone) (?:para|pra) (.+)")?.let {
            if (personPattern.matches(it)) return call("discarContato", "nome" to ToolValue.Text(it))
            return clarify("Informe o nome exato de um contato salvo no aparelho.", privateTurn = true)
        }
        captured("(?:consulte|consultar|procure|encontre) (?:o contato|na agenda) (.+)")?.let {
            if (personPattern.matches(it)) return call("consultarContato", "nome" to ToolValue.Text(it))
            return clarify("Informe um nome de contato válido.", privateTurn = true)
        }
        Regex("(?:defina|salve|cadastre) (?:o )?apelido (.+?) para (.+)").matchEntire(text)?.let {
            val (alias, name) = it.destructured
            if (personPattern.matches(alias) && personPattern.matches(name)) {
                return call("salvarApelidoContato", "apelido" to ToolValue.Text(alias), "nome" to ToolValue.Text(name))
            }
            return clarify("Informe um apelido e um nome de contato válidos.", privateTurn = true)
        }
        captured("(?:remova|apague) (?:o )?apelido (.+)")?.let {
            if (personPattern.matches(it)) return call("removerApelidoContato", "apelido" to ToolValue.Text(it))
            return clarify("Informe um apelido válido.", privateTurn = true)
        }
        captured("(?:abra|abrir|abre) (?:as )?configuracoes (?:de |do |da )?(.+)")?.let {
            val destination = settings[it]
                ?: return clarify("Escolha Wi-Fi, Bluetooth, tela, som, bateria ou aplicativos.")
            return call("abrirConfiguracao", "tela" to ToolValue.Text(destination))
        }
        captured("(?:abra|abrir|abre) (?:o aplicativo |o app |o |a )?(.+)")?.let {
            if (it in setOf("configuracoes", "as configuracoes", "aplicativo", "app")) {
                return clarify("Qual aplicativo ou configuração devo abrir?")
            }
            if (it.length <= 80) return call("abrirAplicativo", "nome" to ToolValue.Text(it))
            return clarify("Informe apenas o nome do aplicativo.")
        }
        Regex("(?:ajuste|ajustar|coloque|defina|mude) (?:o )?volume (?:para |em )?(\\d{1,3})\\s*(?:%|por cento)?")
            .matchEntire(text)?.let {
                val value = it.groupValues[1].toInt()
                if (value in 0..100) return call("ajustarVolume", "percentual" to ToolValue.Integer(value))
                return clarify("Escolha um volume de zero a cem por cento.")
            }
        Regex("(?:crie|configure|defina|programe|coloque) (?:um )?(?:alarme|despertador) (?:para |as )?(?:as )?(\\d{1,2})(?:(?::|h| e )(\\d{2}))?(?: horas?)?")
            .matchEntire(text)?.let {
                val hour = it.groupValues[1].toInt()
                val minute = it.groupValues[2].toIntOrNull() ?: 0
                if (hour in 0..23 && minute in 0..59) return call("configurarAlarme",
                    "hora" to ToolValue.Integer(hour), "minuto" to ToolValue.Integer(minute))
                return clarify("Informe um horário entre 00:00 e 23:59.")
            }
        Regex("(?:crie|configure|defina|inicie|coloque) (?:um )?(?:timer|temporizador) (?:de |para )?(\\d{1,5}) (segundos?|minutos?|horas?)")
            .matchEntire(text)?.let {
                val scale = when (it.groupValues[2].first()) { 'h' -> 3600; 'm' -> 60; else -> 1 }
                val seconds = it.groupValues[1].toInt() * scale
                if (seconds in 1..86400) return call("configurarTemporizador", "segundos" to ToolValue.Integer(seconds))
                return clarify("Informe uma duração entre um segundo e 24 horas.")
            }
        return when {
            Regex("\\b(ligue|ligar|ligacao|contato|apelido|telefone)\\b").containsMatchIn(text) &&
                !text.contains("computador") -> clarify("Para ligar, diga o nome do contato. Para buscar, diga «consulte o contato» e o nome.", privateTurn = true)
            Regex("\\b(lanterna|volume|alarme|despertador|timer|temporizador)\\b").containsMatchIn(text) ->
                clarify("Informe a ação e, se necessário, o horário, a duração ou a intensidade.")
            else -> LocalCommand.Unknown
        }
    }

    private fun clarify(message: String, privateTurn: Boolean = false): LocalCommand =
        LocalCommand.Clarify(message, privateTurn)

    internal fun visualFallback(message: String): LocalCommand =
        if (visualActive()) interpret("Pergunta visual: " + message.trim()) else LocalCommand.Unknown

    private fun call(name: String, vararg arguments: Pair<String, ToolValue>) =
        LocalCommand.Execute(ToolCall(name, mapOf(*arguments)))

    private companion object {
        val homeAddress = Regex("(?:jarvis[,!:]? +)?(?:salve|cadastre|defina) (?:o )?endere[cç]o (?:da minha casa|de casa) (?:como|para) (.+)", RegexOption.IGNORE_CASE)
        val personPattern = Regex("[a-z0-9][a-z0-9 .'-]{0,79}")
        val settings = mapOf(
            "wi-fi" to "wifi", "wifi" to "wifi", "bluetooth" to "bluetooth", "tela" to "tela",
            "som" to "som", "bateria" to "bateria", "aplicativos" to "aplicativos",
        )
    }
}

internal fun normalizeCommand(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.ROOT).trim().replace(Regex("\\s+"), " ")

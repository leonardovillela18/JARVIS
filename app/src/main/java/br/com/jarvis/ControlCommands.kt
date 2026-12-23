package br.com.jarvis

import br.com.jarvis.desktop.DesktopGateway
import br.com.jarvis.desktop.desktopAction
import br.com.jarvis.tool.*

private val queries = "overview gpu network disks topcpu topram topdisk hung catalog running usage audio media outputs mic folders list search today biggest info preview projects branch changes commit".split(" ")
private val effects = "launch minimize maximize restore focus close force volume gamervolume louder quieter mute unmute micoff micon pause play next previous mkdir rename copy move trash organize view sleep hibernate schedule abort editor folder repo build test game endgame".split(" ")

internal fun desktopControlTools(gateway: DesktopGateway) = (queries + effects).map { verb ->
    suspend fun execute(id: String, argument: String): ToolResult {
        val reply = gateway.request(id, desktopAction(verb, argument))
        return if (reply.ok) ToolResult.success(reply.message, true) else ToolResult(ToolStatus.Unavailable, reply.message)
    }
    val sensitive = verb in effects
    ToolDefinition("pcControl$verb", "Desktop Control • $verb",
        mapOf("valor" to ToolParameter.Text("Parâmetro do catálogo", 240)),
        localOnly = true, privateTurn = true, timeoutMillis = 45000,
        prepare = if (!sensitive) null else { call ->
            val pc = gateway.targets().singleOrNull()
            val arg = call.text("valor").removeDefault()
            if (pc == null) ToolPreparation.Rejected(ToolResult(ToolStatus.Unavailable, "Escolha um PC em Computadores."))
            else ToolPreparation.Ready("Autorizar ${controlLabel(verb)} $arg em ${pc.name} (${pc.id})?") { execute(pc.id, arg) }
        }
    ) { call ->
        check(!sensitive)
        val pc = gateway.targets().singleOrNull()
        if (pc == null) ToolResult(ToolStatus.Unavailable, "Escolha um PC em Computadores.")
        else execute(pc.id, call.text("valor").removeDefault())
    }
}

private fun String.removeDefault() = if (this == "∅") "" else this
private fun controlLabel(verb: String) = when (verb) {
    "force" -> "encerramento forçado com risco de perda de dados"
    "micon" -> "reativação do microfone"
    "trash" -> "envio à lixeira"
    "schedule" -> "desligamento em minutos"
    "game" -> "abertura do jogo"
    "gamervolume", "volume" -> "ajuste do volume"
    "sleep" -> "suspensão"
    "hibernate" -> "hibernação"
    "launch" -> "abertura de aplicativo"
    "close" -> "fechamento normal"
    "organize" -> "organização de arquivos após prévia no Windows"
    "minimize" -> "minimização da janela"
    "maximize" -> "maximização da janela"
    "restore" -> "restauração da janela"
    "focus" -> "janela em primeiro plano"
    "editor" -> "abertura do projeto no editor"
    "folder" -> "abertura do diretório do projeto"
    "repo" -> "abertura do site do projeto"
    "build", "test" -> "execução da tarefa local $verb"
    "mkdir" -> "criação da pasta"
    "rename" -> "renomeação do arquivo"
    "copy" -> "cópia do arquivo"
    "move" -> "movimentação do arquivo"
    "view" -> "abertura do arquivo"
    "abort" -> "cancelamento do desligamento"
    "endgame" -> "restauração do volume anterior"
    "pause" -> "pausa de mídia"
    "play" -> "reprodução de mídia"
    "next" -> "próxima faixa"
    "previous" -> "faixa anterior"
    "mute" -> "silenciamento do computador"
    "micoff" -> "silenciamento do microfone"
    "unmute" -> "restauração do áudio"
    "louder" -> "aumento de volume"
    "quieter" -> "redução de volume"
    else -> error("Ação desconhecida")
}

private val phrases = mapOf(
    "como esta meu computador" to "overview", "como esta o desempenho do computador" to "overview",
    "desempenho do pc" to "overview", "minha placa de video esta quente" to "gpu",
    "quanto espaco tenho no ssd" to "disks", "rede do pc" to "network",
    "qual programa esta consumindo mais memoria" to "topram", "por que meu computador esta lento" to "topcpu",
    "existe algum aplicativo travado" to "hung", "quais aplicativos estao abertos" to "running",
    "liste os aplicativos do pc" to "catalog", "pause a musica do computador" to "pause",
    "retome a musica do computador" to "play", "proxima musica do pc" to "next", "musica anterior do pc" to "previous",
    "qual musica esta tocando" to "media",
    "silencie meu microfone" to "micoff", "reative meu microfone" to "micon", "volume do pc" to "audio",
    "silencie o pc" to "mute", "restaure o audio do pc" to "unmute", "cancele o desligamento" to "abort",
    "coloque o computador em suspensao" to "sleep", "hiberne o computador" to "hibernate",
    "encerre o modo gamer" to "endgame", "liste as pastas do pc" to "folders", "liste os projetos" to "projects",
)
internal fun controlCall(text: String): ToolCall? {
    fun action(verb: String, arg: String = "∅") = namedCall("pcControl$verb", "valor" to arg)
    fun panel(verb: String, arg: String = "1") = namedCall("painelPC", "acao" to verb, "valor" to arg)
    when (text) {
        "mostre a tela do meu computador", "tire um print do monitor principal", "analise esse erro que esta aparecendo na tela" -> return panel("capture")
        "mostre meu segundo monitor" -> return panel("capture", "2")
        "traga o texto que selecionei no computador" -> return panel("gettext")
        "envie essa foto para meu computador", "envie esse pdf para a pasta documentos" -> return panel("upload")
        "traga meu curriculo para o celular" -> return panel("download")
    }
    when (text) {
        "quanto de memoria ram estou usando" -> return namedCall("consultarUsoRAM", "computador" to "unico")
        "qual e a temperatura do processador" -> return namedCall("consultarTemperaturaPC", "computador" to "unico")
        "meu computador esta ligado ha quanto tempo" -> return namedCall("consultarTempoAtividade", "computador" to "unico")
        "aumente o volume do pc" -> return action("louder")
        "diminua o volume do pc" -> return action("quieter")
        "liste as saidas de audio do pc" -> return action("outputs")
        "envie esse texto para o computador", "copie esse link para o pc" -> return panel("sendtext")
    }
    phrases[text]?.let { return action(it) }
    when (text) {
        "em qual branch estou trabalhando" -> return action("branch", "unico")
        "tenho alteracoes pendentes" -> return action("changes", "unico")
        "qual foi meu ultimo commit" -> return action("commit", "unico")
        "encontre os arquivos pdf baixados hoje" -> return action("today", "downloads>.pdf")
        "qual e o maior arquivo da pasta de videos" -> return action("biggest", "videos")
    }
    fun find(pattern: String) = Regex(pattern).matchEntire(text)?.groupValues?.get(1)
    find("execute o build do projeto (.+)")?.let { return action("build", it) }
    find("execute os testes do projeto (.+)")?.let { return action("test", it) }
    find("abra a pasta do projeto (.+)")?.let { return action("folder", it) }
    find("mostre a previa da pasta (.+)")?.let { return action("preview", it) }
    find("liste os arquivos de (.+)")?.let { return action("list", it) }
    find("desligue (?:meu |o )?computador daqui a ([0-9]+) minutos?")?.let { return action("schedule", it) }
    find("(?:coloque|ajuste) o volume do pc (?:em|para) ([0-9]+)%?")?.let { return action("volume", it) }
    find("volume gamer ([0-9]+)%?")?.let { return action("gamervolume", it) }
    find("(?:vamos jogar|prepare o computador para jogar) (.+)")?.let { return action("game", it) }
    find("abra (?:meu |o )?projeto (.+) no vs code")?.let { return action("editor", it) }
    find("abra o site do projeto (.+)")?.let { return action("repo", it) }
    find("quanto o (.+) esta utilizando de ram")?.let { return action("usage", it) }
    find("organize (?:minha |a )?pasta (.+)")?.let { return action("organize", it) }
    find("crie uma pasta chamada (.+)")?.let { return action("mkdir", "downloads/$it") }
    find("procure (?:meu |minha )?(.+) no computador")?.let { return action("search", "documentos>$it") }
    val match = Regex("(abra|feche|minimize|maximize|restaure|foque|force o fechamento de) (?:o |a )?([a-z0-9 _-]+?)( no computador| no pc| no meu computador| no meu pc)?").matchEntire(text) ?: return null
    val (operation, name, where) = match.destructured
    if (operation == "abra" && (name in listOf("vs code","vscode","visual studio code","notepad","bloco de notas") ||
            where.isEmpty() && name !in listOf("discord","steam","epic games","riot client"))) return null
    return action(when (operation) {
        "abra" -> "launch"
        "feche" -> "close"
        "minimize" -> "minimize"
        "maximize" -> "maximize"
        "restaure" -> "restore"
        "foque" -> "focus"
        else -> "force"
    }, name)
}

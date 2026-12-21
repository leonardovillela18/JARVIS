package br.com.jarvis.tool

internal class RequestRouter(private val native: LocalCommandEngine?) {
    fun route(message: String): LocalCommand {
        val local = native?.interpret(message)
        if (local != null && local != LocalCommand.Unknown) return local
        val text = normalizeCommand(message).replaceFirst(Regex("^jarvis[,!: ]+"), "").trimEnd('?', '.', '!')
        if (text.startsWith("nao ") || text.contains(" ou ")) return LocalCommand.Unknown
        if (exchange.matches(text)) {
            val tool = if (text.contains("euro")) "consultarEuro" else "consultarDolar"
            return LocalCommand.Execute(ToolCall(tool, emptyMap()))
        }
        for ((pattern, name, arg) in routes) {
            val value = pattern.matchEntire(text)?.groupValues?.get(1)?.trim() ?: continue
            val originalArgument = message.trim().trimEnd('?', '.', '!').split(Regex("\\s+"))
                .takeLast(value.count { it == ' ' } + 1).joinToString(" ")
            return LocalCommand.Execute(ToolCall(name, mapOf(arg to ToolValue.Text(originalArgument))))
        }
        return native?.visualFallback(message) ?: LocalCommand.Unknown
    }

    private companion object {
        val exchange = Regex("(?:qual (?:e |esta )?a |me diga a |(?:consulte|consultar) (?:a )?)?(?:cotacao (?:do |de )?|quanto (?:esta|ta|custa|vale) (?:o )?)(?:dolar|euro)(?: hoje| agora| em reais)?")
        val routes = listOf(
            Triple(Regex("(?:qual (?:e )?a )?(?:previsao do tempo|como vai estar o tempo) (?:em|para) (.+)"), "consultarPrevisao", "cidade"),
            Triple(Regex("(?:tempo|clima) em (.+)"), "consultarClima", "cidade"),
            Triple(Regex("(?:qual a |consulte a )?cotacao (?:do |da |de )?(bitcoin|ethereum|solana|btc|eth|sol)"), "consultarCripto", "ativo"),
            Triple(Regex("(?:pesquise|pesquisar|busque) (?:na internet )?(?:sobre )?(.+)"), "pesquisarInternet", "consulta"),
            Triple(Regex("(?:consulte|leia) (?:a pagina )?(https://.+)"), "consultarPagina", "url"),
            Triple(Regex("(?:consulte|consultar) a memoria (.+)"), "consultarMemoria", "chave"),
        )
    }
}

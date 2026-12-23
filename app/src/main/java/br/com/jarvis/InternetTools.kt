package br.com.jarvis

import br.com.jarvis.internet.InternetConfig
import br.com.jarvis.internet.InternetEngine
import br.com.jarvis.internet.InternetException
import br.com.jarvis.internet.InternetFailure
import br.com.jarvis.internet.InternetResult
import br.com.jarvis.tool.ToolDefinition
import br.com.jarvis.tool.ToolParameter
import br.com.jarvis.tool.ToolResult
import br.com.jarvis.tool.ToolSource
import br.com.jarvis.tool.ToolStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class InternetSession(private val allowed: () -> Boolean = { true }) {
    private val lock = Any()
    private var engine: InternetEngine? = null
    private val activeCalls = mutableSetOf<Job>()
    private val mutableEnabled = MutableStateFlow(false)
    val enabled = mutableEnabled.asStateFlow()

    fun configure(config: InternetConfig) {
        val next = InternetEngine(config)
        synchronized(lock) {
            cancelPending()
            engine = next
            mutableEnabled.value = true
        }
    }

    fun disable() {
        synchronized(lock) {
            engine = null
            cancelPending()
            mutableEnabled.value = false
        }
    }

    fun cancelPending() = synchronized(lock) {
        activeCalls.toList().forEach { it.cancel() }
    }

    internal suspend fun run(call: suspend InternetEngine.() -> InternetResult): ToolResult = supervisorScope {
        if (!allowed()) return@supervisorScope ToolResult(ToolStatus.PermissionDenied,"Consulta bloqueada pelo modo local.")
        val request = synchronized(lock) {
            val active = engine ?: return@supervisorScope ToolResult(
                ToolStatus.Unavailable, "Autorize fontes em Configurações → Internet.",
            )
            async(Dispatchers.Default, start = CoroutineStart.LAZY) { active.call() }
                .also(activeCalls::add)
        }
        try {
            val result = request.await()
            ToolResult(ToolStatus.Success, result.summary,
                sources = result.sources.map { ToolSource(it.title, it.url) }, externalData = result.fields, cached = result.cached)
        } catch (error: CancellationException) {
            ensureActive()
            ToolResult(ToolStatus.Declined, "A consulta externa foi cancelada.")
        } catch (error: InternetException) {
            val status = if (error.reason == InternetFailure.Timeout) ToolStatus.Timeout else ToolStatus.Unavailable
            ToolResult(status, error.reason.portuguese(error.status))
        } finally {
            synchronized(lock) { activeCalls.remove(request) }
        }
    }
}

internal fun ToolResult.forecastFor(day: String, today: java.time.LocalDate = java.time.LocalDate.now()): String {
    if (status!=ToolStatus.Success || day.isBlank()) return message
    val date=br.com.jarvis.communication.relative(day,today).toString()
    val days=externalData["dias"] as? List<*>
    val row=days?.filterIsInstance<Map<*,*>>()?.singleOrNull { it["data_local"]==date }
        ?: return "A previsão disponível não cobre $date."
    return "Previsão Open-Meteo para ${externalData["local"]} em $date. " +
        "${row["minima_C"]} a ${row["maxima_C"]} °C, chance de chuva de ${row["chuva_pct"]}%."
}

internal class InternetTools(private val session: InternetSession) {
    fun definitions() = listOf(
        tool("consultarPagina", "Lê uma página de um domínio autorizado", "url", ToolParameter.Text("URL HTTPS sem consulta", 500)) { page(it) },
        tool("pesquisarInternet", "Pesquisa pela instância SearXNG configurada", "consulta", ToolParameter.Text("Texto da pesquisa", 200)) { search(it) },
        tool("consultarClima", "Consulta condições meteorológicas atuais no Brasil", "cidade", ToolParameter.Text("Cidade ou cidade, estado por extenso", 100)) { weather(it) },
        tool("consultarPrevisao", "Consulta previsão para três dias no Brasil", "cidade", ToolParameter.Text("Cidade ou cidade, estado por extenso", 100)) { weather(it, forecast = true) },
        tool("consultarCripto", "Consulta Bitcoin, Ethereum ou Solana em dólares", "ativo", ToolParameter.Text("BTC, ETH ou SOL", 16)) { crypto(it) },
        tool("consultarApi", "Lê o JSON de uma API pública cadastrada", "alias", ToolParameter.Text("Alias configurado", 32)) { api(it) },
        market("consultarDolar", "Consulta a taxa de referência do dólar americano em reais", dollar = true),
        market("consultarEuro", "Consulta a taxa de referência do euro em reais", dollar = false),
    )

    private fun tool(
        name: String, description: String, arg: String, parameter: ToolParameter.Text,
        action: suspend InternetEngine.(String) -> InternetResult,
    ) = ToolDefinition(name, description, mapOf(arg to parameter), needsConfirmation = true, timeoutMillis = 20_000,
        cloudAllowed = name != "consultarApi") { call ->
        session.run { action(call.text(arg).trim()) }
    }

    private fun market(name: String, description: String, dollar: Boolean) =
        ToolDefinition(name, description, needsConfirmation = true, timeoutMillis = 20_000, cloudAllowed = true) {
            session.run { exchangeRate(dollar) }
        }
}

private fun InternetFailure.portuguese(status: Int?): String = when (this) {
    InternetFailure.Configuration -> "A configuração das fontes é inválida."
    InternetFailure.NotAuthorized -> "Esta fonte não está autorizada nas configurações."
    InternetFailure.BlockedAddress -> "O endereço não atende à política de destinos HTTPS públicos."
    InternetFailure.Timeout -> "A consulta externa excedeu o tempo limite."
    InternetFailure.Connection -> "A consulta externa falhou por erro de conexão, DNS ou TLS."
    InternetFailure.RateLimited -> "O limite de consultas foi atingido. Aguarde antes de tentar novamente."
    InternetFailure.Redirect -> "O servidor respondeu com redirecionamento. Autorize e consulte a URL final diretamente."
    InternetFailure.Response -> "O servidor retornou erro HTTP $status."
    InternetFailure.InvalidData -> "A fonte devolveu dados inválidos, muito grandes ou em formato incompatível."
    InternetFailure.NotFound -> "A fonte não encontrou resultados utilizáveis."
    InternetFailure.AmbiguousLocation -> "Há várias localidades com esse nome. Informe cidade e estado por extenso."
}

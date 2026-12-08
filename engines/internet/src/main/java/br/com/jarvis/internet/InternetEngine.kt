package br.com.jarvis.internet

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import okhttp3.HttpUrl
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class InternetEngine internal constructor(
    private val config: InternetConfig,
    private val transport: InternetTransport,
    private val millis: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    constructor(config: InternetConfig) : this(config, PublicHttpsTransport())

    private val cache = LinkedHashMap<HttpUrl, Cached>(16, 0.75f, true)
    private val requests = ArrayDeque<Long>()

    suspend fun page(address: String): InternetResult {
        val url = InternetPolicy.url(address)
        if (url.host !in config.hosts) throw InternetException(InternetFailure.NotAuthorized)
        val item = fetch(url, 300_000)
        val response = item.response
        val title: String
        val text: String
        when (response.mime) {
            "text/plain" -> {
                title = url.host
                text = response.body
            }
            "text/html" -> {
                val doc = Jsoup.parse(response.body)
                title = doc.title().ifBlank { url.host }
                doc.select("script,style,iframe,noscript,form,nav,footer,header,template,[hidden]").remove()
                text = (doc.selectFirst("main,article") ?: doc.body()).text()
            }
            else -> throw InternetException(InternetFailure.InvalidData)
        }
        val excerpt = text.clean(900).takeIf(String::isNotBlank)
            ?: throw InternetException(InternetFailure.InvalidData)
        return InternetResult("Trecho da página consultada: $excerpt", listOf(InternetSource(title.clean(100), url.toString())),
            mapOf("trecho" to excerpt), item.cached)
    }

    suspend fun search(query: String): InternetResult {
        val origin = config.search ?: throw InternetException(InternetFailure.NotAuthorized)
        val url = origin.newBuilder().addPathSegment("search").addQueryParameter("q", query)
            .addQueryParameter("format", "json").addQueryParameter("language", "pt-BR").build()
        val item = fetch(url, 120_000)
        val results = item.response.jsonObject().get("results")?.takeIf { it.isJsonArray }?.asJsonArray
            ?: throw InternetException(InternetFailure.InvalidData)
        val hits = results.asSequence().mapNotNull { value ->
            val result = value.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@mapNotNull null
            val address = try {
                InternetPolicy.url(result.text("url").orEmpty(), allowQuery = true).toString()
            } catch (_: InternetException) {
                return@mapNotNull null
            }
            Triple(Jsoup.parse(result.text("title").orEmpty().take(400)).text().clean(100), address,
                Jsoup.parse(result.text("content").orEmpty().take(1000)).text().clean(200))
        }.distinctBy { it.second }.take(3).toList()
        if (hits.isEmpty()) throw InternetException(InternetFailure.NotFound)
        return InternetResult("Resultados SearXNG: " + hits.joinToString(" | ") { "${it.first}: ${it.third}" },
            listOf(InternetSource("Instância SearXNG consultada", origin.toString())) +
                hits.map { InternetSource(it.first.ifBlank { "Resultado de pesquisa" }, it.second) },
            mapOf("resultados" to hits.map { mapOf("titulo" to it.first, "trecho" to it.third) }), item.cached)
    }

    suspend fun weather(city: String, forecast: Boolean = false): InternetResult {
        if (!config.weatherAllowed) throw InternetException(InternetFailure.NotAuthorized)
        val wanted = city.substringBefore(',').trim().normalized()
        val region = city.substringAfter(',', "").trim().normalized()
        if (wanted.length < 2) throw InternetException(InternetFailure.NotFound)
        val geocoding = GEOCODER.newBuilder().addQueryParameter("name", city.substringBefore(',').trim())
            .addQueryParameter("countryCode", "BR").addQueryParameter("language", "pt").addQueryParameter("count", "10").build()
        val geo = fetch(geocoding, 3_600_000)
        val matching = geo.response.jsonObject().get("results")?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty()
            .mapNotNull { it.takeIf(JsonElement::isJsonObject)?.asJsonObject }
            .filter { it.text("name")?.normalized() == wanted &&
                (region.isEmpty() || it.text("admin1")?.normalized() == region) }
        if (matching.isEmpty()) throw InternetException(InternetFailure.NotFound)
        if (matching.size != 1) throw InternetException(InternetFailure.AmbiguousLocation)
        val location = matching.single()
        val lat = location.number("latitude")?.toDouble()?.takeIf { it in -90.0..90.0 }
        val lon = location.number("longitude")?.toDouble()?.takeIf { it in -180.0..180.0 }
        if (lat == null || lon == null) throw InternetException(InternetFailure.InvalidData)
        val target = FORECAST.newBuilder().addQueryParameter("latitude", lat.toString())
            .addQueryParameter("longitude", lon.toString()).addQueryParameter("timezone", "auto")
        if (forecast) target.addQueryParameter("daily", "temperature_2m_min,temperature_2m_max,precipitation_probability_max")
            .addQueryParameter("forecast_days", "3")
        else target.addQueryParameter("current", "temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m,weather_code")
        val url = target.build()
        val fetched = fetch(url, 300_000)
        val weather = fetched.response.jsonObject()
        val place = listOfNotNull(location.text("name"), location.text("admin1")).joinToString(", ").clean(100)
        val fields = linkedMapOf<String, Any>("local" to place)
        weather.text("timezone")?.clean(50)?.let { fields["fuso"] = it }
        val sources = listOf(InternetSource("Open-Meteo · CC BY 4.0", "https://open-meteo.com/en/license"),
            InternetSource("Dados Open-Meteo utilizados", url.toString()),
            InternetSource("GeoNames via Open-Meteo", "https://open-meteo.com/en/docs/geocoding-api"))
        if (forecast) {
            val daily = weather.get("daily")?.takeIf(JsonElement::isJsonObject)?.asJsonObject
                ?: throw InternetException(InternetFailure.InvalidData)
            fun dayValues(key: String) = daily.get(key)?.takeIf(JsonElement::isJsonArray)?.asJsonArray?.toList().orEmpty()
            val dates = dayValues("time")
            val low = dayValues("temperature_2m_min")
            val high = dayValues("temperature_2m_max")
            val rain = dayValues("precipitation_probability_max")
            if (dates.size !in 1..3 || listOf(low.size, high.size, rain.size).any { it != dates.size }) invalid()
            fun value(entry: JsonElement) = entry.takeIf(JsonElement::isJsonPrimitive)?.asString ?: invalid()
            val days = dates.indices.map { index ->
                mapOf("data_local" to validDate(value(dates[index])), "minima_C" to decimal(value(low[index])),
                    "maxima_C" to decimal(value(high[index])), "chuva_pct" to decimal(value(rain[index])))
            }
            fields["dias"] = days
            return InternetResult("Previsão Open-Meteo para $place: " + days.joinToString(" • ") {
                "${it["data_local"]}: ${it["minima_C"]} a ${it["maxima_C"]} °C, chance de chuva de ${it["chuva_pct"]}%"
            }, sources, fields, fetched.cached)
        }
        val current = weather.get("current")?.takeIf(JsonElement::isJsonObject)?.asJsonObject
            ?: throw InternetException(InternetFailure.InvalidData)
        current.text("time")?.clean(30)?.let { fields["horario_local"] = it }
        val temperature = current.number("temperature_2m") ?: throw InternetException(InternetFailure.InvalidData)
        fields["temperatura_C"] = temperature
        current.number("relative_humidity_2m")?.let { fields["umidade_pct"] = it }
        current.number("precipitation")?.let { fields["precipitacao_mm"] = it }
        current.number("wind_speed_10m")?.let { fields["vento_kmh"] = it }
        current.number("weather_code")?.let { fields["codigo_WMO"] = it }
        val time = fields["horario_local"]?.let { " Horário local: $it." }.orEmpty()
        return InternetResult("Open-Meteo, $place: $temperature °C. Dados de modelo meteorológico.$time",
            sources, fields, fetched.cached)
    }

    suspend fun exchangeRate(dollar: Boolean): InternetResult {
        if (!config.marketAllowed) throw InternetException(InternetFailure.NotAuthorized)
        val item = fetch(ECB, 300_000)
        val daily = Jsoup.parse(item.response.body, "", Parser.xmlParser()).selectFirst("Cube[time]") ?: invalid()
        val date = validDate(daily.attr("time"))
        fun rate(code: String) = decimal(daily.selectFirst("Cube[currency=$code]")?.attr("rate").orEmpty())
            .takeIf { it.signum() > 0 } ?: invalid()
        val brl = rate("BRL")
        val price = if (dollar) brl.divide(rate("USD"), 4, RoundingMode.HALF_UP) else brl
        val code = if (dollar) "USD" else "EUR"
        val label = if (dollar) "Dólar americano" else "Euro"
        return InternetResult("$label: R$ ${price.toPlainString().replace('.', ',')}. " +
            "Referência do Banco Central Europeu em $date.", listOf(InternetSource("Banco Central Europeu", ECB.toString())),
            mapOf("moeda" to code, "valor_BRL" to price, "data_referencia" to date, "tipo" to "taxa de referência diária"), item.cached)
    }

    suspend fun crypto(asset: String): InternetResult {
        if (!config.marketAllowed) throw InternetException(InternetFailure.NotAuthorized)
        val code = coins[asset.trim().normalized()] ?: throw InternetException(InternetFailure.NotFound)
        val url = COINBASE.newBuilder().addPathSegment("$code-USD").addPathSegment("ticker").build()
        val item = fetch(url, 45_000)
        val body = item.response.jsonObject()
        val price = decimal(body.text("price").orEmpty()).takeIf { it.signum() > 0 } ?: invalid()
        val time = try { Instant.parse(body.text("time").orEmpty()).toString() }
        catch (_: DateTimeParseException) { invalid() }
        return InternetResult("$code: US$ ${price.toPlainString().replace('.', ',')}. Último negócio na Coinbase Exchange: $time (UTC).",
            listOf(InternetSource("Coinbase Exchange · $code/USD", url.toString())),
            mapOf("ativo" to code, "valor_USD" to price, "ultimo_negocio_UTC" to time), item.cached)
    }

    private fun decimal(value: String): BigDecimal =
        value.takeIf { it.matches(Regex("-?\\d{1,12}(?:\\.\\d{1,10})?")) }?.toBigDecimalOrNull() ?: invalid()

    private fun validDate(value: String): String = try { LocalDate.parse(value).toString() }
    catch (_: DateTimeParseException) { invalid() }

    private fun invalid(): Nothing = throw InternetException(InternetFailure.InvalidData)

    suspend fun api(alias: String): InternetResult {
        val url = config.apis[alias] ?: throw InternetException(InternetFailure.NotAuthorized)
        val item = fetch(url, 60_000)
        val value = item.response.jsonObject()
        // Whitelist shape: bounded shallow primitives, keeping nested JSON out of the model context.
        val fields = linkedMapOf<String, Any>()
        value.entrySet().asSequence().filter { it.value.isJsonPrimitive }.take(6).forEach { (key, entry) ->
            val primitive = entry.asJsonPrimitive
            fields[key.clean(50)] = when {
                primitive.isBoolean -> primitive.asBoolean
                primitive.isNumber -> primitive.asString.take(80)
                else -> primitive.asString.clean(100)
            }
        }
        if (fields.isEmpty()) throw InternetException(InternetFailure.InvalidData)
        return InternetResult("API $alias: " + fields.entries.joinToString(" · ") { "${it.key}: ${it.value}" },
            listOf(InternetSource("API $alias", url.toString())), fields, item.cached)
    }

    private suspend fun fetch(url: HttpUrl, ttlMillis: Long): Fetched {
        currentCoroutineContext().ensureActive()
        val now = millis()
        synchronized(cache) {
            cache[url]?.let { hit ->
                if (hit.expiresAt > now) return Fetched(hit.response, true)
                cache.remove(url)
            }
            while (requests.firstOrNull()?.let { now - it >= 60_000 } == true) requests.removeFirst()
            if (requests.size >= 12) throw InternetException(InternetFailure.RateLimited)
            requests.addLast(now)
        }
        val response = transport.get(url)
        currentCoroutineContext().ensureActive()
        val ttl = minOf(response.cacheMillis, ttlMillis)
        if (ttl > 0) synchronized(cache) {
            cache[url] = Cached(response, millis() + ttl)
            if (cache.size > 8) cache.remove(cache.entries.first().key)
        }
        return Fetched(response, false)
    }

    private fun WebResponse.jsonObject(): JsonObject {
        if (mime != "application/json" && !mime.endsWith("+json")) throw InternetException(InternetFailure.InvalidData)
        return try {
            val parsed = JsonParser.parseString(body)
            if (!parsed.isJsonObject) throw InternetException(InternetFailure.InvalidData)
            parsed.asJsonObject
        } catch (_: JsonParseException) {
            throw InternetException(InternetFailure.InvalidData)
        }
    }

    private fun JsonObject.text(key: String) =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
    private fun JsonObject.number(key: String): Number? = get(key)?.takeIf {
        it.isJsonPrimitive && it.asJsonPrimitive.isNumber
    }?.asDouble?.takeIf(Double::isFinite)

    private fun String.clean(limit: Int) = take(limit * 3).replace(Regex("[\\p{Cc}\\p{Cf}]+"), " ")
        .replace(Regex("\\s+"), " ").trim().take(limit)

    private fun String.normalized() = Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

    private data class Cached(val response: WebResponse, val expiresAt: Long)
    private data class Fetched(val response: WebResponse, val cached: Boolean)

    private companion object {
        val GEOCODER = InternetPolicy.url("https://geocoding-api.open-meteo.com/v1/search")
        val FORECAST = InternetPolicy.url("https://api.open-meteo.com/v1/forecast")
        val ECB = InternetPolicy.url("https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml")
        val COINBASE = InternetPolicy.url("https://api.exchange.coinbase.com/products")
        val coins = mapOf("btc" to "BTC", "bitcoin" to "BTC", "eth" to "ETH", "ethereum" to "ETH", "sol" to "SOL", "solana" to "SOL")
    }
}

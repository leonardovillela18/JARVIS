package br.com.jarvis.internet

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import okhttp3.HttpUrl
import org.jsoup.Jsoup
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

    suspend fun weather(city: String): InternetResult {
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
        val url = FORECAST.newBuilder().addQueryParameter("latitude", lat.toString())
            .addQueryParameter("longitude", lon.toString()).addQueryParameter("timezone", "auto")
            .addQueryParameter("current", "temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m,weather_code").build()
        val fetched = fetch(url, 300_000)
        val weather = fetched.response.jsonObject()
        val current = weather.get("current")?.takeIf(JsonElement::isJsonObject)?.asJsonObject
            ?: throw InternetException(InternetFailure.InvalidData)
        val place = listOfNotNull(location.text("name"), location.text("admin1")).joinToString(", ").clean(100)
        val fields = linkedMapOf<String, Any>("local" to place)
        weather.text("timezone")?.clean(50)?.let { fields["fuso"] = it }
        current.text("time")?.clean(30)?.let { fields["horario_local"] = it }
        val temperature = current.number("temperature_2m") ?: throw InternetException(InternetFailure.InvalidData)
        fields["temperatura_C"] = temperature
        current.number("relative_humidity_2m")?.let { fields["umidade_pct"] = it }
        current.number("precipitation")?.let { fields["precipitacao_mm"] = it }
        current.number("wind_speed_10m")?.let { fields["vento_kmh"] = it }
        current.number("weather_code")?.let { fields["codigo_WMO"] = it }
        return InternetResult("Open-Meteo, $place: $temperature °C. Dados de modelo meteorológico.",
            listOf(InternetSource("Open-Meteo · CC BY 4.0", "https://open-meteo.com/en/license"),
                InternetSource("Previsão Open-Meteo utilizada", url.toString()),
                InternetSource("GeoNames via Open-Meteo", "https://open-meteo.com/en/docs/geocoding-api")),
            fields, fetched.cached)
    }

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
    }
}

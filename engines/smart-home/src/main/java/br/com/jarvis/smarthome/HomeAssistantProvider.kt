package br.com.jarvis.smarthome

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class HomeAssistantConfig(
    val address: String,
    internal val token: String,
    val computer: String,
    val otherOutlets: Set<String> = emptySet(),
    val powerSensor: String? = null,
    val energySensor: String? = null,
) {
    internal val origin: URI

    init {
        origin = try {
            URI(address.trim())
        } catch (_: java.net.URISyntaxException) {
            throw SmartHomeException(SmartHomeFailure.Configuration)
        }
        if (!origin.scheme.equals("https", true) || origin.host.isNullOrEmpty() || origin.userInfo != null ||
            origin.rawQuery != null || origin.rawFragment != null || origin.rawPath !in listOf("", "/") ||
            origin.port !in -1..65535 || origin.port == 0 ||
            token.length !in 1..4096 || token.any { it.code !in 33..126 } ||
            !computer.matches(switchId) || otherOutlets.size > 4 || computer in otherOutlets ||
            otherOutlets.any { !it.matches(switchId) } ||
            listOfNotNull(powerSensor, energySensor).any { !it.matches(sensorId) }
        ) throw SmartHomeException(SmartHomeFailure.Configuration)
    }

    private companion object {
        val switchId = Regex("switch\\.[a-z0-9_]{1,96}")
        val sensorId = Regex("sensor\\.[a-z0-9_]{1,96}")
    }
}

internal fun interface HomeAssistantTransport {
    suspend fun request(path: String, body: String?): String
}

class HomeAssistantProvider internal constructor(
    config: HomeAssistantConfig,
    private val transport: HomeAssistantTransport,
) : SmartHomeProvider {
    constructor(config: HomeAssistantConfig) : this(config, HttpsTransport(config))

    private val computer = config.computer
    private val allowed = setOf(computer) + config.otherOutlets
    private val powerSensor = config.powerSensor
    private val energySensor = config.energySensor

    override suspend fun listDevices(): List<SmartOutlet> = coroutineScope {
        allowed.map { id -> async { SmartOutlet(id, powerState(id)) } }.awaitAll()
    }

    override suspend fun powerState(id: String): OutletState {
        requireAllowed(id)
        return when (readEntity(id).string("state")) {
            "on" -> OutletState.On
            "off" -> OutletState.Off
            else -> OutletState.Unknown
        }
    }

    override suspend fun setPower(id: String, on: Boolean) {
        requireAllowed(id)
        if (!on && id == computer) throw SmartHomeException(SmartHomeFailure.ProtectedOutlet)
        val body = JsonObject().apply { addProperty("entity_id", id) }
        transport.request(if (on) "/api/services/switch/turn_on" else "/api/services/switch/turn_off", body.toString())
    }

    override suspend fun consumption(id: String): Consumption = coroutineScope {
        requireAllowed(id)
        if (id != computer || powerSensor == null && energySensor == null) {
            throw SmartHomeException(SmartHomeFailure.Unsupported)
        }
        val power = async { powerSensor?.let { readSensor(it, mapOf("W" to 1.0, "kW" to 1000.0, "mW" to 0.001)) } }
        val energy = async { energySensor?.let { readSensor(it, mapOf("kWh" to 1.0, "Wh" to 0.001, "MWh" to 1000.0)) } }
        val result = Consumption(power.await(), energy.await())
        if (result.powerWatts == null && result.energyKWh == null) {
            throw SmartHomeException(SmartHomeFailure.StateUnknown)
        }
        result
    }

    private suspend fun readSensor(id: String, units: Map<String, Double>): Double? {
        val entity = readEntity(id)
        val value = entity.string("state")?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: return null
        val attributes = entity.get("attributes")?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val factor = units[attributes.string("unit_of_measurement")] ?: return null
        return (value * factor).takeIf { it.isFinite() }
    }

    private suspend fun readEntity(id: String): JsonObject {
        val json = try {
            JsonParser.parseString(transport.request("/api/states/$id", null)).asJsonObject
        } catch (_: IllegalStateException) {
            throw SmartHomeException(SmartHomeFailure.Service)
        } catch (_: com.google.gson.JsonParseException) {
            throw SmartHomeException(SmartHomeFailure.Service)
        }
        if (json.string("entity_id") != id) throw SmartHomeException(SmartHomeFailure.Service)
        return json
    }

    private fun requireAllowed(id: String) {
        if (id !in allowed) throw SmartHomeException(SmartHomeFailure.UnknownDevice)
    }

    private fun JsonObject.string(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
}

private class HttpsTransport(private val config: HomeAssistantConfig) : HomeAssistantTransport {
    override suspend fun request(path: String, body: String?): String = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val connection = config.origin.resolve(path).toURL().openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 2200
            connection.readTimeout = 2200
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Authorization", "Bearer ${config.token}")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.setRequestProperty("Content-Type", "application/json")
                currentCoroutineContext().ensureActive()
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            currentCoroutineContext().ensureActive()
            when (status) {
                401, 403 -> throw SmartHomeException(SmartHomeFailure.Authentication)
                404 -> throw SmartHomeException(SmartHomeFailure.UnknownDevice)
            }
            if (status !in 200..299) throw SmartHomeException(SmartHomeFailure.Service)
            if (body != null) return@withContext ""
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(4096)
                val result = StringBuilder()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = reader.read(buffer)
                    if (read < 0) break
                    if (result.length + read > 128 * 1024) throw SmartHomeException(SmartHomeFailure.Service)
                    result.append(buffer, 0, read)
                }
                result.toString()
            }
        } catch (_: IOException) {
            throw SmartHomeException(SmartHomeFailure.Network)
        } finally {
            connection.disconnect()
        }
    }
}

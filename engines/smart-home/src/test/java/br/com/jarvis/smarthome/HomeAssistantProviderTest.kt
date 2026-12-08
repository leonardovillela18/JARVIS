package br.com.jarvis.smarthome

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class HomeAssistantProviderTest {
    @Test
    fun readsOnlyAllowedEntitiesAndUsesExplicitOnOffServices() = runTest {
        val calls = mutableListOf<Pair<String, String?>>()
        val home = HomeAssistantProvider(config(other = setOf("switch.luz")), HomeAssistantTransport { path, body ->
            calls += path to body
            if (body == null) """{"entity_id":"${path.substringAfterLast('/')}","state":"off"}""" else "[]"
        })
        assertEquals(setOf("switch.pc", "switch.luz"), home.listDevices().map(SmartOutlet::id).toSet())
        home.setPower("switch.pc", true)
        home.setPower("switch.luz", false)
        assertTrue(calls.contains("/api/services/switch/turn_on" to """{"entity_id":"switch.pc"}"""))
        assertTrue(calls.contains("/api/services/switch/turn_off" to """{"entity_id":"switch.luz"}"""))
        val previousCalls = calls.size
        expect(SmartHomeFailure.ProtectedOutlet) { home.setPower("switch.pc", false) }
        expect(SmartHomeFailure.UnknownDevice) { home.powerState("switch.outro") }
        assertEquals(previousCalls, calls.size)
    }

    @Test
    fun readsOnlySupportedSensorValuesAndConvertsUnits() = runTest {
        val home = HomeAssistantProvider(config(power = "sensor.pc_w", energy = "sensor.pc_wh"),
            HomeAssistantTransport { path, _ ->
                when (path) {
                    "/api/states/sensor.pc_w" ->
                        """{"entity_id":"sensor.pc_w","state":"0.15","attributes":{"unit_of_measurement":"kW"}}"""
                    "/api/states/sensor.pc_wh" ->
                        """{"entity_id":"sensor.pc_wh","state":"200","attributes":{"unit_of_measurement":"Wh"}}"""
                    else -> error("Unexpected path")
                }
            })
        assertEquals(Consumption(150.0, 0.2), home.consumption("switch.pc"))
    }

    @Test
    fun rejectsInsecureOriginsAndDuplicateComputerAliasInConfiguration() {
        listOf("http://ha.example", "https://name@ha.example", "https://ha.example/?redirect=other",
            "https://ha.example/alternate").forEach { url ->
            assertThrows(SmartHomeException::class.java) { config(address = url) }
        }
        assertThrows(SmartHomeException::class.java) { config(other = setOf("switch.pc")) }
    }

    @Test
    fun recognizesUnknownStateAndRejectsMismatchedEntities() = runTest {
        val home = HomeAssistantProvider(config(), HomeAssistantTransport { _, _ ->
            """{"entity_id":"switch.pc","state":"unavailable"}"""
        })
        assertEquals(OutletState.Unknown, home.powerState("switch.pc"))
        expect(SmartHomeFailure.Unsupported) { home.consumption("switch.pc") }
        val mismatch = HomeAssistantProvider(config(), HomeAssistantTransport { _, _ ->
            """{"entity_id":"switch.other","state":"on"}"""
        })
        expect(SmartHomeFailure.Service) { mismatch.powerState("switch.pc") }
    }

    private fun config(
        address: String = "https://ha.example", other: Set<String> = emptySet(),
        power: String? = null, energy: String? = null,
    ) = HomeAssistantConfig(address, "synthetic-token", "switch.pc", other, power, energy)

    private suspend fun expect(reason: SmartHomeFailure, call: suspend () -> Unit) {
        try {
            call()
            fail("Expected $reason")
        } catch (error: SmartHomeException) {
            assertEquals(reason, error.reason)
        }
    }
}

package br.com.jarvis.automation

import br.com.jarvis.smarthome.Consumption
import br.com.jarvis.smarthome.OutletState
import br.com.jarvis.smarthome.SmartHomeException
import br.com.jarvis.smarthome.SmartHomeFailure
import br.com.jarvis.smarthome.SmartHomeProvider
import br.com.jarvis.smarthome.SmartOutlet
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class AutomationEngineTest {
    @Test
    fun alreadyEnergizedDoesNotSendAnyCommand() = runTest {
        val home = FakeHome(OutletState.On)
        assertEquals(PowerOutcome.AlreadyInState, engine(home).startComputer())
        assertEquals(emptyList<Pair<String, Boolean>>(), home.commands)
    }

    @Test
    fun concurrentCommandsOnlyEnergizeOnce() = runTest {
        val home = FakeHome(OutletState.Off)
        val engine = engine(home)
        val first = async { engine.startComputer() }
        val second = async { engine.startComputer() }
        assertEquals(setOf(PowerOutcome.Confirmed, PowerOutcome.AlreadyInState), setOf(first.await(), second.await()))
        assertEquals(listOf(PC to true), home.commands)
    }

    @Test
    fun unknownStateNeverWritesAndOffIsBlockedForTheComputer() = runTest {
        val home = FakeHome(OutletState.Unknown)
        val engine = engine(home)
        expect(SmartHomeFailure.StateUnknown) { engine.startComputer() }
        expect(SmartHomeFailure.ProtectedOutlet) { engine.control(PC, false) }
        assertEquals(emptyList<Pair<String, Boolean>>(), home.commands)
    }

    @Test
    fun refusedVerificationNeverTriggersARetryOrPowerCycle() = runTest {
        val home = FakeHome(OutletState.Off, applies = false)
        expect(SmartHomeFailure.Unconfirmed) { engine(home).startComputer() }
        assertEquals(listOf(PC to true), home.commands)
    }

    @Test
    fun authorizationRevokedDuringReadBlocksTheWrite() = runTest {
        var authorized = true
        val home = FakeHome(OutletState.Off, onRead = { authorized = false })
        val engine = AutomationEngine(home, PC) { authorized }
        expect(SmartHomeFailure.Authentication) { engine.startComputer() }
        assertEquals(emptyList<Pair<String, Boolean>>(), home.commands)
    }

    private fun engine(home: SmartHomeProvider) = AutomationEngine(home, PC)

    private suspend fun expect(reason: SmartHomeFailure, call: suspend () -> Unit) {
        try {
            call()
            fail("Expected $reason")
        } catch (error: SmartHomeException) {
            assertEquals(reason, error.reason)
        }
    }

    private class FakeHome(var state: OutletState, val applies: Boolean = true, val onRead: () -> Unit = {}) :
        SmartHomeProvider {
        val commands = mutableListOf<Pair<String, Boolean>>()
        override suspend fun listDevices() = listOf(SmartOutlet(PC, state))
        override suspend fun powerState(id: String): OutletState {
            onRead()
            return state
        }
        override suspend fun setPower(id: String, on: Boolean) {
            commands += id to on
            if (applies) state = if (on) OutletState.On else OutletState.Off
        }
        override suspend fun consumption(id: String) = Consumption(null, null)
    }

    private companion object {
        const val PC = "switch.pc"
    }
}

package br.com.jarvis.automation

import br.com.jarvis.smarthome.OutletState
import br.com.jarvis.smarthome.SmartHomeException
import br.com.jarvis.smarthome.SmartHomeFailure
import br.com.jarvis.smarthome.SmartHomeProvider
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class PowerOutcome { AlreadyInState, Confirmed }

class AutomationEngine(
    private val provider: SmartHomeProvider,
    private val computer: String,
    private val authorized: () -> Boolean = { true },
) {
    private val operations = Mutex()

    suspend fun startComputer(): PowerOutcome = control(computer, true)
    suspend fun computerState() = provider.powerState(computer)
    suspend fun computerConsumption() = provider.consumption(computer)
    suspend fun listDevices() = provider.listDevices()

    suspend fun control(id: String, on: Boolean): PowerOutcome = operations.withLock {
        if (!authorized()) throw SmartHomeException(SmartHomeFailure.Authentication)
        if (!on && id == computer) throw SmartHomeException(SmartHomeFailure.ProtectedOutlet)
        val desired = if (on) OutletState.On else OutletState.Off
        val current = provider.powerState(id)
        if (current == OutletState.Unknown) throw SmartHomeException(SmartHomeFailure.StateUnknown)
        if (current == desired) return@withLock PowerOutcome.AlreadyInState
        currentCoroutineContext().ensureActive()
        if (!authorized()) throw SmartHomeException(SmartHomeFailure.Authentication)
        provider.setPower(id, on)
        val observed = try {
            provider.powerState(id)
        } catch (_: SmartHomeException) {
            throw SmartHomeException(SmartHomeFailure.Unconfirmed)
        }
        if (observed != desired) throw SmartHomeException(SmartHomeFailure.Unconfirmed)
        PowerOutcome.Confirmed
    }
}

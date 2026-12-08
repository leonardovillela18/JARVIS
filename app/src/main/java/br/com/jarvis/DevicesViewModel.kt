package br.com.jarvis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.jarvis.automation.AllowedAppLauncher
import br.com.jarvis.automation.AppLaunch
import br.com.jarvis.automation.AutomationEngine
import br.com.jarvis.smarthome.Consumption
import br.com.jarvis.smarthome.HomeAssistantConfig
import br.com.jarvis.smarthome.OutletState
import br.com.jarvis.smarthome.SmartHomeException
import br.com.jarvis.smarthome.SmartHomeProvider
import br.com.jarvis.smarthome.SmartOutlet
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

data class DevicesState(
    val busy: Boolean = false,
    val computer: String? = null,
    val outlets: List<SmartOutlet> = emptyList(),
    val message: String? = null,
    val demoState: OutletState = OutletState.Off,
    val launcher: AppLaunch? = null,
)

class DevicesViewModel(private val session: SmartHomeSession, private val launcher: AllowedAppLauncher) : ViewModel() {
    private val mutableState = MutableStateFlow(DevicesState(computer = session.linked.value?.computer))
    val state = mutableState.asStateFlow()
    private val demo = DemoHome()
    private val demoAutomation = AutomationEngine(demo, DEMO_ID)

    fun connect(address: String, token: String, computer: String, outlets: String, power: String, energy: String) = work {
        val config = HomeAssistantConfig(
            address, token.trim(), computer.trim(), outlets.lineSequence().map(String::trim).filter(String::isNotEmpty).toSet(),
            power.trim().ifBlank { null }, energy.trim().ifBlank { null },
        )
        val linked = session.connect(config)
        mutableState.update { it.copy(computer = linked.computer, outlets = emptyList()) }
        refreshLinked(linked)
    }

    fun disconnect() {
        if (state.value.busy) return
        session.disconnect()
        mutableState.update { it.copy(computer = null, outlets = emptyList(), message = null) }
    }

    fun refresh() = work { session.linked.value?.let { refreshLinked(it) } }

    fun startComputer() = work {
        val linked = session.linked.value ?: return@work
        val result = linked.automation.startComputer()
        mutableState.update {
            it.copy(message = result.computerMessage(), outlets = listOf(SmartOutlet(linked.computer, OutletState.On)) +
                it.outlets.filter { outlet -> outlet.id != linked.computer })
        }
    }

    fun showConsumption() = work {
        val linked = session.linked.value ?: return@work
        val consumption = linked.automation.computerConsumption()
        mutableState.update { it.copy(message = consumption.portuguese()) }
    }

    fun openTapo() {
        val result = launcher.open(TAPO_PACKAGE, authorized = true)
        mutableState.update { it.copy(launcher = result) }
    }

    fun demonstrateStart() {
        viewModelScope.launch {
            demoAutomation.startComputer()
            mutableState.update { it.copy(demoState = demo.powerState(DEMO_ID)) }
        }
    }

    private suspend fun refreshLinked(linked: LinkedHome) {
        val devices = linked.automation.listDevices()
        mutableState.update { it.copy(outlets = devices) }
    }

    private fun work(block: suspend () -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                withTimeout(15_000) { block() }
            } catch (error: SmartHomeException) {
                mutableState.update { it.copy(message = error.reason.portuguese()) }
            } catch (_: TimeoutCancellationException) {
                mutableState.update { it.copy(message = "O prazo de comunicação terminou. O efeito não foi confirmado.") }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private class DemoHome : SmartHomeProvider {
        private var powered = false
        override suspend fun listDevices() = listOf(SmartOutlet(DEMO_ID, powerState(DEMO_ID)))
        override suspend fun powerState(id: String) = if (powered) OutletState.On else OutletState.Off
        override suspend fun setPower(id: String, on: Boolean) { powered = on }
        override suspend fun consumption(id: String) = Consumption(null, null)
    }

    companion object {
        const val TAPO_PACKAGE = "com.tplink.iot"
        private const val DEMO_ID = "demo"
    }
}

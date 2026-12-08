package br.com.jarvis

import br.com.jarvis.automation.AutomationEngine
import br.com.jarvis.smarthome.HomeAssistantConfig
import br.com.jarvis.smarthome.HomeAssistantProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LinkedHome(val computer: String, val automation: AutomationEngine)

class SmartHomeSession(private val foreground: () -> Boolean) {
    private val current = MutableStateFlow<LinkedHome?>(null)
    val linked = current.asStateFlow()

    suspend fun connect(config: HomeAssistantConfig): LinkedHome {
        lateinit var automation: AutomationEngine
        automation = AutomationEngine(HomeAssistantProvider(config), config.computer) {
            foreground() && current.value?.automation === automation
        }
        // Validate credentials and the exact computer entity with a read-only request.
        automation.computerState()
        return LinkedHome(config.computer, automation).also { current.value = it }
    }

    fun disconnect() {
        current.value = null
    }
}

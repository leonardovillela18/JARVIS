package br.com.jarvis.smarthome

enum class OutletState { On, Off, Unknown }

data class SmartOutlet(val id: String, val state: OutletState)

data class Consumption(val powerWatts: Double?, val energyKWh: Double?)

interface SmartHomeProvider {
    suspend fun listDevices(): List<SmartOutlet>
    suspend fun powerState(id: String): OutletState
    suspend fun setPower(id: String, on: Boolean)
    suspend fun consumption(id: String): Consumption
}

enum class SmartHomeFailure {
    Configuration, Authentication, Network, Service, UnknownDevice, StateUnknown, Unconfirmed, Unsupported, ProtectedOutlet,
}

class SmartHomeException(val reason: SmartHomeFailure) : Exception(reason.name)

package br.com.jarvis.desktop

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import java.util.UUID
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class Link { Missing, NoVpn, Ready, Online, Offline, Denied, Identity, Invalid, Removed, Revoked, Storage }
data class Machine(val address: String, val name: String, val status: Link, val uptime: Long = 0, val devices: List<String> = emptyList())
data class DesktopState(val network: Link = Link.Offline, val machines: List<Machine> = emptyList(), val result: Link? = null)

class DesktopConnectionManager(private val context: Context) {
    private val dao by lazy {
        Room.databaseBuilder(context, ComputerDatabase::class.java, "desktop.db").build().computers()
    }
    private val lock = Mutex()
    private val mutable = MutableStateFlow(DesktopState())
    val state = mutable.asStateFlow()

    private fun network(): Link {
        try {
            context.packageManager.getApplicationInfo("com.tailscale.ipn", 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return Link.Missing
        }
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        return if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) Link.Ready else Link.NoVpn
    }

    private fun failure(e: Exception): Link = when (e) {
        is CancellationException -> throw e
        is SecurityException -> Link.Denied
        is SSLException -> Link.Identity
        is java.io.IOException -> Link.Offline
        else -> Link.Storage
    }

    private fun snapshot(address: String, json: JSONObject): Machine {
        val devices = json.getJSONArray("Devices")
        return Machine(address, json.getString("Computer"), Link.Online, json.getLong("Uptime"),
            List(devices.length()) { i ->
                val entry = devices.getJSONObject(i)
                "${entry.getString("Address")} • ${entry.getString("Id")} • ${entry.getString("Expires").take(10)}"
            })
    }

    private suspend fun operation(block: suspend (Link) -> Unit) = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val link = network()
                mutable.value = mutable.value.copy(network = link)
                block(link)
            } catch (e: Exception) {
                mutable.value = mutable.value.copy(result = failure(e))
            }
        }
    }

    suspend fun add(address: String, input: String) = operation { link ->
        val parts = input.trim().uppercase().split('-')
        if (link != Link.Ready || !privateIp(address) || parts.size != 2 ||
            !parts[0].matches(Regex("[A-F0-9]{32}")) || !parts[1].matches(Regex("[A-F0-9]{24}")) ||
            dao.all().any { it.address == address }) {
            mutable.value = mutable.value.copy(result = if (link == Link.Ready) Link.Invalid else link)
            return@operation
        }
        val pc = Computer(address, "", parts.first(), "jarvis.desktop." + UUID.randomUUID())
        SecureChannel.create(pc.alias)
        try {
            val (pin, response) = SecureChannel.exchange(pc, "pair", parts.last())
            val machine = snapshot(address, response)
            dao.add(pc.copy(name = machine.name, pin = pin))
            mutable.value = mutable.value.copy(machines = mutable.value.machines + machine, result = Link.Online)
        } catch (e: Exception) {
            if (e !is CancellationException) SecureChannel.remove(pc.alias)
            throw e
        }
    }

    suspend fun refresh(target: String? = null) = operation { link ->
        val old = mutable.value.machines.associateBy { it.address }
        val list = dao.all().map { pc ->
            currentCoroutineContext().ensureActive()
            when {
                link != Link.Ready -> Machine(pc.address, pc.name, link)
                target != null && target != pc.address -> old[pc.address] ?: Machine(pc.address, pc.name, Link.Offline)
                else -> try {
                    snapshot(pc.address, SecureChannel.exchange(pc, "status").second)
                } catch (e: Exception) {
                    Machine(pc.address, pc.name, failure(e))
                }
            }
        }
        mutable.value = mutable.value.copy(machines = list,
            result = if (target == null) null else list.find { it.address == target }?.status)
    }

    suspend fun remove(address: String, revoke: Boolean) = operation { link ->
        val pc = dao.all().first { it.address == address }
        if (revoke) {
            if (link != Link.Ready) {
                mutable.value = mutable.value.copy(result = link)
                return@operation
            }
            SecureChannel.exchange(pc, "revoke")
        }
        SecureChannel.remove(pc.alias)
        dao.delete(address)
        mutable.value = mutable.value.copy(machines = mutable.value.machines.filterNot { it.address == address },
            result = if (revoke) Link.Revoked else Link.Removed)
    }
}

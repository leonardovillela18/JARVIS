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
data class Machine(val address: String, val name: String, val status: Link, val uptime: Long = 0, val devices: List<String> = emptyList(), val id: String = "", val version: Int = 0, val updated: Long = 0, val desktopVersion: String = "", val latencyMs: Long? = null)
data class DesktopState(val network: Link = Link.Offline, val machines: List<Machine> = emptyList(), val result: Link? = null)

data class RemoteEndpoint(val service: String, val listening: Boolean, val transport: Boolean, val restricted: Boolean = false)
data class RemoteHost(
    val link: Link,
    val name: String = "",
    val address: String = "",
    val rustDesk: RemoteEndpoint? = null,
    val rdp: RemoteEndpoint? = null,
    val home: Boolean = false,
)

data class DesktopTarget(val id: String, val name: String)
data class DesktopReply(val ok: Boolean, val message: String)

interface DesktopGateway {
    suspend fun targets(): List<DesktopTarget>
    suspend fun request(id: String, action: String): DesktopReply
}

class DesktopConnectionManager(private val context: Context) : DesktopGateway {
    private fun Computer.target() = DesktopTarget(alias.takeLast(12), name)

    override suspend fun targets() = dao.all().map { it.target() }

    override suspend fun request(id: String, action: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            val pc = dao.all().singleOrNull { it.target().id == id }
                ?: return@withLock DesktopReply(false, "Pareamento indisponível.")
            if (network() != Link.Ready) return@withLock DesktopReply(false, "Verifique a VPN Tailscale no celular.")
            try {
                currentCoroutineContext().ensureActive()
                if ('|' in action) {
                    val version = mutable.value.machines.find { it.id == id && it.status == Link.Online }?.version
                        ?: SecureChannel.exchange(pc, "status").second.optInt("ControlVersion")
                    if (version < 1) return@withLock DesktopReply(false, "Atualize o JARVIS Desktop para usar o Desktop Control.")
                }
                currentCoroutineContext().ensureActive()
                val payload = UUID.randomUUID().toString().replace("-", "") + ":" + action
                val response = SecureChannel.exchange(pc, "tool", payload).second
                val result = response.getString("Result")
                require(result.length in 1..100000 && result.none { it.isISOControl() && it !in "\r\n" })
                if (!response.getBoolean("Done")) return@withLock DesktopReply(false, result)
                DesktopReply(true, result)
            } catch (error: Exception) {
                DesktopReply(false, when (failure(error)) {
                    Link.Denied -> "Pedido recusado. Verifique o pareamento e a versão do Desktop."
                    Link.Identity -> "Não foi possível validar a identidade do computador."
                    else -> "Sem resposta válida do Desktop. Não é possível confirmar energia ou efeito da ação."
                })
            }
        }
    }

    suspend fun remoteHost(id: String): RemoteHost = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val pc = dao.all().singleOrNull { it.target().id == id }
                    ?: return@withLock RemoteHost(Link.Removed)
                val link = network()
                if (link != Link.Ready) return@withLock RemoteHost(link, pc.name, pc.address)
                currentCoroutineContext().ensureActive()
                val code = UUID.randomUUID().toString().replace("-", "") + ":remote"
                val reply = SecureChannel.exchange(pc, "tool", code).second
                val report = reply.optJSONObject("Remote")
                if (!reply.optBoolean("Done") || report == null) return@withLock RemoteHost(Link.Invalid)
                fun endpoint(key: String) = report.getJSONObject(key).run {
                    RemoteEndpoint(getString("Service"), getBoolean("Listening"), getBoolean("Transport"), optBoolean("Restricted", false))
                }
                RemoteHost(Link.Online, pc.name, pc.address, endpoint("RustDesk"), endpoint("Rdp"), report.getBoolean("Home"))
            } catch (e: Exception) {
                RemoteHost(failure(e))
            }
        }
    }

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
            }, version = json.optInt("ControlVersion"), desktopVersion=json.optString("DesktopVersion").take(24), updated = System.currentTimeMillis())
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
            val machine = snapshot(address, response).copy(id = pc.target().id)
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
                    val start=System.nanoTime()
                    snapshot(pc.address, SecureChannel.exchange(pc, "status").second).copy(latencyMs=(System.nanoTime()-start)/1_000_000)
                } catch (e: Exception) {
                    Machine(pc.address, pc.name, failure(e))
                }
            }.let { current ->
                val previous=old[pc.address]
                current.copy(id=pc.target().id,updated=current.updated.takeIf { it>0 } ?: previous?.updated ?: 0,
                    desktopVersion=current.desktopVersion.ifEmpty { previous?.desktopVersion.orEmpty() })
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

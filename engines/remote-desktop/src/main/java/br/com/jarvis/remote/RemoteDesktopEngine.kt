package br.com.jarvis.remote

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import br.com.jarvis.desktop.Link
import br.com.jarvis.desktop.RemoteEndpoint
import br.com.jarvis.desktop.RemoteHost
import br.com.jarvis.desktop.privateIp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class Provider { RustDesk, Rdp }
enum class Availability { Offline, Unsupported, Unverified, MissingClient, NotListening, Ready, LaunchFailed, Opened }

data class Diagnosis(
    val host: RemoteHost,
    val endpoint: RemoteEndpoint?,
    val availability: Availability,
)

interface RemoteDesktopProvider {
    val type: Provider
    fun endpoint(host: RemoteHost): RemoteEndpoint?
    fun available(address: String): Boolean
    fun open(address: String)
}

class RustDeskProvider(private val context: Context) : RemoteDesktopProvider {
    override val type = Provider.RustDesk
    override fun endpoint(host: RemoteHost) = host.rustDesk
    private fun launcher() = context.packageManager.getLaunchIntentForPackage("com.carriez.flutter_hbb")
    override fun available(address: String) = launcher() != null
    override fun open(address: String) {
        require(privateIp(address))
        // No undocumented connection URI. The owner enters the IP in RustDesk.
        context.startActivity((launcher() ?: throw ActivityNotFoundException()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

class RdpProvider(private val context: Context) : RemoteDesktopProvider {
    override val type = Provider.Rdp
    override fun endpoint(host: RemoteHost) = host.rdp.takeUnless { host.home }
    private fun intent(address: String): Intent {
        require(privateIp(address))
        return Intent(Intent.ACTION_VIEW, Uri.parse("rdp://full%20address=s:$address:3389"))
            .setPackage("com.microsoft.rdc.androidx").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    override fun available(address: String) = intent(address).resolveActivity(context.packageManager) != null
    override fun open(address: String) = context.startActivity(intent(address))
}

class RemoteDesktopEngine(
    private val inspect: suspend (String) -> RemoteHost,
    providers: List<RemoteDesktopProvider>,
) {
    private val clients = providers.associateBy { it.type }

    suspend fun diagnose(id: String, type: Provider): Diagnosis {
        val host = inspect(id)
        val client = clients.getValue(type)
        val endpoint = client.endpoint(host)
        val status = when {
            host.link != Link.Online || !privateIp(host.address) -> Availability.Offline
            endpoint == null -> Availability.Unsupported
            !endpoint.restricted -> Availability.Unverified
            !client.available(host.address) -> Availability.MissingClient
            !endpoint.listening -> Availability.NotListening
            else -> Availability.Ready
        }
        return Diagnosis(host, endpoint, status)
    }

    // Always obtain a fresh, signed-channel diagnosis after the owner's click.
    suspend fun connect(id: String, type: Provider, foreground: () -> Boolean): Diagnosis {
        val diagnosis = diagnose(id, type)
        if (diagnosis.availability != Availability.Ready) return diagnosis
        currentCoroutineContext().ensureActive()
        if (!foreground()) return diagnosis.copy(availability = Availability.LaunchFailed)
        return try {
            clients.getValue(type).open(diagnosis.host.address)
            diagnosis.copy(availability = Availability.Opened)
        } catch (_: ActivityNotFoundException) {
            diagnosis.copy(availability = Availability.MissingClient)
        } catch (_: SecurityException) {
            diagnosis.copy(availability = Availability.LaunchFailed)
        }
    }
}
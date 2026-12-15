package br.com.jarvis.remote

import br.com.jarvis.desktop.Link
import br.com.jarvis.desktop.RemoteEndpoint
import br.com.jarvis.desktop.RemoteHost
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class RemoteDesktopEngineTest {
    private val endpoint = RemoteEndpoint("running", true, false, restricted = true)
    private val online = RemoteHost(Link.Online, "PC", "100.90.1.2", endpoint, endpoint)
    private var host = online
    private var installed = true
    private val opened = mutableListOf<String>()
    private val client = object : RemoteDesktopProvider {
        override val type = Provider.RustDesk
        override fun endpoint(host: RemoteHost) = host.rustDesk
        override fun available(address: String) = installed
        override fun open(address: String) { opened += address }
    }
    private val engine = RemoteDesktopEngine({ host }, listOf(client))
    private suspend fun connect() = engine.connect("pc", client.type) { true }.availability

    @Test fun rebootRequiresNewManualAction() = runTest {
        host = RemoteHost(Link.Offline)
        assertEquals(Availability.Offline, connect())
        host = online
        assertEquals(Availability.Ready, engine.diagnose("pc",client.type).availability)
        assertTrue(opened.isEmpty())
        assertEquals(Availability.Opened, connect())
        assertEquals(listOf(online.address), opened)
        assertFalse(endpoint.transport)
    }

    @Test fun rechecksAuthorizationAndForegroundAtLaunch() = runTest {
        assertEquals(Availability.Ready, engine.diagnose("pc",client.type).availability)
        for (link in listOf(Link.NoVpn, Link.Removed, Link.Identity, Link.Denied)) {
            host = online.copy(link = link)
            assertEquals(Availability.Offline, connect())
        }
        host = online.copy(address = "192.168.1.2")
        assertEquals(Availability.Offline, connect())
        host = online
        assertEquals(Availability.LaunchFailed, engine.connect("pc",client.type) { false }.availability)
        assertTrue(opened.isEmpty())
    }

    @Test fun failsClosedIfFirewallOrPeerIsUnverified() = runTest {
        host = online.copy(rustDesk = endpoint.copy(restricted = false, transport = true))
        assertEquals(Availability.Unverified, connect())
        assertTrue(opened.isEmpty())
    }

    @Test fun missingClientAndListenerPreventLaunch() = runTest {
        installed = false
        assertEquals(Availability.MissingClient, connect())
        installed = true
        host = online.copy(rustDesk = endpoint.copy(listening = false))
        assertEquals(Availability.NotListening, connect())
        host = online.copy(rustDesk = null)
        assertEquals(Availability.Unsupported, connect())
        assertTrue(opened.isEmpty())
    }
}
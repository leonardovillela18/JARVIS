package br.com.jarvis.desktop

import java.security.cert.CertificateException
import org.junit.Assert.*
import org.junit.Test

class ChannelTest {
    @Test fun dottedInputRequiredForPairing() {
        assertTrue(privateIp("100.80.10.20"))
        listOf("100801020", "100,80,10,20", "100.80.10.20.", "100.80.10.20/32", "100.80.10.20:48321")
            .forEach { assertFalse(privateIp(it)) }
    }

    @Test fun onlyCanonicalTailAddresses() {
        assertTrue(privateIp("100.64.0.1"))
        assertTrue(privateIp("100.127.255.254"))
        listOf("100.128.0.1", "100.63.1.1", "100.70.1.256", "100.070.1.1", "100.70.1",
            "192.168.1.1", "127.0.0.1", "host", "::1", "100.70.1.1:443").forEach { assertFalse(privateIp(it)) }
    }

    @Test fun fingerprintIsSha256() {
        assertEquals("BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD",
            pinOf("abc".toByteArray()))
    }

    @Test(expected = CertificateException::class)
    fun rejectsMissingCertificate() = PinnedServer("0".repeat(64)).checkServerTrusted(emptyArray(), "RSA")

    @Test fun pinIsBoundToServer() {
        val pin = pinOf("PC".toByteArray())
        assertTrue(matchesPin(pin.take(32), pin))
        assertTrue(matchesPin(pin, pin))
        assertFalse(matchesPin(pin.take(8), pin))
        assertFalse(matchesPin(pin, pinOf("outro".toByteArray())))
        assertFalse(matchesPin(pin, pin.take(32) + "0".repeat(32)))
    }
}

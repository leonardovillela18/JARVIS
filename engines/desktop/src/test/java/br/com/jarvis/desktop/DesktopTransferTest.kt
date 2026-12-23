package br.com.jarvis.desktop

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class DesktopTransferTest {
    private val bytes = ByteArray(145010) { it.toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
    private class Peer(val answer: (String, String) -> String): DesktopGateway {
        val verbs = mutableListOf<String>()
        override suspend fun targets() = emptyList<DesktopTarget>()
        override suspend fun request(id: String, action: String): DesktopReply {
            val verb = action.substringBefore('|')
            verbs += verb
            return DesktopReply(true, answer(verb, String(Base64.getUrlDecoder().decode(action.substringAfter('|')))))
        }
    }
    @Test fun upload() = runBlocking {
        val out = ByteArrayOutputStream()
        val peer = Peer { verb, arg -> when (verb) {
            "upload" -> "${"a".repeat(32)} 0 200000"
            "chunk" -> {
                assertEquals(out.size(), arg.split(" ")[1].toInt())
                out.write(Base64.getDecoder().decode(arg.substringAfterLast(' ')))
                out.size().toString()
            }
            else -> { assertTrue(arg.endsWith(hash)); hash }
        } }
        DesktopTransfer(peer, "pc").copy("docs/teste.pdf", input = bytes.inputStream()) { _, _ -> }
        assertArrayEquals(bytes, out.toByteArray())
        assertEquals(listOf("upload","chunk","chunk","chunk","finish"), peer.verbs)
    }
    @Test fun downloadAndRejectCorruption() = runBlocking {
        for (ok in listOf(true,false)) {
            val peer = Peer { verb, arg -> when (verb) {
                "download" -> "${"b".repeat(32)} ${bytes.size} 200000"
                "chunk" -> {
                    val start = arg.substringAfter(' ').toInt()
                    Base64.getEncoder().encodeToString(bytes.copyOfRange(start, minOf(start+65536,bytes.size)))
                }
                else -> if (ok) hash else "invalid"
            } }
            val output = ByteArrayOutputStream()
            val attempt = runCatching { DesktopTransfer(peer,"pc").copy("p/x.pdf", output=output) { _, _ -> } }
            assertEquals(ok, attempt.isSuccess)
            assertEquals(if (ok) "finish" else "cancel", peer.verbs.last())
            assertArrayEquals(bytes, output.toByteArray())
        }
    }
    @Test fun stopOnLossOrCancellation() = runBlocking {
        for (cause in listOf(CancellationException(), java.io.IOException())) {
            val peer = Peer { verb, _ -> if (verb=="chunk") throw cause else "${"c".repeat(32)} 0 200000" }
            val result = runCatching { DesktopTransfer(peer,"pc").copy("p/x.jpg", input=bytes.inputStream()) { _, _ -> } }
            assertTrue(result.exceptionOrNull()!!::class == cause::class)
            assertEquals(listOf("upload","chunk","cancel"), peer.verbs)
        }
    }
}

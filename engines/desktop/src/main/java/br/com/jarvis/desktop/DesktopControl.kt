package br.com.jarvis.desktop

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.*

fun desktopAction(verb: String, arg: String = ""): String {
    require(verb.matches(Regex("[a-z]{2,12}")))
    require(arg.length <= (if (verb == "chunk") 90000 else 2048) && arg.none { it.isISOControl() })
    return verb + "|" + Base64.getUrlEncoder().encodeToString(arg.toByteArray())
}

class TransferFailure(val reason: String) : Exception()

class DesktopTransfer(private val gateway: DesktopGateway, private val id: String) {
    private suspend fun send(verb: String, arg: String): String {
        val reply = gateway.request(id, desktopAction(verb, arg))
        if (!reply.ok) throw TransferFailure(reply.message)
        return reply.message
    }

    suspend fun copy(arg: String, input: InputStream? = null, output: OutputStream? = null,
                     capture: Boolean = false, progress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        require((input == null) != (output == null) && !(capture && input != null))
        val start = send(if (capture) "capture" else if (input != null) "upload" else "download", arg).split(' ')
        val key = start[0]
        require(key.matches(Regex("[0-9a-f]{32}")))
        var done = false
        try {
            val size = start[1].toLong()
            val limit = start[2].toLong()
            require(size in 0..limit && limit in 1..1073741824L)
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(65536)
            var offset = 0L
            while (true) {
                ensureActive()
                if (input != null) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(count > 0 && offset + count <= limit)
                    val encoded = Base64.getEncoder().encodeToString(buffer.copyOf(count))
                    check(send("chunk", "$key $offset $encoded").toLong() == offset + count)
                    digest.update(buffer, 0, count)
                    offset += count
                } else {
                    if (offset == size) break
                    val bytes = Base64.getDecoder().decode(send(if (capture) "frame" else "chunk", "$key $offset"))
                    require(bytes.size in 1..65536 && offset + bytes.size <= size)
                    output!!.write(bytes)
                    digest.update(bytes)
                    offset += bytes.size
                }
                progress(offset, size)
            }
            output?.flush()
            ensureActive()
            val hash = digest.digest().joinToString("") { "%02X".format(it) }
            check(send(if (capture) "verified" else "finish", "$key $hash") == hash)
            done = true
        } finally {
            if (!done) withContext(NonCancellable) {
                runCatching { send(if (capture) "discard" else "cancel", key) }
            }
        }
    }
}

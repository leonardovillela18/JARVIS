package br.com.jarvis.internet

import java.io.IOException
import java.io.InterruptedIOException
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response

internal data class WebResponse(val body: String, val mime: String, val cacheMillis: Long)

internal fun interface InternetTransport {
    suspend fun get(url: HttpUrl): WebResponse
}

private class BlockedHost : UnknownHostException()

internal class PublicHttpsTransport : InternetTransport {
    private val client = OkHttpClient.Builder()
        .dns { host ->
            Dns.SYSTEM.lookup(host).also { addresses ->
                if (addresses.isEmpty() || addresses.any { !InternetPolicy.publicIp(it) }) throw BlockedHost()
            }
        }
        .proxy(Proxy.NO_PROXY)
        .protocols(listOf(Protocol.HTTP_1_1))
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    override suspend fun get(url: HttpUrl): WebResponse = suspendCancellableCoroutine { waiting ->
        val call = client.newCall(Request.Builder().url(url)
            .header("User-Agent", "JARVIS-Android/0.1")
            .header("Accept", "application/json, text/html, text/plain, application/xml, text/xml")
            .build())
        waiting.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (waiting.isActive) waiting.resumeWithException(e.internetError())
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (!waiting.isActive) return
                        val result = it.consume()
                        if (waiting.isActive) waiting.resume(result)
                    }
                } catch (error: InternetException) {
                    if (waiting.isActive) waiting.resumeWithException(error)
                } catch (error: IOException) {
                    if (waiting.isActive) waiting.resumeWithException(error.internetError())
                }
            }
        })
    }

    private fun Response.consume(): WebResponse {
        when (code) {
            429 -> throw InternetException(InternetFailure.RateLimited, code)
            in 300..399 -> throw InternetException(InternetFailure.Redirect, code)
            404 -> throw InternetException(InternetFailure.NotFound, code)
        }
        if (!isSuccessful) throw InternetException(InternetFailure.Response, code)
        val payload = body ?: throw InternetException(InternetFailure.InvalidData)
        val mediaType = payload.contentType() ?: throw InternetException(InternetFailure.InvalidData)
        val mime = "${mediaType.type}/${mediaType.subtype}"
        if (mime !in setOf("text/html", "text/plain", "application/json", "application/xml", "text/xml") &&
            !mime.endsWith("+json")) {
            throw InternetException(InternetFailure.InvalidData)
        }
        val limit = 192 * 1024L
        val stream = payload.source()
        val sink = okio.Buffer()
        while (sink.size <= limit) {
            if (stream.read(sink, minOf(8192, limit + 1 - sink.size)) == -1L) break
        }
        if (sink.size > limit) throw InternetException(InternetFailure.InvalidData)
        val cache = cacheControl
        val cacheMillis = when {
            cache.noCache || cache.noStore || cache.isPrivate || header("Set-Cookie") != null || header("Vary") != null -> 0L
            cache.maxAgeSeconds >= 0 -> cache.maxAgeSeconds * 1000L
            else -> Long.MAX_VALUE
        }
        return WebResponse(sink.readString(mediaType.charset(Charsets.UTF_8) ?: Charsets.UTF_8), mime, cacheMillis)
    }

    private fun IOException.internetError() = InternetException(when (this) {
        is BlockedHost -> InternetFailure.BlockedAddress
        is InterruptedIOException -> InternetFailure.Timeout
        else -> InternetFailure.Connection
    })
}

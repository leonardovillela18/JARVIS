package br.com.jarvis.update

import android.net.Network
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal class ReleaseClient(private val repository: String) {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES)
        .build()

    suspend fun <T> read(asset: String, network: Network? = null, consume: (InputStream, Long, Call) -> T): T {
        val transport = if (network == null) client else client.newBuilder()
            .socketFactory(network.socketFactory)
            .dns(Dns { host -> network.getAllByName(host).toList() })
            .proxy(java.net.Proxy.NO_PROXY)
            .build()
        var url = "https://github.com/$repository/releases/$asset".toHttpUrl()
        repeat(5) {
            val reply = request(transport, url, consume)
            if (reply is Reply.Value) return reply.value
            val next = url.resolve((reply as Reply.Redirect).location) ?: throw InvalidUpdate()
            if (!allowedReleaseUrl(next, repository)) throw InvalidUpdate()
            url = next
        }
        throw InvalidUpdate()
    }

    private suspend fun <T> request(
        transport: OkHttpClient,
        url: HttpUrl,
        consume: (InputStream, Long, Call) -> T,
    ): Reply<T> = suspendCancellableCoroutine { continuation ->
        val call = transport.newCall(Request.Builder().url(url).build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val reply = response.use {
                        when (it.code) {
                            301, 302, 303, 307, 308 -> Reply.Redirect(it.header("Location") ?: throw InvalidUpdate())
                            200 -> Reply.Value(consume(it.body.byteStream(), it.body.contentLength(), call))
                            404 -> throw NoRelease()
                            403, 429 -> throw ReleaseUnavailable()
                            else -> throw IOException("HTTP ${it.code}")
                        }
                    }
                    continuation.resume(reply)
                } catch (error: Exception) {
                    continuation.resumeWithException(error)
                }
            }
        })
    }

    private sealed interface Reply<out T> {
        data class Redirect(val location: String) : Reply<Nothing>
        data class Value<T>(val value: T) : Reply<T>
    }
}

internal class NoRelease : IOException()
internal class ReleaseUnavailable : IOException()
internal class WifiRequired : IOException()

internal fun allowedReleaseUrl(url: HttpUrl, repository: String): Boolean {
    if (url.scheme != "https" || url.port != 443 || url.username.isNotEmpty() ||
        url.password.isNotEmpty() || url.fragment != null
    ) return false
    return when (url.host) {
        "github.com" -> url.encodedPath.startsWith("/$repository/releases/", ignoreCase = true) &&
            url.encodedPathSegments.none { '%' in it || '\\' in it }
        "release-assets.githubusercontent.com", "objects.githubusercontent.com" -> true
        else -> false
    }
}

internal fun Exception.isTemporaryNetworkError() = this is InterruptedIOException ||
    this is IOException && this !is NoRelease && this !is WifiRequired

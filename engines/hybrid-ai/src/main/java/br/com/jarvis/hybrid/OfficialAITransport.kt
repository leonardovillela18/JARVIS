package br.com.jarvis.hybrid

import br.com.jarvis.ai.AIError
import br.com.jarvis.ai.AIException
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal fun interface AITransport {
    suspend fun post(url: String, header: Pair<String, String>, payload: JsonObject): JsonObject
}

internal class OfficialAITransport : AITransport {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(60, TimeUnit.SECONDS).build()

    override suspend fun post(url: String, header: Pair<String, String>, payload: JsonObject): JsonObject =
        suspendCancellableCoroutine { continuation ->
            val request = Request.Builder().url(url).header(header.first, header.second)
                .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(AIException(AIError.ProviderUnavailable))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (!it.isSuccessful) throw AIException(when (it.code) {
                                400, 404 -> AIError.ProviderUnavailable
                                401, 403 -> AIError.ProviderAuthentication
                                402, 429 -> AIError.ProviderQuota
                                else -> AIError.ProviderUnavailable
                            })
                            val source = it.body.source()
                            if (source.request(256 * 1024L + 1)) throw AIException(AIError.ProviderUnavailable)
                            JsonParser.parseString(source.readUtf8()).asJsonObject
                        }
                    }
                    result.fold(continuation::resume) {
                        continuation.resumeWithException(it as? AIException ?: AIException(AIError.ProviderUnavailable))
                    }
                }
            })
        }
}

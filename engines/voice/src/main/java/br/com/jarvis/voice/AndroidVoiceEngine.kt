package br.com.jarvis.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AndroidVoiceEngine(context: Context) : VoiceEngine {
    private val app = context.applicationContext

    override suspend fun support(): VoiceSupport = withContext(Dispatchers.Main.immediate) {
        val system = runCatching { SpeechRecognizer.isRecognitionAvailable(app) }.getOrDefault(false)
        val offline = when {
            Build.VERSION.SDK_INT < 31 || !runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }.getOrDefault(false) ->
                OfflineRecognition.Unavailable
            Build.VERSION.SDK_INT < 33 -> OfflineRecognition.ServiceAvailable
            else -> checkInstalledLanguage()
        }
        VoiceSupport(offline, system)
    }

    override suspend fun recognize(
        route: RecognitionRoute,
        onListening: () -> Unit,
        onPartial: (String) -> Unit,
        onSpeechEnded: () -> Unit,
        hints: List<String>,
        timeoutMs: Long,
    ): String {
        var attempt = 0
        while (true) {
            var heard = false
            try {
                return once(route, onListening, onPartial, onSpeechEnded, hints, timeoutMs = timeoutMs) { heard = true }
            } catch (failure: VoiceException) {
                if (heard) throw failure
                kotlinx.coroutines.delay(retryDelay(failure.androidCode, attempt++) ?: throw failure)
            }
        }
    }

    /** Optional Android 13+ PCM input. Never fall back to a network route. */
    override suspend fun recorded(pcm: ByteArray): String? {
        if (Build.VERSION.SDK_INT < 33 || pcm.isEmpty()) return null
        return try {
            withTimeoutOrNull(6000) {
                val pipe = ParcelFileDescriptor.createPipe()
                pipe[0].use { source ->
                    pipe[1].use { sink ->
                        kotlinx.coroutines.coroutineScope {
                            val writer = launch(Dispatchers.IO) {
                                try {
                                    val fd = sink.fileDescriptor
                                    Os.fcntlInt(fd, OsConstants.F_SETFL, OsConstants.O_NONBLOCK)
                                    var offset = 0
                                    while (isActive && offset < pcm.size) {
                                        try {
                                            offset += Os.write(fd, pcm, offset, minOf(4096, pcm.size - offset))
                                        } catch (error: android.system.ErrnoException) {
                                            if (error.errno != OsConstants.EAGAIN) throw error
                                            delay(20)
                                        }
                                    }
                                } finally {
                                    sink.close()
                                }
                            }
                            try {
                                once(RecognitionRoute.OnDevice, {}, {}, {}, emptyList(), source) {}
                            } finally {
                                writer.cancel()
                            }
                        }
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    }

    /** Single test utterance without retries, hints, or delivery to the assistant. */
    suspend fun probe(route: RecognitionRoute, rms: (Float)->Unit, alternatives: (List<String>)->Unit): String =
        once(route, {}, {}, {}, emptyList(), timeoutMs=15000, rms=rms, alternatives=alternatives) {}

    private suspend fun once(
        route: RecognitionRoute, onListening: () -> Unit, onPartial: (String) -> Unit,
        onSpeechEnded: () -> Unit, hints: List<String>, source: ParcelFileDescriptor? = null,
        timeoutMs: Long = 30_000, rms: (Float)->Unit = {}, alternatives: (List<String>)->Unit = {}, heard: () -> Unit,
    ): String = withContext(Dispatchers.Main.immediate) {
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw VoiceException(VoiceFailure.Permission)
        }
        val recognizer = try {
            when (route) {
                RecognitionRoute.System -> SpeechRecognizer.createSpeechRecognizer(app)
                RecognitionRoute.OnDevice -> {
                    if (Build.VERSION.SDK_INT < 31) throw VoiceException(VoiceFailure.LocalUnavailable)
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
                }
            }
        } catch (error: UnsupportedOperationException) {
            throw VoiceException(VoiceFailure.Unavailable, error)
        } catch (error: RuntimeException) {
            throw VoiceException(VoiceFailure.Service, error)
        }
        val result = CompletableDeferred<String>()
        try {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (!result.isCompleted) onListening()
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    heard()
                    if (!result.isCompleted) partialResults.transcript()?.let(onPartial)
                }
                override fun onResults(results: Bundle?) {
                    if (result.isCompleted) return
                    heard()
                    try {
                        alternatives(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().take(5))
                        result.complete(Transcription.choose(
                            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty(),
                            results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES), hints))
                    } catch (failure: VoiceException) {
                        result.completeExceptionally(failure)
                    }
                }
                override fun onError(error: Int) {
                    result.completeExceptionally(VoiceException(error.reason(), androidCode = error))
                }
                override fun onBeginningOfSpeech() = heard()
                override fun onEndOfSpeech() {
                    if (!result.isCompleted) onSpeechEnded()
                }
                override fun onRmsChanged(rmsdB: Float) { if (!result.isCompleted && rmsdB.isFinite()) rms(rmsdB) }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer.startListening(request(route).apply {
                if (Build.VERSION.SDK_INT >= 33) {
                    if (source != null) {
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16000)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT)
                    }
                    val local = if (route == RecognitionRoute.OnDevice) hints else emptyList()
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS,
                        ArrayList((Transcription.terms + local).distinct().take(80)))
                }
            })
            withTimeoutOrNull(timeoutMs.coerceIn(1000, 60_000)) { result.await() } ?: throw VoiceException(VoiceFailure.Timeout)
        } catch (error: SecurityException) {
            throw VoiceException(VoiceFailure.Permission, error)
        } catch (error: CancellationException) {
            throw error
        } catch (error: RuntimeException) {
            throw VoiceException(VoiceFailure.Service, error)
        } finally {
            result.cancel()
            runCatching { recognizer.cancel() }
            runCatching { recognizer.destroy() }
        }
    }

    @android.annotation.TargetApi(33)
    private suspend fun checkInstalledLanguage(): OfflineRecognition {
        val recognizer = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
        } catch (_: RuntimeException) {
            return OfflineRecognition.Unavailable
        }
        val result = CompletableDeferred<OfflineRecognition>()
        return try {
            recognizer.checkRecognitionSupport(request(RecognitionRoute.OnDevice), app.mainExecutor,
                object : RecognitionSupportCallback {
                    override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                        val installed = recognitionSupport.installedOnDeviceLanguages.any {
                            it.replace('_', '-').equals(LANGUAGE, ignoreCase = true)
                        }
                        result.complete(if (installed) OfflineRecognition.Installed else OfflineRecognition.MissingLanguage)
                    }

                    override fun onError(error: Int) {
                        result.complete(
                            when (error) {
                                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> OfflineRecognition.MissingLanguage
                                else -> OfflineRecognition.ServiceAvailable
                            },
                        )
                    }
                },
            )
            withTimeoutOrNull(3000) { result.await() } ?: OfflineRecognition.ServiceAvailable
        } catch (error: CancellationException) {
            throw error
        } catch (_: RuntimeException) {
            OfflineRecognition.ServiceAvailable
        } finally {
            result.cancel()
            runCatching { recognizer.destroy() }
        }
    }

    private fun request(route: RecognitionRoute) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        if (route == RecognitionRoute.OnDevice) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
    }

    private fun Bundle?.transcript() =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf(String::isNotEmpty)

    private fun Int.reason() = when (this) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceFailure.Permission
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceFailure.NoSpeech
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> VoiceFailure.Language
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> VoiceFailure.Network
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> VoiceFailure.Disconnected
        SpeechRecognizer.ERROR_CLIENT -> VoiceFailure.Client
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceFailure.Busy
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> VoiceFailure.Limited
        SpeechRecognizer.ERROR_SERVER -> VoiceFailure.Server
        SpeechRecognizer.ERROR_AUDIO -> VoiceFailure.Audio
        else -> VoiceFailure.Service
    }

    private companion object {
        const val LANGUAGE = "pt-BR"
    }
}

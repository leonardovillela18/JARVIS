package br.com.jarvis.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
        val system = SpeechRecognizer.isRecognitionAvailable(app)
        val offline = when {
            Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(app) ->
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
                    if (!result.isCompleted) partialResults.transcript()?.let(onPartial)
                }
                override fun onResults(results: Bundle?) {
                    val text = results.transcript()
                    if (text == null) result.completeExceptionally(VoiceException(VoiceFailure.NoSpeech))
                    else result.complete(text)
                }
                override fun onError(error: Int) {
                    result.completeExceptionally(VoiceException(error.reason(), androidCode = error))
                }
                override fun onBeginningOfSpeech() = Unit
                override fun onEndOfSpeech() {
                    if (!result.isCompleted) onSpeechEnded()
                }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer.startListening(request(route).apply {
                putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, arrayListOf(
                    "abrir aplicativo", "abra o aplicativo", "abrir Instagram", "abra o Instagram",
                ))
            })
            withTimeoutOrNull(30_000) { result.await() } ?: throw VoiceException(VoiceFailure.Timeout)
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
        } catch (_: UnsupportedOperationException) {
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
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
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
        SpeechRecognizer.ERROR_AUDIO -> VoiceFailure.Audio
        else -> VoiceFailure.Service
    }

    private companion object {
        const val LANGUAGE = "pt-BR"
    }
}

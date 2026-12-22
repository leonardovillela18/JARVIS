package br.com.jarvis.speech

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AndroidSpeechEngine(context: Context) : SpeechEngine {
    private val app = context.applicationContext

    override suspend fun voices(): List<SpeechVoice> = withEngine {
        localVoices().map { SpeechVoice(it.name) }
    }

    override suspend fun speak(text: String, options: SpeechOptions, onStarted: () -> Unit) {
        if (text.isBlank()) return
        val audio = app.getSystemService(android.media.AudioManager::class.java)
        val loss = CompletableDeferred<Unit>()
        val request = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener { change ->
                if (change < 0) loss.complete(Unit)
            }.build()
        if (audio.requestAudioFocus(request) != android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            throw SpeechException(SpeechFailure.Playback)
        }
        try {
            kotlinx.coroutines.coroutineScope {
                val watch = launch {
                    loss.await()
                    throw SpeechException(SpeechFailure.Playback)
                }
                try {
                    playChunks(text, options, onStarted)
                } finally {
                    watch.cancel()
                }
            }
        } finally {
            audio.abandonAudioFocusRequest(request)
        }
    }

    private suspend fun playChunks(text: String, options: SpeechOptions, onStarted: () -> Unit) {
        withEngine {
            val voices = localVoices()
            val target = if (options.voiceId == null) voices.firstOrNull() else voices.find { it.name == options.voiceId }
            if (target == null) throw SpeechException(SpeechFailure.MissingVoice)
            if (setVoice(target) != TextToSpeech.SUCCESS ||
                setSpeechRate(options.rate) != TextToSpeech.SUCCESS ||
                setPitch(options.pitch) != TextToSpeech.SUCCESS
            ) throw SpeechException(SpeechFailure.Playback)

            setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            val limit = if (options.robotic) 300 else TextToSpeech.getMaxSpeechInputLength()
            for (chunk in speechChunks(text, limit)) {
                if (options.robotic) playRobot(chunk, onStarted) else play(chunk, onStarted)
            }
        }
    }

    private fun TextToSpeech.localVoices(): List<Voice> = voices.orEmpty()
        .filter {
            it.locale.language == "pt" && it.locale.country == "BR" &&
                !it.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }
        .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })

    private suspend fun TextToSpeech.playRobot(text: String, onStarted: () -> Unit) {
        val file = withContext(Dispatchers.IO) { File.createTempFile("jarvis-speech-", ".wav", app.cacheDir) }
        val done = CompletableDeferred<Boolean>()
        try {
            val id = UUID.randomUUID().toString()
            if (setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) = Unit
                override fun onDone(utteranceId: String) {
                    if (utteranceId == id) done.complete(true)
                }
                @Suppress("OVERRIDE_DEPRECATION")
                override fun onError(utteranceId: String) {
                    if (utteranceId == id) done.complete(false)
                }
            }) != TextToSpeech.SUCCESS || synthesizeToFile(text, null, file, id) != TextToSpeech.SUCCESS ||
                withTimeoutOrNull(30_000) { done.await() } != true
            ) throw SpeechException(SpeechFailure.Playback)
            if (!playRoboticWave(file, onStarted)) {
                setPitch(.7f)
                play(text, onStarted)
            }
        } finally {
            if (!done.isCompleted) stop()
            file.delete()
        }
    }

    private suspend fun TextToSpeech.play(text: String, onStarted: () -> Unit) {
        val id = UUID.randomUUID().toString()
        val started = CompletableDeferred<Boolean>()
        val finished = CompletableDeferred<Boolean>()
        if (setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {
                if (utteranceId == id) started.complete(true)
            }
            override fun onDone(utteranceId: String) = end(utteranceId, true)
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onError(utteranceId: String) = end(utteranceId, false)
            override fun onError(utteranceId: String, errorCode: Int) = end(utteranceId, false)
            override fun onStop(utteranceId: String, interrupted: Boolean) = end(utteranceId, false)
            private fun end(utteranceId: String, success: Boolean) {
                if (utteranceId == id) {
                    started.complete(false)
                    finished.complete(success)
                }
            }
        }) != TextToSpeech.SUCCESS || speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) {
            throw SpeechException(SpeechFailure.Playback)
        }
        val reachedStart = withTimeoutOrNull(15_000) { started.await() }
            ?: throw SpeechException(SpeechFailure.Playback)
        if (reachedStart) onStarted()
        if (withTimeoutOrNull(180_000) { finished.await() } != true) {
            throw SpeechException(SpeechFailure.Playback)
        }
    }

    private suspend fun <T> withEngine(action: suspend TextToSpeech.() -> T): T =
        withContext(Dispatchers.Main.immediate) {
            val ready = CompletableDeferred<Int>()
            val engine = TextToSpeech(app) { ready.complete(it) }
            try {
                if (withTimeoutOrNull(5000) { ready.await() } != TextToSpeech.SUCCESS) {
                    throw SpeechException(SpeechFailure.Unavailable)
                }
                engine.action()
            } finally {
                ready.cancel()
                try {
                    engine.stop()
                } finally {
                    engine.shutdown()
                }
            }
        }
}

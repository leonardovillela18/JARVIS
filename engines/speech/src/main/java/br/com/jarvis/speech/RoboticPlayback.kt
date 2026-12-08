package br.com.jarvis.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.sin

internal suspend fun playRoboticWave(file: File, onStarted: () -> Unit): Boolean = withContext(Dispatchers.IO) {
    try {
        RandomAccessFile(file, "r").use { wave ->
            val format = wave.readPcmFormat() ?: return@withContext false
            val channelMask = if (format.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val buffer = AudioTrack.getMinBufferSize(format.rate, channelMask, encoding)
            if (buffer <= 0) return@withContext false
            val track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(format.rate).setChannelMask(channelMask)
                    .setEncoding(encoding).build())
                .setBufferSizeInBytes(buffer).setTransferMode(AudioTrack.MODE_STREAM).build()
            try {
                if (track.state != AudioTrack.STATE_INITIALIZED) return@withContext false
                track.play()
                withContext(Dispatchers.Main.immediate) { onStarted() }
                val samples = ShortArray(2048)
                var written = 0
                while (written < format.samples) {
                    val count = minOf(samples.size, format.samples - written)
                    for (index in 0 until count) {
                        val position = (written + index) / format.channels
                        val carrier = sin(2 * PI * 42 * position / format.rate)
                        val input = java.lang.Short.reverseBytes(wave.readShort())
                        samples[index] = (input * (.65 + .35 * carrier)).toInt().toShort()
                    }
                    var offset = 0
                    while (offset < count) {
                        currentCoroutineContext().ensureActive()
                        val result = track.write(samples, offset, count - offset, AudioTrack.WRITE_NON_BLOCKING)
                        if (result < 0) throw SpeechException(SpeechFailure.Playback)
                        if (result == 0) delay(15)
                        offset += result
                    }
                    written += count
                }
                if (withTimeoutOrNull(5_000) {
                        while (track.playbackHeadPosition < written / format.channels) delay(15)
                        true
                    } != true
                ) throw SpeechException(SpeechFailure.Playback)
                true
            } finally {
                track.release()
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IOException) {
        throw SpeechException(SpeechFailure.Playback)
    } catch (_: IllegalArgumentException) {
        throw SpeechException(SpeechFailure.Playback)
    } catch (_: IllegalStateException) {
        throw SpeechException(SpeechFailure.Playback)
    }
}

private data class PcmFormat(val rate: Int, val channels: Int, val samples: Int)

private fun RandomAccessFile.readPcmFormat(): PcmFormat? {
    if (readInt() != 0x52494646) return null // RIFF
    readInt()
    if (readInt() != 0x57415645) return null // WAVE
    var rate = 0
    var channels = 0
    while (filePointer + 8 <= length()) {
        val tag = readInt()
        val bytes = Integer.reverseBytes(readInt())
        if (bytes < 0 || bytes > length() - filePointer) return null
        val next = filePointer + bytes + (bytes and 1)
        when (tag) {
            0x666d7420 -> { // fmt
                if (bytes < 16 || java.lang.Short.reverseBytes(readShort()).toInt() != 1) return null
                channels = java.lang.Short.reverseBytes(readShort()).toInt()
                rate = Integer.reverseBytes(readInt())
                skipBytes(6)
                if (java.lang.Short.reverseBytes(readShort()).toInt() != 16) return null
            }
            0x64617461 -> { // data
                if (rate !in 8_000..48_000 || channels !in 1..2 || bytes == 0 || bytes % (channels * 2) != 0) return null
                return PcmFormat(rate, channels, bytes / 2)
            }
        }
        seek(next)
    }
    return null
}

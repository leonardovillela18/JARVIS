package br.com.jarvis.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** Compares a spoken example locally. The profile is an activation shortcut, never authentication. */
class WakePhrase private constructor(private val examples: List<List<FloatArray>>, private val limit: Float) {
    fun matches(sample: List<FloatArray>): Boolean =
        examples.count { distance(it, sample) <= limit } >= 2

    companion object {
        const val EXAMPLE_COUNT = 3

        fun enroll(samples: List<List<FloatArray>>): WakePhrase? {
            if (samples.size != EXAMPLE_COUNT) return null
            val worst = maxOf(distance(samples[0], samples[1]), distance(samples[1], samples[2]),
                distance(samples[0], samples[2]))
            if (worst > .92f) return null
            return WakePhrase(samples, (worst * 1.25f).coerceIn(.45f, .95f))
        }
    }
}

private const val sampleRate = 16_000
private const val frameSize = 320
private val bands = intArrayOf(225, 350, 500, 675, 850, 1050, 1300, 1600, 1950, 2400, 3000, 3750)
private val filters = bands.map { (2 * cos(2 * PI * it / sampleRate)).toFloat() }
private val window = FloatArray(frameSize) { (.54 - .46 * cos(2 * PI * it / (frameSize - 1))).toFloat() }

/** Emits short speech segments as acoustic features. PCM stays in a single reusable frame. */
@SuppressLint("MissingPermission")
suspend fun listenForWakeSamples(accept: (List<FloatArray>) -> Boolean): Unit = withContext(Dispatchers.IO) {
    val format = AudioFormat.CHANNEL_IN_MONO
    val encoding = AudioFormat.ENCODING_PCM_16BIT
    val minimum = AudioRecord.getMinBufferSize(sampleRate, format, encoding)
    check(minimum > 0)
    val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, sampleRate, format, encoding,
        max(minimum, frameSize * 4))
    val frame = ShortArray(frameSize)
    val segment = mutableListOf<FloatArray>()
    var quiet = 0
    var noise = 20.0
    var filled = 0
    var silentFrames = 0
    try {
        check(recorder.state == AudioRecord.STATE_INITIALIZED)
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = recorder.read(frame, filled, frameSize - filled, AudioRecord.READ_BLOCKING)
            check(count >= 0)
            if (count == 0) {
                delay(10)
                continue
            }
            filled += count
            if (filled < frameSize) continue
            filled = 0
            val level = sqrt(frame.sumOf { it.toDouble() * it } / frameSize)
            silentFrames = if (level == 0.0) silentFrames + 1 else 0
            if (silentFrames >= 100) {
                check(recorder.activeRecordingConfiguration?.isClientSilenced != true)
            }
            val voiced = level > (noise * 2.5).coerceAtLeast(35.0)
            if (!voiced && segment.isEmpty()) noise = noise * .95 + level * .05
            if (voiced || segment.isNotEmpty()) {
                segment.add(features(frame))
                quiet = if (voiced) 0 else quiet + 1
            }
            if (quiet == 25 || segment.size >= 200) {
                val length = segment.size - quiet
                if (quiet == 25 && length in 15..170 && accept(segment.take(length))) break
                segment.clear()
                quiet = 0
            }
        }
    } finally {
        frame.fill(0)
        recorder.release()
    }
}

private fun features(frame: ShortArray): FloatArray {
    val values = FloatArray(filters.size) { index ->
        val coefficient = filters[index]
        var previous = 0f
        var older = 0f
        for (sample in frame.indices) {
            val value = frame[sample] * window[sample] + coefficient * previous - older
            older = previous
            previous = value
        }
        ln(max(1f, previous * previous + older * older - coefficient * previous * older))
    }
    val mean = values.average().toFloat()
    val scale = sqrt(values.sumOf { (it - mean).toDouble() * (it - mean) }.toFloat() / values.size)
        .coerceAtLeast(1f)
    for (index in values.indices) values[index] = (values[index] - mean) / scale
    return values
}

private fun distance(first: List<FloatArray>, second: List<FloatArray>): Float {
    if (first.isEmpty() || second.isEmpty() || max(first.size, second.size) > 1.6 * minOf(first.size, second.size)) {
        return Float.POSITIVE_INFINITY
    }
    var previous = FloatArray(second.size + 1) { Float.POSITIVE_INFINITY }
    var current = previous.copyOf()
    previous[0] = 0f
    first.forEachIndexed { index, left ->
        current.fill(Float.POSITIVE_INFINITY)
        second.forEachIndexed { position, right ->
            if (abs((index + 1f) / first.size - (position + 1f) / second.size) <= .20f) {
                val error = left.indices.sumOf { (left[it] - right[it]).toDouble().let { delta -> delta * delta } }
                current[position + 1] = (error / left.size).toFloat() +
                    minOf(previous[position], previous[position + 1], current[position])
            }
        }
        val swap = previous
        previous = current
        current = swap
    }
    return previous.last() * 2 / (first.size + second.size)
}

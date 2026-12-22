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
    fun matches(sample: List<FloatArray>, sensitivity: Float = 1f): Boolean =
        examples.count { distance(it, sample) <= limit * sensitivity.coerceIn(.8f, 1.15f) } >= 2

    // A partial acoustic match only admits an utterance to a second, lexical check.
    fun prefix(sample: List<FloatArray>, sensitivity: Float): Boolean {
        val length = examples.map { it.size }.sorted()[1]
        return listOf(100, 90, 110, 80, 120).any { percent ->
            val end = length * percent / 100
            end + 12 <= sample.size && matches(sample.take(end), sensitivity)
        }
    }

    fun encode(): ByteArray {
        val bytes = java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(bytes).use { out ->
            examples.forEach { frames ->
                out.writeInt(frames.size)
                frames.forEach { frame ->
                    require(frame.size == bands.size)
                    frame.forEach(out::writeFloat)
                }
            }
        }
        return bytes.toByteArray()
    }

    companion object {
        fun decode(bytes: ByteArray): WakePhrase = java.io.DataInputStream(bytes.inputStream()).use { input ->
            val examples = List(EXAMPLE_COUNT) {
                val size = input.readInt()
                require(size in 15..170)
                List(size) { FloatArray(bands.size) { input.readFloat().also { require(it.isFinite()) } } }
            }
            require(input.available() == 0)
            requireNotNull(enroll(examples))
        }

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
suspend fun listenForWakeSamples(
    noiseControl: Boolean = false, threshold: Double = 2.5,
    calibrate: Boolean = false,
    prefix: ((List<FloatArray>) -> Boolean)? = null,
    accept: (List<FloatArray>) -> Boolean,
): ByteArray? = withContext(Dispatchers.IO) {
    val format = AudioFormat.CHANNEL_IN_MONO
    val encoding = AudioFormat.ENCODING_PCM_16BIT
    val minimum = AudioRecord.getMinBufferSize(sampleRate, format, encoding)
    check(minimum > 0)
    val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, sampleRate, format, encoding,
        max(minimum, frameSize * 4))
    val frame = ShortArray(frameSize)
    val frameBytes = frameSize * 2
    val pcm = if (prefix != null) java.nio.ByteBuffer.allocate(300 * frameBytes)
        .order(java.nio.ByteOrder.LITTLE_ENDIAN) else null
    val segment = mutableListOf<FloatArray>()
    var quiet = 0
    var noise = 20.0
    var filled = 0
    var silentFrames = 0
    var baseline = if (calibrate) 35 else 0
    var emptyReads = 0
    var suppressor: android.media.audiofx.NoiseSuppressor? = null
    try {
        check(recorder.state == AudioRecord.STATE_INITIALIZED)
        if (noiseControl) {
            suppressor = runCatching { android.media.audiofx.NoiseSuppressor.create(recorder.audioSessionId) }.getOrNull()
            runCatching { suppressor?.setEnabled(true) }
        }
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = recorder.read(frame, filled, frameSize - filled, AudioRecord.READ_BLOCKING)
            check(count >= 0)
            if (count == 0) {
                check(++emptyReads < 100)
                delay(10)
                continue
            }
            emptyReads = 0
            filled += count
            if (filled < frameSize) continue
            filled = 0
            val level = sqrt(frame.sumOf { it.toDouble() * it } / frameSize)
            silentFrames = if (level == 0.0) silentFrames + 1 else 0
            if (silentFrames > 0 && silentFrames % 100 == 0) {
                check(recorder.activeRecordingConfiguration?.isClientSilenced != true)
            }
            if (baseline > 0) {
                baseline--
                noise = noise * .85 + level * .15
                continue
            }
            val voiced = level > (noise * threshold).coerceAtLeast(35.0)
            if (!voiced && segment.isEmpty()) noise = noise * .95 + level * .05
            if (voiced || segment.isNotEmpty()) {
                if (pcm != null) for (value in frame) pcm.putShort(value)
                segment.add(features(frame))
                quiet = if (voiced) 0 else quiet + 1
            }
            if (quiet == 25 || segment.size >= (if (pcm == null) 200 else 300)) {
                val length = segment.size - quiet
                if (quiet == 25 && length in 15..170 && accept(segment.take(length))) break
                if (quiet == 25 && pcm != null && prefix?.invoke(segment.take(length)) == true) {
                    return@withContext pcm.array().copyOf(pcm.position())
                }
                pcm?.clear()
                if (segment.size >= 200) noise = max(noise, level * .6)
                segment.clear()
                quiet = 0
            }
        }
        null
    } finally {
        pcm?.array()?.fill(0)
        frame.fill(0)
        runCatching { suppressor?.release() }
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

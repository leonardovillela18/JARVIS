package br.com.jarvis.vision

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class Controls(
    val open: Boolean = false,
    val front: Boolean = false,
    val torch: Boolean = false,
    val analyzing: Boolean = true,
    val survey: Boolean = false,
    val search: String? = null,
)

class VisionEngine {
    val queries = VisionQueryEngine(this)
    private val mutable = MutableStateFlow(Controls())
    val controls = mutable.asStateFlow()
    internal val status = MutableStateFlow<Int?>(null)
    internal val frames = MutableStateFlow<Frame?>(null)

    fun open() = mutable.update { it.copy(open = true, analyzing = true) }
    fun mode(survey: Boolean) = mutable.update { it.copy(survey = survey, analyzing = true) }
    fun search(label: String?) = mutable.update { it.copy(search = label, survey = false, analyzing = true) }
    fun close() {
        queries.cancel()
        mutable.value = Controls()
        frames.value = null
    }
    fun switchCamera() {
        queries.cancel()
        mutable.update { it.copy(front = !it.front, torch = false) }
        frames.value = null
    }
    fun torch(enabled: Boolean) = mutable.update { it.copy(torch = enabled && !it.front) }
    fun analyze(enabled: Boolean) {
        mutable.update { it.copy(analyzing = enabled) }
        frames.value = null
    }
    fun counts(): Map<String, Int>? = frames.value?.takeIf {
        controls.value.open && controls.value.analyzing && android.os.SystemClock.elapsedRealtime() - it.time < 2000
    }?.boxes?.groupingBy { it.label }?.eachCount()
}

internal data class Frame(val boxes: List<Box>, val time: Long, val fps: Float, val latency: Long, val gpu: Boolean)
internal data class Box(val label: String, val x: Float, val y: Float, val right: Float, val bottom: Float, val id: Int = 0, val confidence: Float? = null) {
    fun overlap(other: Box): Float {
        val w = minOf(right, other.right) - maxOf(x, other.x)
        val h = minOf(bottom, other.bottom) - maxOf(y, other.y)
        if (w <= 0 || h <= 0) return 0f
        val union = (right-x)*(bottom-y) + (other.right-other.x)*(other.bottom-other.y) - w*h
        return w*h / union
    }
}

internal class ObjectTrackingEngine {
    private var previous = emptyList<Box>()
    private var next = 1
    fun track(boxes: List<Box>): List<Box> {
        val available = previous.toMutableList()
        previous = boxes.map { box ->
            val match = available.filter { it.label == box.label }.maxByOrNull { box.overlap(it) }
                ?.takeIf { box.overlap(it) >= .3f }
            if (match != null) available.remove(match)
            box.copy(id = match?.id ?: next++)
        }
        return previous
    }
}

internal class VisionPerformanceMonitor {
    private var last = -1L
    var fps = 0f
        private set
    var latency = 0L
        private set
    fun accept(now: Long, economy: Boolean): Boolean {
        if (last >= 0 && now - last < maxOf(if (economy) 500L else 125L, latency * 5 / 4)) return false
        if (last >= 0) fps = 1000f / (now - last)
        last = now
        return true
    }
    fun finish(now: Long) { latency = now - last }
    fun width(economy: Boolean) = if (economy || latency > 180) 480 else 640
}

package br.com.jarvis.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock.elapsedRealtime
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions

internal class ObjectDetectionEngine(private val context: Context) : AutoCloseable {
    private var detector: ObjectDetector? = null
    var gpu = true
        private set
    private val labels = context.resources.getStringArray(R.array.vision_labels)

    private fun create() = ObjectDetector.createFromOptions(context,
        ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("vision.tflite")
                .setDelegate(if (gpu) Delegate.GPU else Delegate.CPU).build())
            .setScoreThreshold(.45f).setMaxResults(20).build())

    fun detect(bitmap: Bitmap): List<Triple<String, RectF, Float?>> {
        val image = BitmapImageBuilder(bitmap).build()
        try {
            val result = try {
                (detector ?: create().also { detector = it }).detect(image)
            } catch (e: RuntimeException) {
                if (!gpu) throw e
                gpu = false
                close()
                create().also { detector = it }.detect(image)
            }
            return result.detections().map { detection ->
                val category = detection.categories().first()
                Triple(labels.getOrNull(category.index()) ?: category.categoryName(), detection.boundingBox(), category.score())
            }
        } finally { image.close() }
    }

    override fun close() {
        detector?.close()
        detector = null
    }
}

internal class FaceDetectionEngine(context: Context) : AutoCloseable {
    private val label = context.getString(R.string.vision_face)
    private val detector = FaceDetection.getClient(FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build())
    fun detect(bitmap: Bitmap): List<Triple<String, RectF, Float?>> = Tasks.await(detector.process(InputImage.fromBitmap(bitmap, 0)))
        .map { Triple(label, RectF(it.boundingBox), null) }
    override fun close() = detector.close()
}

internal class FrameAnalyzer(
    context: Context,
    private val front: Boolean,
    private val publish: (Frame?, Int?) -> Unit,
) : ImageAnalysis.Analyzer, AutoCloseable {
    private val power = context.getSystemService(PowerManager::class.java)
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val objects = ObjectDetectionEngine(context)
    private val faces = FaceDetectionEngine(context)
    private val tracker = ObjectTrackingEngine()
    private val monitor = VisionPerformanceMonitor()
    private var lastPowerCheck = -5000L
    private var lowBattery = false

    override fun analyze(image: ImageProxy) {
        try {
            val started = elapsedRealtime()
            if (started - lastPowerCheck >= 5000) {
                lowBattery = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 0..15
                lastPowerCheck = started
            }
            val thermal = power.currentThermalStatus
            val economy = power.isPowerSaveMode || thermal >= PowerManager.THERMAL_STATUS_MODERATE || lowBattery
            if (!monitor.accept(started, economy)) return
            if (thermal >= PowerManager.THERMAL_STATUS_SEVERE) {
                publish(null, R.string.vision_hot)
                return
            }
            val crop = image.cropRect
            val scale = minOf(1f, monitor.width(economy).toFloat() / maxOf(crop.width(), crop.height()))
            val matrix = Matrix().apply {
                postScale(scale, scale)
                postRotate(image.imageInfo.rotationDegrees.toFloat())
            }
            val source = image.toBitmap()
            val bitmap = try {
                Bitmap.createBitmap(source, crop.left, crop.top, crop.width(), crop.height(), matrix, true)
            } catch (e: Exception) {
                source.recycle()
                throw e
            }
            if (source !== bitmap) source.recycle()
            try {
                val boxes = (objects.detect(bitmap) + faces.detect(bitmap)).map { (label, rect, confidence) ->
                    project(label, rect.left / bitmap.width, rect.top / bitmap.height,
                        rect.right / bitmap.width, rect.bottom / bitmap.height, front, confidence)
                }
                val now = elapsedRealtime()
                monitor.finish(now)
                publish(Frame(tracker.track(boxes), now, monitor.fps, monitor.latency, objects.gpu), null)
            } finally { bitmap.recycle() }
        } catch (_: LinkageError) {
            publish(null, R.string.vision_analysis_error)
        } catch (e: Exception) {
            if (e is InterruptedException) Thread.currentThread().interrupt()
            publish(null, R.string.vision_analysis_error)
        } finally { image.close() }
    }

    override fun close() {
        try { objects.close() } finally { faces.close() }
    }
}

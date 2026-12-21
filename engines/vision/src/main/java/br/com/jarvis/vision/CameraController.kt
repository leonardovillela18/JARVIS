package br.com.jarvis.vision

import android.annotation.SuppressLint
import android.content.Context
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executors

internal class CameraController(
    private val view: PreviewView,
    private val owner: LifecycleOwner,
    private val engine: VisionEngine,
    private val controls: Controls,
    private val ready: (Camera?) -> Unit,
) : AutoCloseable {
    private val context: Context = view.context.applicationContext
    private val worker = Executors.newSingleThreadExecutor()
    private val preview = Preview.Builder().build()
    private val analysis = ImageAnalysis.Builder()
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
            ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
        ).build()).build()
    private var provider: ProcessCameraProvider? = null
    private var analyzer: FrameAnalyzer? = null
    private var closed = false
    private var zoomVersion = 0
    private var validFrom = 0L

    fun zoom(camera: Camera, value: Float) {
        val version = ++zoomVersion
        validFrom = Long.MAX_VALUE
        engine.frames.value = null
        camera.cameraControl.setLinearZoom(value).addListener({
            if (!closed && version == zoomVersion) validFrom = android.os.SystemClock.elapsedRealtime()
        }, context.mainExecutor)
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (closed) return@addListener
            try {
                val cameras = future.get()
                provider = cameras
                val selector = if (controls.front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val rotation = view.display.rotation
                preview.targetRotation = rotation
                analysis.targetRotation = rotation
                preview.setSurfaceProvider(view.surfaceProvider)
                val group = UseCaseGroup.Builder().setViewPort(checkNotNull(view.viewPort)).addUseCase(preview)
                if (controls.analyzing) {
                    analysis.setAnalyzer(worker) { proxy ->
                        if (analyzer == null) {
                            try {
                                analyzer = FrameAnalyzer(context, controls.front, ::publish)
                            } catch (_: RuntimeException) {
                                publish(null, R.string.vision_analysis_error)
                                proxy.close()
                                return@setAnalyzer
                            }
                        }
                        analyzer!!.analyze(proxy)
                    }
                    group.addUseCase(analysis)
                }
                ready(cameras.bindToLifecycle(owner, selector, group.build()))
            } catch (_: Exception) { ready(null) }
        }, context.mainExecutor)
    }

    private fun publish(frame: Frame?, status: Int?) {
        context.mainExecutor.execute {
            if (frame != null && frame.time - frame.latency <= validFrom) return@execute
            val state = engine.controls.value
            if (!closed && state.open && state.analyzing && state.front == controls.front) {
                engine.status.value = status
                engine.frames.value = frame
            }
        }
    }

    override fun close() {
        closed = true
        engine.status.value = null
        engine.frames.value = null
        analysis.clearAnalyzer()
        provider?.unbind(preview, analysis)
        worker.execute { analyzer?.close() }
        worker.shutdown()
    }
}

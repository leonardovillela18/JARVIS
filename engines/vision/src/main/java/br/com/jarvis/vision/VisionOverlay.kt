package br.com.jarvis.vision

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Paint
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.roundToInt
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.*
import kotlinx.coroutines.delay

@Composable
fun VisionScreen(engine: VisionEngine, listening: Boolean, busy: Boolean,
                 ask: (String) -> Unit, voice: () -> Unit) {
    val controls by engine.controls.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LifecycleResumeEffect(engine) {
        allowed = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        resumed = true
        onPauseOrDispose {
            engine.queries.cancel()
            resumed = false
            engine.torch(false)
            engine.frames.value = null
        }
    }
    BackHandler { engine.close() }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!allowed) Column(Modifier.safeDrawingPadding().padding(20.dp)) {
            TextButton(onClick = engine::close) { Text(stringResource(R.string.vision_close)) }
            Text(stringResource(R.string.vision_privacy), color = Color.White)
            Button(onClick = { request.launch(Manifest.permission.CAMERA) }) {
                Text(stringResource(R.string.vision_allow))
            }
        } else if (resumed && controls.open) {
            CameraPanel(engine, controls, listening, voice)
            QueryPanel(engine.queries, busy, ask, voice)
        }
    }
}

@Composable
private fun CameraPanel(engine: VisionEngine, controls: Controls, listening: Boolean, voice: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var session by remember { mutableStateOf<CameraController?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var failed by remember { mutableStateOf(false) }
    var streaming by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(0f) }
    val status by engine.status.collectAsStateWithLifecycle()
    val frame by engine.frames.collectAsStateWithLifecycle()
    var rotation by remember { mutableIntStateOf(0) }
    DisposableEffect(view) {
        val displays = context.getSystemService(android.hardware.display.DisplayManager::class.java)
        val listener = object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) {
                view.display?.let { if (it.displayId == id) rotation = it.rotation }
            }
        }
        displays.registerDisplayListener(listener, null)
        onDispose { displays.unregisterDisplayListener(listener) }
    }
    DisposableEffect(owner, view, controls.front, controls.analyzing, size, rotation) {
        streaming = false
        camera = null
        failed = false
        zoom = 0f
        val controller = CameraController(view, owner, engine, controls) {
            camera = it
            failed = it == null
        }
        val observer = androidx.lifecycle.Observer<PreviewView.StreamState> {
            streaming = it == PreviewView.StreamState.STREAMING
            if (!streaming) engine.frames.value = null
        }
        view.previewStreamState.observe(owner, observer)
        session = controller
        if (size != IntSize.Zero) controller.start()
        onDispose {
            view.previewStreamState.removeObserver(observer)
            controller.close()
        }
    }
    LaunchedEffect(camera, controls.torch) {
        camera?.let {
            if (it.cameraInfo.hasFlashUnit()) it.cameraControl.enableTorch(controls.torch)
            else engine.torch(false)
        }
    }
    LaunchedEffect(frame) {
        val current = frame ?: return@LaunchedEffect
        delay((2000 - (SystemClock.elapsedRealtime() - current.time)).coerceAtLeast(1))
        engine.frames.compareAndSet(current, null)
    }
    val labels = stringArrayResource(R.array.vision_labels).toList()
    var picker by remember { mutableStateOf(false) }
    DisposableEffect(view, streaming, controls.front, rotation) {
        engine.queries.capture = if (streaming) ({ view.bitmap }) else null
        onDispose {
            engine.queries.capture = null
            engine.queries.cancel()
        }
    }
    val current = frame.takeIf { streaming && controls.analyzing }
    val boxes = visible(current?.boxes.orEmpty(), controls)
    val active = current != null
    val cameraText = stringResource(when {
        failed -> R.string.vision_error
        streaming -> R.string.vision_active
        else -> R.string.vision_wait
    })
    val aiText = when {
        !controls.analyzing -> stringResource(R.string.vision_paused)
        current == null -> stringResource(status ?: R.string.vision_pending)
        controls.survey && current.fps > 0 -> stringResource(R.string.vision_metrics,
            current.fps, current.latency, if (current.gpu) "GPU" else "CPU")
        else -> stringResource(R.string.vision_processing)
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView({ view }, Modifier.fillMaxSize().onSizeChanged {
            size = it
            rotation = view.display?.rotation ?: rotation
        })
        HudGlass(controls.survey, active)
        if (streaming && controls.analyzing) {
            key(controls.survey, controls.search, controls.front, rotation) {
                VisionOverlay(boxes, controls.survey)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
            val compact = maxHeight < 440.dp
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = engine::close) { HudText(stringResource(R.string.vision_close)) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { engine.mode(!controls.survey) }) {
                        AnimatedContent(controls.survey, label = "mode") {
                            HudText(stringResource(if (it) R.string.vision_survey else R.string.vision_normal) + " ⇄",
                                if (it) Amber else Ice)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = voice) {
                        Canvas(Modifier.size(9.dp)) {
                            if (listening) drawCircle(Amber) else drawCircle(Ice, style = Stroke(1.dp.toPx()))
                        }
                        Spacer(Modifier.width(5.dp))
                        HudText(stringResource(if (listening) R.string.vision_listening else R.string.vision_voice))
                    }
                }
                Row(Modifier.fillMaxWidth().background(Glass).padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    HudText(cameraText, Ice, Modifier.weight(1f))
                    if (active) Canvas(Modifier.size(12.dp)) {
                        drawArc(Ice, 10f, 270f, false, style = Stroke(2.dp.toPx()))
                    }
                    Spacer(Modifier.width(5.dp))
                    HudText(aiText, if (active) Color.White else Amber, Modifier.weight(1f, fill = false))
                }
            }
            AnimatedVisibility(controls.survey && active,
                Modifier.align(Alignment.CenterEnd), enter = fadeIn() + slideInHorizontally { it / 2 },
                exit = fadeOut()) {
                SurveyPanel(current, labels, compact)
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Glass, RoundedCornerShape(14.dp))) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picker = true }, modifier = Modifier.weight(1f)) {
                        val query = controls.search.takeUnless { controls.survey }
                        HudText(if (query == null) stringResource(R.string.vision_search)
                            else stringResource(R.string.vision_seeking, query), Ice)
                    }
                    val zoomLabel = stringResource(R.string.vision_zoom)
                    Slider(zoom, {
                        zoom = it
                        camera?.let { lens -> session?.zoom(lens, zoom) }
                    }, Modifier.weight(1f).semantics { contentDescription = zoomLabel }, enabled = streaming,
                        colors = SliderDefaults.colors(thumbColor = Ice, activeTrackColor = Ice))
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = engine::switchCamera) { HudText(stringResource(R.string.vision_switch)) }
                    TextButton(onClick = { engine.torch(!controls.torch) },
                        enabled = !controls.front && camera?.cameraInfo?.hasFlashUnit() == true) {
                        HudText(stringResource(if (controls.torch) R.string.vision_off else R.string.vision_torch),
                            if (controls.torch) Amber else LocalContentColor.current)
                    }
                    TextButton(onClick = { engine.analyze(!controls.analyzing) }) {
                        HudText(stringResource(if (controls.analyzing) R.string.vision_stop else R.string.vision_start))
                    }
                }
            }
        }
    }
    if (picker) {
        var filter by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { picker = false }, title = { Text(stringResource(R.string.vision_search)) },
            text = {
                Column {
                    OutlinedTextField(filter, { filter = it }, singleLine = true,
                        label = { Text(stringResource(R.string.vision_filter)) })
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(labels.distinct().filter { it != "objeto" && it.contains(filter.trim(), true) }.sorted()) { label ->
                            TextButton(onClick = { engine.search(label); picker = false }, Modifier.fillMaxWidth()) {
                                Text(label)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { engine.search(null); picker = false }) {
                Text(stringResource(R.string.vision_clear))
            } },
            dismissButton = { TextButton(onClick = { picker = false }) { Text(stringResource(R.string.vision_close)) } })
    }
}

private val Ice = Color(0xFF62E9FF)
private val Amber = Color(0xFFFFC469)
private val Glass = Color(0xD0091C29)

@Composable
private fun HudText(value: String, color: Color = Color.White, modifier: Modifier = Modifier) {
    Text(value, modifier, color, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
        lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SurveyPanel(frame: Frame?, labels: List<String>, compact: Boolean) {
    val history = remember { RecentLabels() }
    val recent = remember(frame) { frame?.let { history.update(it.boxes, it.time) }.orEmpty() }
    if (frame == null) return
    val counts = totals(frame.boxes, labels)
    Column(Modifier.width(122.dp).background(Glass, RoundedCornerShape(8.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf(R.string.vision_people to counts.people, R.string.vision_animals to counts.animals,
            R.string.vision_objects to counts.objects).forEach { (name, count) ->
            Row {
                HudText(stringResource(name), Ice, Modifier.weight(1f))
                HudText(count.toString())
            }
        }
        if (recent.isNotEmpty()) {
            HorizontalDivider(color = Ice.copy(alpha = .35f))
            HudText(stringResource(R.string.vision_recent), Amber)
            recent.take(if (compact) 1 else 3).forEach { HudText(it) }
        }
    }
}

@Composable
private fun HudGlass(survey: Boolean, active: Boolean) {
    val intensity by animateFloatAsState(if (survey) 1f else 0f, tween(380), label = "glass")
    val sweep = if (active) rememberInfiniteTransition(label = "scan").animateFloat(
        0f, 1f, infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Reverse), label = "phase")
    else null
    Canvas(Modifier.fillMaxSize()) {
        val phase = sweep?.value ?: 0f
        drawRect(Brush.verticalGradient(0f to Glass, .28f to Color.Transparent,
            .72f to Color.Transparent, 1f to Glass))
        val edge = 5.dp.toPx()
        val stroke = 1.5.dp.toPx()
        for (side in listOf(false, true)) {
            val x = if (side) size.width - edge else edge
            repeat(12) { i ->
                val y = size.height * (.3f + i * .034f)
                val color = if (i == (phase * 11).roundToInt() && survey) Amber else Ice
                drawLine(color.copy(alpha = .35f + intensity * .4f), Offset(x,y),
                    Offset(x,y + size.height * .018f), stroke)
            }
            val radius = 44.dp.toPx()
            drawArc(Ice.copy(alpha = .42f), (if (side) 150f else -30f) + phase * 8f, 52f,
                false, Offset(x-radius, center.y-radius), Size(radius*2, radius*2), style = Stroke(stroke))
        }
        if (intensity > 0 && active) {
            val y = size.height * (.12f + .76f * phase)
            val band = 46.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Ice.copy(alpha = .1f * intensity)), y-band, y),
                Offset(0f, y-band), Size(size.width, band))
            drawLine(Ice.copy(alpha = .48f * intensity), Offset(0f,y), Offset(size.width,y), stroke)
        }
    }
}

@Composable
internal fun VisionOverlay(boxes: List<Box>, survey: Boolean) {
    val positions = stringArrayResource(R.array.vision_positions)
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        typeface = android.graphics.Typeface.MONOSPACE
    } }
    val density = LocalDensity.current
    paint.textSize = with(density) { 12.sp.toPx() }
    val captions = boxes.associate { box ->
        box.id to if (survey || box.confidence == null) box.label else stringResource(
            R.string.vision_score, box.label, (box.confidence * 100).roundToInt(), positions[box.position])
    }
    val shown = remember { mutableStateMapOf<Int, Box>() }
    LaunchedEffect(boxes) {
        boxes.forEach { shown[it.id] = it }
    }
    val ids = boxes.map { it.id }.toSet()
    BoxWithConstraints(Modifier.fillMaxSize().semantics { contentDescription = captions.values.joinToString() }) {
        val viewportWidth = constraints.maxWidth.toFloat()
        val viewportHeight = constraints.maxHeight.toFloat()
        val pad = with(density) { 5.dp.toPx() }
        val height = paint.textSize + 2*pad
        val slots = mutableMapOf<Int, CaptionSlot>()
        val topInset = minOf(viewportHeight * .3f, with(density) { 114.dp.toPx() })
        val lowerEdge = viewportHeight - with(density) { 122.dp.toPx() }
        val rightEdge = viewportWidth - if (survey) with(density) { 140.dp.toPx() } else pad
        for (box in boxes.sortedByDescending { it.confidence ?: 0f }) {
            if (slots.size >= 5) break
            val width = paint.measureText(captions.getValue(box.id)) + 2*pad
            val candidate = placeCaption(box.right * viewportWidth, box.y * viewportHeight, width,
                height, pad, topInset, rightEdge, lowerEdge, slots.values)
            if (candidate != null) slots[box.id] = candidate
        }
        shown.values.toList().forEach { item ->
            key(item.id) {
                val present = item.id in ids
                val alpha = remember { Animatable(0f) }
                LaunchedEffect(present) {
                    alpha.animateTo(if (present) 1f else 0f, tween(140))
                    if (!present) shown.remove(item.id)
                }
                val caption = captions[item.id]
                val slot = slots[item.id]
                Canvas(Modifier.fillMaxSize()) {
                    val fade = alpha.value
                    val x = item.x * size.width
                    val y = item.y * size.height
                    val w = (item.right - item.x) * size.width
                    val h = (item.bottom - item.y) * size.height
                    if (w <= 0 || h <= 0) return@Canvas
                    val color = (if (item.confidence == null) Color.White else Ice).copy(alpha = fade)
                    val length = minOf(w*.24f, h*.24f, 18.dp.toPx()) * (.6f + .4f * fade)
                    val stroke = 2.dp.toPx()
                    for (sx in listOf(1,-1)) for (sy in listOf(1,-1)) {
                        val p = Offset(if (sx == 1) x else x+w, if (sy == 1) y else y+h)
                        drawLine(color, p, p + Offset(sx*length, 0f), stroke)
                        drawLine(color, p, p + Offset(0f, sy*length), stroke)
                    }
                    if (caption == null || slot == null) return@Canvas
                    val (left, top, width) = slot
                    val anchor = Offset(x+w, y)
                    drawLine(color, anchor, Offset(left + pad, top + height), 1.dp.toPx())
                    drawRect(Glass.copy(alpha = .9f * fade), Offset(left,top), Size(width,height))
                    drawLine(color, Offset(left,top), Offset(left,top+height), stroke)
                    paint.alpha = (fade*255).roundToInt()
                    drawContext.canvas.nativeCanvas.drawText(caption, left+pad, top+pad-paint.ascent(), paint)
                }
            }
        }
    }
}

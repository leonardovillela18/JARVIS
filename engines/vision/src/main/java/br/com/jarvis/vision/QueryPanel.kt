package br.com.jarvis.vision

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@Composable
internal fun BoxScope.QueryPanel(queries: VisionQueryEngine, busy: Boolean, ask: (String) -> Unit, voice: () -> Unit) {
    val snapshot by queries.session.collectAsStateWithLifecycle()
    val session = snapshot
    var editing by remember(session) { mutableStateOf(false) }
    var question by remember(session) { mutableStateOf("") }
    var authorized by remember(session) { mutableStateOf(false) }
    LaunchedEffect(session) {
        if (session?.stage == QueryStage.Result) {
            delay(if (session.photo == null) 5500 else 60_000)
            if (queries.session.value === session) queries.cancel()
        }
    }
    if (session == null && !editing) {
        FilledTonalButton(onClick = { editing = true }, enabled = !busy,
            modifier = Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(start = 16.dp, bottom = 100.dp)) {
            Text(stringResource(R.string.query_title))
        }
        return
    }
    if (session?.stage == QueryStage.Result && session.photo == null) {
        Surface(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp, 104.dp),
            color = Color(0xE6091C29)) {
            Text(session.reply?.answer.orEmpty(), Modifier.padding(10.dp), color = Color.White)
        }
        return
    }
    fun dismiss() {
        editing = false
        queries.cancel()
    }
    Dialog(onDismissRequest = ::dismiss, properties = DialogProperties(
        securePolicy = SecureFlagPolicy.SecureOn, dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(when (session?.stage) {
                    QueryStage.Local -> R.string.query_local
                    QueryStage.Review -> R.string.query_review
                    QueryStage.Sending -> R.string.query_sending
                    QueryStage.Result -> if (session.cloud) R.string.query_result else R.string.query_device
                    null -> R.string.query_title
                }), style = MaterialTheme.typography.titleMedium)
                if (session?.stage == QueryStage.Local || session?.stage == QueryStage.Sending)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                session?.photo?.let { photo ->
                    Box(Modifier.align(Alignment.CenterHorizontally).heightIn(max = 320.dp)
                        .aspectRatio(photo.width.toFloat() / photo.height)) {
                        Image(photo.asImageBitmap(), stringResource(R.string.query_photo), Modifier.fillMaxSize())
                        val markers = session.reply?.regions.orEmpty().mapIndexedNotNull { index, item -> item.marker(index) }
                        val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.WHITE
                            setShadowLayer(4f, 1f, 1f, android.graphics.Color.BLACK)
                        } }
                        Canvas(Modifier.fillMaxSize()) {
                            paint.textSize = 15.dp.toPx()
                            markers.forEach { box ->
                                drawRect(Color.Cyan, Offset(box.x * size.width, box.y * size.height),
                                    Size((box.right-box.x)*size.width, (box.bottom-box.y)*size.height),
                                    style = Stroke(2.dp.toPx()))
                                drawContext.canvas.nativeCanvas.drawText((box.id + 1).toString(),
                                    (box.x * size.width).coerceAtMost(size.width - 20.dp.toPx()),
                                    (box.y * size.height + paint.textSize).coerceAtMost(size.height), paint)
                            }
                        }
                    }
                }
                if (session != null) Text(session.question)
                session?.reply?.let { reply ->
                    Text(reply.answer)
                    if (session.document != null && session.photo != null) {
                        DocumentActions(queries, session.document, session.photo, session.barcode, busy, ask)
                    }
                    reply.regions.forEachIndexed { index, region ->
                        val number = if (region.marker(index) != null) "${index + 1}." else "•"
                        Text("$number ${region.name} — ${region.description}")
                    }
                }
                if (session?.stage == QueryStage.Review) {
                    Row {
                        Checkbox(authorized, { authorized = it })
                        Text(stringResource(R.string.query_consent), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { queries.approve(session) }, enabled = authorized) {
                        Text(stringResource(R.string.query_send))
                    }
                }
                if (editing) {
                    OutlinedTextField(question, { question = it.take(480) }, maxLines = 4,
                        label = { Text(stringResource(R.string.query_hint)) })
                    Button(onClick = { ask(question); editing = false }, enabled = !busy && question.isNotBlank()) {
                        Text(stringResource(R.string.query_title))
                    }
                } else if (session?.stage == QueryStage.Result) {
                    TextButton(onClick = { editing = true }, enabled = !busy) {
                        Text(stringResource(R.string.query_again))
                    }
                    TextButton(onClick = voice) { Text(stringResource(R.string.vision_voice)) }
                }
                TextButton(onClick = ::dismiss) {
                    Text(stringResource(if (session?.stage == QueryStage.Result) R.string.query_back else R.string.query_cancel))
                }
            }
        }
    }
}

package br.com.jarvis.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock.elapsedRealtime
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal enum class QueryStage { Local, Review, Sending, Result }

internal data class VisualSearchSession(
    val question: String,
    val stage: QueryStage = QueryStage.Local,
    val photo: Bitmap? = null,
    val reply: VisualReply? = null,
    val cloud: Boolean = false,
    val consent: PhotoApproval? = null,
    val jpeg: ByteArray? = null,
    val document: String? = null,
    val barcode: Boolean = false,
)

class VisionQueryEngine internal constructor(private val engine: VisionEngine) {
    internal val export = MutableStateFlow<Bitmap?>(null)
    fun clearExport() { export.value = null }
    var saveNote: (suspend (String) -> Unit)? = null
    var readText: (suspend (String) -> Unit)? = null
    private val state = MutableStateFlow<VisualSearchSession?>(null)
    internal val session = state.asStateFlow()
    private val budget = VisionBudget()
    internal var capture: (() -> Bitmap?)? = null
    private var task: Deferred<String>? = null

    internal fun approve(review: VisualSearchSession) {
        if (state.value === review) review.consent?.approve()
    }

    fun cancel() {
        if (task != null && state.value?.stage == QueryStage.Local && engine.controls.value.search != null)
            engine.search(null)
        task?.cancel()
        state.value = null
    }

    suspend fun ask(context: Context, question: String, provider: VisualProvider): String =
        withContext(Dispatchers.Main.immediate) {
            if (task != null || !engine.controls.value.open || capture == null)
                return@withContext context.getString(R.string.vision_needed)
            val previous = state.value?.takeIf { it.stage == QueryStage.Result && it.photo != null }
            val next = VisualSearchSession(question)
            state.value = next
            val work = async(start = CoroutineStart.LAZY) {
                try {
                    resolve(context, next, previous, provider)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    context.getString(R.string.query_failure)
                }
            }
            task = work
            try {
                val answer = work.await()
                if (state.value?.stage != QueryStage.Result) {
                    state.value = next.copy(stage = QueryStage.Result, reply = VisualReply(answer))
                }
                answer
            } catch (e: CancellationException) {
                state.value = null
                currentCoroutineContext().ensureActive()
                context.getString(R.string.query_cancelled)
            } finally {
                task = null
            }
        }

    private suspend fun resolve(context: Context, next: VisualSearchSession, previous: VisualSearchSession?,
                                provider: VisualProvider): String {
        val text = normalizeVisual(next.question)
        if (text.startsWith("cancelar busca") || text == "cancele a busca") {
            engine.search(null)
            return context.getString(R.string.query_cancelled)
        }
        if (Regex("^(?:quem (?:e|sao)|identifique (?:essa|esta|a) pessoa|reconheca (?:esse|este|o) rosto)\\b")
                .containsMatchIn(text)) return context.getString(R.string.query_identity)
        val labels = context.resources.getStringArray(R.array.vision_labels).toList()
        val match = VisualObjectMatcher(labels).match(text)
        if (match != null && previous == null) {
            engine.search(match.label)
            val found = withTimeoutOrNull(if (match.count) 1400L else 3500L) {
                engine.frames.filterNotNull().first { frame ->
                    elapsedRealtime() - frame.time < 900 && (match.count || frame.boxes.any { it.label == match.label })
                }
            }
            val filtered = found?.boxes?.filter { it.label == match.label }
            if (match.count) return if (filtered == null) context.getString(R.string.vision_pending)
                else context.getString(R.string.query_count, match.label, filtered.size)
            val best = filtered?.maxByOrNull { it.confidence ?: 0f }
                ?: return context.getString(if (engine.counts() == null) R.string.vision_pending else R.string.query_missing)
            val position = context.resources.getStringArray(R.array.query_locations)[best.position]
            return context.getString(R.string.query_found, match.label, position)
        }

        val code = Regex(".*(qr code|codigo de barras|codigo qr).*").matches(text)
        val ocr = code || Regex("^(leia|ler|transcreva|extraia o texto|o que esta escrito)\\b").containsMatchIn(text)
        if (!ocr && !provider.available()) return context.getString(R.string.query_configure)
        val source = previous?.photo ?: capture?.invoke() ?: return context.getString(R.string.vision_wait)
        val photo = withContext(Dispatchers.Default) {
            val factor = minOf(1f, 1280f / maxOf(source.width, source.height))
            Bitmap.createScaledBitmap(source, (source.width*factor).toInt(), (source.height*factor).toInt(), true)
        }
        if (code) {
            val result = withContext(Dispatchers.IO) {
                val scanner = com.google.mlkit.vision.barcode.BarcodeScanning.getClient()
                try {
                    Tasks.await(scanner.process(InputImage.fromBitmap(photo, 0))).firstNotNullOfOrNull { it.rawValue }
                } finally { scanner.close() }
            }
            val answer = result ?: context.getString(R.string.document_no_code)
            state.value = next.copy(stage = QueryStage.Result, photo = photo, reply = VisualReply(answer),
                document = result, barcode = true)
            return answer
        }
        if (ocr) {
            val result = withContext(Dispatchers.IO) {
                val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    Tasks.await(reader.process(InputImage.fromBitmap(photo, 0))).text.take(3000)
                } finally { reader.close() }
            }
            val answer = result.ifBlank { context.getString(R.string.query_no_text) }
            state.value = next.copy(stage = QueryStage.Result, photo = photo, reply = VisualReply(answer), document = result.takeIf { it.isNotBlank() })
            return answer
        }

        val jpeg = previous?.jpeg ?: withContext(Dispatchers.Default) {
            ByteArrayOutputStream().use {
                check(photo.compress(Bitmap.CompressFormat.JPEG, 85, it))
                it.toByteArray().also { data -> require(data.size in 1..1_000_000) }
            }
        }
        val preview = withContext(Dispatchers.Default) { checkNotNull(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)) }
        val prompt = if (previous == null) next.question else
            "Nesta mesma foto, a pergunta anterior foi: ${previous.question.takeLast(300)}\nAgora: ${next.question}"
        val consent = PhotoApproval()
        val review = next.copy(question = prompt, stage = QueryStage.Review, photo = preview,
            consent = consent, cloud = true, jpeg = jpeg)
        state.value = review
        val reply = consent.once {
            ensureCurrent(review)
            if (!budget.reserve(elapsedRealtime())) return@once VisualReply(context.getString(R.string.query_limit))
            state.value = review.copy(stage = QueryStage.Sending, consent = null)
            provider.analyze(prompt, jpeg)
        } ?: return context.getString(R.string.query_cancelled)
        currentCoroutineContext().ensureActive()
        if (state.value?.stage != QueryStage.Sending) return reply.answer
        state.value = review.copy(question = next.question, stage = QueryStage.Result, consent = null, reply = reply)
        return reply.answer
    }

    private suspend fun ensureCurrent(review: VisualSearchSession) {
        currentCoroutineContext().ensureActive()
        check(state.value === review && capture != null && engine.controls.value.open)
    }
}

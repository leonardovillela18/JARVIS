package br.com.jarvis

import android.content.Context
import br.com.jarvis.ai.AIProvider
import br.com.jarvis.hybrid.HybridAIEngine
import br.com.jarvis.vision.VisualProvider
import br.com.jarvis.vision.VisualRegion
import br.com.jarvis.vision.VisualReply
import br.com.jarvis.tool.ToolParameter
import br.com.jarvis.tool.ToolValue
import br.com.jarvis.tool.ToolDefinition
import br.com.jarvis.tool.ToolResult
import br.com.jarvis.tool.ToolStatus
import br.com.jarvis.vision.R
import br.com.jarvis.vision.VisionEngine

internal class VisionCommandHandler(private val context: Context, private val engine: VisionEngine,
                                    private val ai: HybridAIEngine) {
    private val provider = object : VisualProvider {
        override suspend fun available() = ai.options().provider == AIProvider.Gemini
        override suspend fun analyze(question: String, jpeg: ByteArray): VisualReply {
            val result = ai.analyzeImage(question, jpeg)
            return VisualReply(result.answer, result.objects.map { VisualRegion(it.name, it.description, it.bounds) })
        }
    }

    private suspend fun query(question: String): ToolResult {
        if (!engine.controls.value.open) return unavailable(R.string.vision_needed)
        kotlin.coroutines.coroutineContext[br.com.jarvis.tool.AppLaunchAnnouncement]?.let { announcement ->
            kotlinx.coroutines.withTimeoutOrNull(3500) { announcement.speak(context.getString(R.string.query_begin)) }
        }
        return ToolResult.success(engine.queries.ask(context, question, provider), reportVerbatim = true)
    }
    private fun result(id: Int) = ToolResult.success(context.getString(id))
    private fun unavailable(id: Int) = ToolResult(ToolStatus.Unavailable, context.getString(id))

    private fun tool(name: String, description: Int, requiresScanner: Boolean = true, confirm: Boolean = false, action: () -> ToolResult) =
        ToolDefinition(name, context.getString(description), localOnly = true, privateTurn = true,
            needsConfirmation = confirm) {
            if (requiresScanner && !engine.controls.value.open) unavailable(R.string.vision_needed) else action()
        }

    fun definitions() = listOf(
        *listOf("modoScannerAmbiental", "iniciarVarredura").map { name ->
            tool(name, R.string.vision_survey, requiresScanner = false, confirm = true) {
                engine.open()
                engine.mode(true)
                result(R.string.vision_survey)
            }
        }.toTypedArray(),
        tool("modoVisaoNormal", R.string.vision_normal) {
            engine.mode(false)
            result(R.string.vision_normal)
        },
        tool("contarPessoasVisiveis", R.string.vision_people) {
            val counts = engine.counts() ?: return@tool unavailable(R.string.vision_pending)
            val people = counts[context.resources.getStringArray(R.array.vision_labels).first()] ?: 0
            ToolResult.success(context.getString(R.string.vision_people_count, people))
        },
        ToolDefinition("consultarCenaVisual", context.getString(R.string.query_title),
            mapOf("pergunta" to ToolParameter.Text(context.getString(R.string.query_title), 480)),
            localOnly = true, privateTurn = true, timeoutMillis = 130_000L) {
            query((it.parameters.getValue("pergunta") as ToolValue.Text).value)
        },
        ToolDefinition("buscarObjetoVisual", context.getString(R.string.vision_search),
            mapOf("objeto" to ToolParameter.Text(context.getString(R.string.vision_search), 40)),
            localOnly = true, privateTurn = true, timeoutMillis = 130_000L) { call ->
            if (!engine.controls.value.open) return@ToolDefinition unavailable(R.string.vision_needed)
            val noun = (call.parameters.getValue("objeto") as ToolValue.Text).value
            query("procure $noun na imagem")
        },
        tool("abrirScannerVisual", R.string.vision_privacy, requiresScanner = false, confirm = true) {
            engine.open()
            result(R.string.vision_ready)
        },
        tool("fecharScannerVisual", R.string.vision_close, requiresScanner = false) {
            engine.close()
            result(R.string.vision_closed)
        },
        tool("alternarCamera", R.string.vision_switch) {
            engine.switchCamera()
            result(R.string.vision_changed)
        },
        tool("ativarLanternaCamera", R.string.vision_torch) {
            if (engine.controls.value.front) unavailable(R.string.vision_error)
            else {
                engine.torch(true)
                result(R.string.vision_light)
            }
        },
        tool("consultarObjetosVisiveis", R.string.vision_title) {
            val counts = engine.counts() ?: return@tool unavailable(R.string.vision_pending)
            if (counts.isEmpty()) result(R.string.vision_empty)
            else ToolResult.success(counts.entries.joinToString { "${it.key} × ${it.value}" })
        },
        tool("contarObjetos", R.string.vision_title) {
            val counts = engine.counts() ?: return@tool unavailable(R.string.vision_pending)
            val total = (counts - context.getString(R.string.vision_face)).values.sum()
            ToolResult.success(context.getString(R.string.vision_count, total))
        },
        tool("iniciarAnaliseAmbiente", R.string.vision_privacy, requiresScanner = false, confirm = true) {
            engine.open()
            result(R.string.vision_ready)
        },
        tool("pararAnaliseAmbiente", R.string.vision_stop) {
            engine.analyze(false)
            result(R.string.vision_paused)
        },
    )
}

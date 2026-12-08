package br.com.jarvis.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.pytorch.executorch.ExecutorchRuntimeException
import org.pytorch.executorch.extension.llm.LlmCallback
import org.pytorch.executorch.extension.llm.LlmGenerationConfig
import org.pytorch.executorch.extension.llm.LlmModule
import org.pytorch.executorch.extension.llm.LlmModuleConfig

class ExecuTorchAIEngine(context: Context, private val models: ModelManager) : AIEngine {
    private val activityManager = context.getSystemService(ActivityManager::class.java)

    override fun generate(request: ChatRequest) = channelFlow {
        val active = ActiveGeneration()
        val stopOnCancellation = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                active.stop()
            }
        }

        try {
            withContext(Dispatchers.IO) {
                if (!Process.is64Bit() || Build.SUPPORTED_64_BIT_ABIS.none { it == "arm64-v8a" || it == "x86_64" }) {
                    throw AIException(AIError.UnsupportedDevice)
                }
                models.withModel(request.modelId) { model, files ->
                    val before = memory()
                    val required = files.program.length() + model.memoryOverheadMiB * 1024 * 1024
                    if (before.lowMemory || before.availMem - before.threshold < required) {
                        throw AIException(AIError.LowMemory)
                    }

                    val tokenizer = LlamaTokenCounter.load(files.tokenizer)
                    val prompt = LlamaPrompt.build(request, tokenizer::count)
                    currentCoroutineContext().ensureActive()
                    val loading = SystemClock.elapsedRealtime()
                    val config = LlmModuleConfig.create()
                        .modulePath(files.program.absolutePath)
                        .tokenizerPath(files.tokenizer.absolutePath)
                        .modelType(LlmModuleConfig.MODEL_TYPE_TEXT)
                        .loadMode(LlmModuleConfig.LOAD_MODE_MMAP)
                        .build()
                    val metrics = LlmModule(config).use { module ->
                        module.load()
                        val loadMillis = SystemClock.elapsedRealtime() - loading
                        val worker = currentCoroutineContext()
                        worker.ensureActive()
                        if (memory().lowMemory) throw AIException(AIError.LowMemory)

                        val generation = LlmGenerationConfig.create()
                            .echo(false)
                            .temperature(request.temperature)
                            // 1.5.1 forwards seqLen to JNI but ignores maxNewTokens.
                            .seqLen(prompt.tokens + request.maxNewTokens)
                            .build()
                        val started = SystemClock.elapsedRealtime()
                        var firstText: Long? = null
                        var nativeStats: JSONObject? = null
                        var chunks = 0

                        active.attach(module)
                        try {
                            worker.ensureActive()
                            module.generate(prompt.text, generation, object : LlmCallback {
                                override fun onResult(result: String) {
                                    if (!worker.isActive) {
                                        active.stop()
                                        return
                                    }
                                    if (result.isEmpty() || result in endMarkers) return
                                    if (chunks >= request.maxNewTokens) {
                                        active.stop()
                                        return
                                    }
                                    chunks++
                                    if (firstText == null) firstText = SystemClock.elapsedRealtime() - started
                                    if (trySend(GenerationEvent.Text(result)).isFailure) active.stop()
                                }

                                override fun onStats(stats: String) {
                                    nativeStats = runCatching { JSONObject(stats) }.getOrNull()
                                }
                            })
                        } finally {
                            active.detach()
                        }
                        worker.ensureActive()
                        GenerationMetrics(
                            loadMillis = loadMillis,
                            firstTextMillis = firstText,
                            generationMillis = SystemClock.elapsedRealtime() - started,
                            promptTokens = nativeStats?.optInt("prompt_tokens", -1)?.takeIf { it >= 0 },
                            generatedTokens = nativeStats?.optInt("generated_tokens", -1)?.takeIf { it >= 0 },
                            decodeTokensPerSecond = nativeStats?.optDouble("decode_token_per_sec")?.takeIf { it.isFinite() },
                            availableRamBeforeBytes = before.availMem,
                            availableRamAfterBytes = memory().availMem,
                            discardedTurns = prompt.discardedTurns,
                        )
                    }
                    send(GenerationEvent.Completed(metrics))
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: AIException) {
            throw error
        } catch (error: OutOfMemoryError) {
            throw AIException(AIError.LowMemory, error)
        } catch (error: LinkageError) {
            throw AIException(AIError.UnsupportedDevice, error)
        } catch (error: ExecutorchRuntimeException) {
            val reason = when (error.errorCode) {
                ExecutorchRuntimeException.MEMORY_ALLOCATION_FAILED,
                ExecutorchRuntimeException.DELEGATE_MEMORY_ALLOCATION_FAILED,
                ExecutorchRuntimeException.OUT_OF_RESOURCES -> AIError.LowMemory
                ExecutorchRuntimeException.INVALID_PROGRAM,
                ExecutorchRuntimeException.INVALID_EXTERNAL_DATA,
                ExecutorchRuntimeException.DELEGATE_INVALID_COMPATIBILITY,
                ExecutorchRuntimeException.OPERATOR_MISSING -> AIError.InvalidArtifact
                else -> AIError.Runtime
            }
            throw AIException(reason, error)
        } catch (error: Exception) {
            throw AIException(AIError.Runtime, error)
        } finally {
            stopOnCancellation.cancel()
        }
    }.buffer(Channel.UNLIMITED)

    private fun memory() = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)

    // The upstream stop() can run concurrently with generation, but not with close().
    private class ActiveGeneration {
        private var module: LlmModule? = null

        @Synchronized fun attach(value: LlmModule) { module = value }
        @Synchronized fun detach() { module = null }
        @Synchronized fun stop() { module?.stop() }
    }

    private companion object {
        val endMarkers = setOf("<|eot_id|>", "<|end_of_text|>", "<|eom_id|>")
    }
}

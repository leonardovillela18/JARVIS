package br.com.jarvis.ai

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class LlamaModel(
    val id: String,
    val displayName: String,
    val accessPage: String,
    internal val memoryOverheadMiB: Long,
) {
    OneB("llama32-1b", "Llama 3.2 1B Instruct · INT4",
        "https://huggingface.co/meta-llama/Llama-3.2-1B-Instruct-SpinQuant_INT4_EO8", 768),
    ThreeB("llama32-3b", "Llama 3.2 3B Instruct · INT4",
        "https://huggingface.co/meta-llama/Llama-3.2-3B-Instruct-SpinQuant_INT4_EO8", 1280),
}

class ModelManager(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val root = File(context.noBackupFilesDir, "ai-models")
    private val mutex = Mutex()

    suspend fun installed(): Set<LlamaModel> = withContext(Dispatchers.IO) {
        LlamaModel.entries.filter { files(root.resolve(it.id)).let { pair ->
            pair.program.isFile && pair.tokenizer.isFile
        } }.toSet()
    }

    suspend fun import(model: LlamaModel, program: Uri, tokenizer: Uri) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val destination = root.resolve(model.id)
            if (destination.exists()) throw AIException(AIError.AlreadyInstalled)
            try {
                Files.createDirectories(root.toPath())
                // An interrupted import never becomes an installed model.
                root.listFiles { file -> file.name.startsWith(".import-") }
                    ?.forEach { it.deleteRecursively() }
                val staging = Files.createTempDirectory(root.toPath(), ".import-").toFile()
                try {
                    val files = files(staging)
                    copy(tokenizer, files.tokenizer, 8L * 1024 * 1024)
                    LlamaTokenCounter.load(files.tokenizer)
                    copy(program, files.program, 4L * 1024 * 1024 * 1024)
                    RandomAccessFile(files.program, "r").use {
                        if (it.length() < 8) throw AIException(AIError.InvalidArtifact)
                        it.seek(4)
                        if (it.readInt() != 0x45543132) throw AIException(AIError.InvalidArtifact)
                    }
                    currentCoroutineContext().ensureActive()
                    Files.move(staging.toPath(), destination.toPath(), ATOMIC_MOVE)
                } finally {
                    staging.deleteRecursively()
                }
            } catch (error: IOException) {
                throw AIException(AIError.Storage, error)
            } catch (error: SecurityException) {
                throw AIException(AIError.Storage, error)
            }
        }
        Unit
    }

    suspend fun remove(model: LlamaModel) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val directory = root.resolve(model.id)
            if (directory.exists() && !directory.deleteRecursively()) throw AIException(AIError.Storage)
        }
    }

    internal suspend fun <T> withModel(id: String, use: suspend (LlamaModel, ModelFiles) -> T): T =
        mutex.withLock {
            val spec = LlamaModel.entries.firstOrNull { it.id == id } ?: throw AIException(AIError.ModelMissing)
            val pair = files(root.resolve(spec.id))
            if (!pair.program.isFile || !pair.tokenizer.isFile) throw AIException(AIError.ModelMissing)
            use(spec, pair)
        }

    private fun files(directory: File) = ModelFiles(directory.resolve("model.pte"), directory.resolve("tokenizer.model"))

    private suspend fun copy(source: Uri, target: File, maximum: Long) {
        if (source.scheme != "content") throw AIException(AIError.InvalidArtifact)
        val knownSize = resolver.openAssetFileDescriptor(source, "r")?.use { it.length } ?: -1
        if (knownSize > maximum) throw AIException(AIError.InvalidArtifact)
        if (knownSize > target.parentFile!!.usableSpace) throw AIException(AIError.Storage)
        val input = resolver.openInputStream(source) ?: throw AIException(AIError.Storage)
        input.use { stream ->
            target.outputStream().buffered().use { output ->
                val buffer = ByteArray(256 * 1024)
                var size = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = stream.read(buffer)
                    if (read < 0) break
                    size += read
                    if (size > maximum) throw AIException(AIError.InvalidArtifact)
                    output.write(buffer, 0, read)
                }
            }
        }
    }
}

internal data class ModelFiles(val program: File, val tokenizer: File)

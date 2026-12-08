package br.com.jarvis.memory

import java.io.OutputStream
import kotlinx.coroutines.flow.Flow

enum class MemoryKind { Conversation, ShortTerm, LongTerm, Preference, Authorized, ToolHistory }

data class MemoryItem(
    val id: String,
    val kind: MemoryKind,
    val title: String,
    val text: String,
    val updatedAt: Long,
    val recall: Boolean,
    val expiresAt: Long? = null,
)

data class MemoryMatch(val title: String, val text: String)

/** A future local embedding implementation can supply the same bounded, authorized matches. */
fun interface MemoryRetriever {
    suspend fun retrieve(query: String): List<MemoryMatch>
}

interface MemoryEngine {
    fun observe(kind: MemoryKind, limit: Int): Flow<List<MemoryItem>>
    suspend fun recordTurn(user: String, assistant: String, carryContext: Boolean): Boolean
    suspend fun recordTool(name: String, status: String)
    suspend fun saveMemory(id: String?, kind: MemoryKind, title: String, text: String, recall: Boolean)
    suspend fun deleteMemory(id: String)
    suspend fun clearConversation()
    suspend fun export(kind: MemoryKind, destination: () -> OutputStream)
}

enum class MemoryFailure { Credential, Invalid, Duplicate, Missing }

class MemoryException(val reason: MemoryFailure) : Exception(reason.name)

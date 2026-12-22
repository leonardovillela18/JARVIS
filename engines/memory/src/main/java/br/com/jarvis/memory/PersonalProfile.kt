package br.com.jarvis.memory

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface ProfileRepository {
    val values: kotlinx.coroutines.flow.Flow<Map<String, String>>
    suspend fun set(key: String, value: String?)
}

class PersonalProfile(private val memory: MemoryEngine) : ProfileRepository {
    private val lock = Mutex()
    private val prefix = "Perfil pessoal · "
    private val rows = memory.observe(MemoryKind.Preference, 200).map { list ->
        list.filter { !it.recall && it.title.startsWith(prefix) }
    }
    override val values = rows.map { list -> list.associate { it.title.removePrefix(prefix) to it.text } }
    override suspend fun set(key: String, value: String?) = lock.withLock {
        require(key.isNotBlank() && key.length <= 70)
        val prior = rows.first().singleOrNull { it.title == prefix + key }
        if (value == null) {
            if (prior != null) memory.deleteMemory(prior.id)
        } else memory.saveMemory(prior?.id, MemoryKind.Preference, prefix + key, value.trim(), false)
    }
}

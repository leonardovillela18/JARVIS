package br.com.jarvis.memory

import kotlinx.coroutines.flow.Flow

interface MemoryRepository {
    val introductionAcknowledged: Flow<Boolean>
    val accentColor: Flow<String?>

    suspend fun acknowledgeIntroduction()
    suspend fun setAccentColor(color: String)
}

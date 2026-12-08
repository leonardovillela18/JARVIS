package br.com.jarvis.memory

import kotlinx.coroutines.flow.Flow

interface MemoryRepository {
    val introductionAcknowledged: Flow<Boolean>

    suspend fun acknowledgeIntroduction()
}

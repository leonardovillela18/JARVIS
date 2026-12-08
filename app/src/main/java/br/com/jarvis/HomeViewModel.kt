package br.com.jarvis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.jarvis.memory.MemoryRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

enum class HomeState { Loading, Introduction, Home, MemoryError }

class HomeViewModel(private val memory: MemoryRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(HomeState.Loading)
    val state = mutableState.asStateFlow()

    private var observation: Job? = null
    private var acknowledgement: Job? = null

    init {
        load()
    }

    fun load() {
        observation?.cancel()
        mutableState.value = HomeState.Loading
        observation = viewModelScope.launch {
            memory.introductionAcknowledged
                .catch { mutableState.value = HomeState.MemoryError }
                .collect { acknowledged ->
                    mutableState.value = if (acknowledged) HomeState.Home else HomeState.Introduction
                }
        }
    }

    fun continueToHome() {
        if (mutableState.value != HomeState.Introduction || acknowledgement?.isActive == true) return
        acknowledgement = viewModelScope.launch {
            try {
                memory.acknowledgeIntroduction()
            } catch (_: android.database.sqlite.SQLiteException) {
                mutableState.value = HomeState.MemoryError
            }
        }
    }
}

package br.com.jarvis

import androidx.lifecycle.viewModelScope
import br.com.jarvis.memory.MemoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @Test
    fun opensIntroductionOnFirstLaunchAndHomeOnSubsequentLaunch() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val memory = InMemoryRepository()
        val firstLaunch = HomeViewModel(memory)
        try {
            assertEquals(HomeState.Loading, firstLaunch.state.value)
            runCurrent()
            assertEquals(HomeState.Introduction, firstLaunch.state.value)

            firstLaunch.continueToHome()
            runCurrent()
            assertEquals(HomeState.Home, firstLaunch.state.value)

            val nextLaunch = HomeViewModel(memory)
            try {
                runCurrent()
                assertEquals(HomeState.Home, nextLaunch.state.value)
            } finally {
                nextLaunch.viewModelScope.cancel()
            }
        } finally {
            firstLaunch.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun latestAccentIsSavedAndRestoredByAnotherViewModel() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val memory = InMemoryRepository()
        val first = HomeViewModel(memory)
        val next = HomeViewModel(memory)
        val observer = backgroundScope.launch { next.accentColor.collect {} }
        try {
            first.selectAccentColor("orange")
            first.selectAccentColor("purple")
            runCurrent()
            assertEquals("purple", memory.accentColor.value)
            assertEquals("purple", next.accentColor.value)
        } finally {
            observer.cancel()
            first.viewModelScope.cancel()
            next.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    private class InMemoryRepository : MemoryRepository {
        override val introductionAcknowledged = MutableStateFlow(false)
        override val accentColor = MutableStateFlow<String?>(null)

        override suspend fun setAccentColor(color: String) {
            accentColor.value = color
        }

        override suspend fun acknowledgeIntroduction() {
            introductionAcknowledged.value = true
        }
    }
}

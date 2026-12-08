package br.com.jarvis

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.jarvis.memory.MemoryEngine
import br.com.jarvis.memory.MemoryException
import br.com.jarvis.memory.MemoryFailure
import br.com.jarvis.memory.MemoryItem
import br.com.jarvis.memory.MemoryKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MemoryState(
    val kind: MemoryKind = MemoryKind.LongTerm,
    val entries: List<MemoryItem> = emptyList(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val problem: MemoryFailure? = null,
    val storageError: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryViewModel(private val memory: MemoryEngine, private val resolver: ContentResolver) : ViewModel() {
    private data class Selection(val kind: MemoryKind, val limit: Int = 40, val refresh: Int = 0)
    private val selection = MutableStateFlow(Selection(MemoryKind.LongTerm))
    private val mutableState = MutableStateFlow(MemoryState())
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            selection.flatMapLatest { filter ->
                memory.observe(filter.kind, filter.limit).catch {
                    mutableState.update { it.copy(storageError = true, loading = false) }
                }
            }.collect { entries ->
                mutableState.update { it.copy(entries = entries, loading = false) }
            }
        }
    }

    fun select(kind: MemoryKind) {
        if (state.value.busy || kind == state.value.kind) return
        mutableState.value = MemoryState(kind = kind)
        selection.value = Selection(kind)
    }

    fun loadMore() {
        selection.update { it.copy(limit = it.limit + 40) }
    }

    fun retry() {
        mutableState.update { it.copy(storageError = false, loading = true) }
        selection.update { it.copy(refresh = it.refresh + 1) }
    }

    fun save(id: String?, kind: MemoryKind, title: String, text: String, recall: Boolean) =
        change { memory.saveMemory(id, kind, title, text, recall) }

    fun delete(id: String) = change { memory.deleteMemory(id) }

    fun export(kind: MemoryKind, uri: Uri) = change {
        memory.export(kind) { checkNotNull(resolver.openOutputStream(uri, "wt")) }
    }

    private fun change(action: suspend () -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, problem = null, storageError = false) }
        viewModelScope.launch {
            try {
                action()
            } catch (error: MemoryException) {
                mutableState.update { it.copy(problem = error.reason) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutableState.update { it.copy(storageError = true) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }
}

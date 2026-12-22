package br.com.jarvis

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.jarvis.tasks.Entry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal class OrganizationModel(private val tools: OrganizationTools) : ViewModel() {
    private val sharing = SharingStarted.WhileSubscribed(5000)
    private val message = MutableStateFlow<Int?>(null)
    val notice = message.asStateFlow()
    val entries = tools.store.items.catch { message.value = R.string.org_error }.stateIn(viewModelScope, sharing, emptyList())
    val events = tools.store.history.catch { message.value = R.string.org_error }.stateIn(viewModelScope, sharing, emptyList())
    val fields = tools.profile.values.catch { message.value = R.string.org_error }.stateIn(viewModelScope, sharing, emptyMap())
    val editing = tools.editing.asStateFlow()
    private val progress = MutableStateFlow(false)
    val busy = progress.asStateFlow()
    fun edit(id: String?) { tools.editing.value = id }

    private fun change(action: suspend () -> Unit) {
        if (!progress.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                action()
                message.value = R.string.org_saved
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message.value = R.string.org_error }
            finally { progress.value = false }
        }
    }

    fun set(key: String, value: String?) = change {
        if (value != null) validateField(key, value)
        tools.profile.set(key, value)
    }

    fun delete(entry: Entry) = change { tools.store.delete(entry); edit(null) }
    fun complete(entry: Entry) = change { tools.store.save(entry.complete(java.time.LocalDateTime.now()), entry) }
    fun save(item: Entry, prior: Entry?) = change {
        require(item.kind != "rotina" || item.actions.isNotBlank() || !item.enabled)
        require(item.monthly in 0..31)
        require(entries.value.none { it.id != item.id && it.kind == item.kind && !it.done &&
            br.com.jarvis.utility.normalize(it.title) == br.com.jarvis.utility.normalize(item.title) })
        val due = if (item.due.isBlank()) "" else java.time.LocalDateTime.parse(item.due.replace(' ', 'T')).toString()
        if (item.remind) require(java.time.LocalDateTime.parse(due) > java.time.LocalDateTime.now())
        tools.store.save(item.copy(due = due), prior)
        edit(null)
    }
}

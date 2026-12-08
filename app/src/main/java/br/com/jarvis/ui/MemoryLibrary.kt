package br.com.jarvis.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.com.jarvis.MemoryState
import br.com.jarvis.MemoryViewModel
import br.com.jarvis.R
import br.com.jarvis.memory.MemoryFailure
import br.com.jarvis.memory.MemoryItem
import br.com.jarvis.memory.MemoryKind

@Composable
internal fun MemoryLibrary(state: MemoryState, model: MemoryViewModel) {
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var exportPrompt by rememberSaveable { mutableStateOf(false) }
    var exportKind by rememberSaveable { mutableStateOf<MemoryKind?>(null) }
    var query by rememberSaveable(state.kind) { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val kind = exportKind
        if (kind != null && uri != null) model.export(kind, uri)
        exportKind = null
    }
    val editable = state.kind.editable
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MemoryKind.entries.forEach { kind ->
            FilterChip(
                selected = kind == state.kind,
                onClick = { model.select(kind) },
                enabled = !state.busy,
                label = { Text(stringResource(kind.label)) },
            )
        }
    }
    JarvisPanel {
        if (state.kind == MemoryKind.Authorized) Text(stringResource(R.string.memory_authorized_description), color = Steel)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.memory_search)) }, singleLine = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editable) {
                Button(onClick = { editId = "" }, enabled = !state.busy) { Text(stringResource(R.string.memory_new)) }
            }
            TextButton(onClick = { exportPrompt = true }, enabled = !state.busy && !state.loading) {
                Text(stringResource(R.string.memory_export))
            }
        }
        state.problem?.let { Text(stringResource(it.label), color = MaterialTheme.colorScheme.error) }
        if (state.storageError) {
            Text(stringResource(R.string.memory_storage_error), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = model::retry) { Text(stringResource(R.string.retry)) }
        }
    }
    val entries = state.entries.filter { query.isBlank() || it.title.contains(query, true) || it.text.contains(query, true) }
    when {
        state.loading -> Text(stringResource(R.string.loading))
        entries.isEmpty() -> Text(stringResource(R.string.memory_empty))
    }
    entries.forEach { item ->
        key(item.id) {
            JarvisPanel {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                Text(item.text)
                if (item.recall && item.kind.editable) Text(stringResource(R.string.memory_recall), color = Steel)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (editable) {
                        TextButton(onClick = { editId = item.id }, enabled = !state.busy) {
                            Text(stringResource(R.string.memory_edit))
                        }
                    }
                    TextButton(onClick = { deleteId = item.id }, enabled = !state.busy) {
                        Text(stringResource(R.string.memory_delete))
                    }
                }
            }
        }
    }
    if (state.entries.isNotEmpty() && state.entries.size % 40 == 0) {
        TextButton(onClick = model::loadMore, enabled = !state.busy) { Text(stringResource(R.string.memory_more)) }
    }

    editId?.let { id ->
        val item = state.entries.find { it.id == id }
        if (id.isEmpty() || item != null) {
            MemoryEditor(state.kind, item, dismiss = { editId = null }) { title, text, recall ->
                model.save(item?.id, state.kind, title, text, recall)
                editId = null
            }
        }
    }
    deleteId?.let { id ->
        AlertDialog(onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.memory_delete)) },
            text = { Text(stringResource(R.string.memory_delete_confirm)) },
            confirmButton = {
                Button(onClick = { model.delete(id)
                    deleteId = null }) { Text(stringResource(R.string.memory_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.tool_decline)) } },
        )
    }
    if (exportPrompt) {
        AlertDialog(onDismissRequest = { exportPrompt = false },
            title = { Text(stringResource(R.string.memory_export)) },
            text = { Text(stringResource(R.string.memory_export_confirm)) },
            confirmButton = {
                Button(onClick = {
                    exportPrompt = false
                    exportKind = state.kind
                    export.launch("jarvis-${state.kind.name.lowercase()}.json")
                }) { Text(stringResource(R.string.memory_export)) }
            },
            dismissButton = { TextButton(onClick = { exportPrompt = false }) { Text(stringResource(R.string.tool_decline)) } },
        )
    }
}

@Composable
private fun MemoryEditor(
    kind: MemoryKind, item: MemoryItem?, dismiss: () -> Unit,
    save: (String, String, Boolean) -> Unit,
) {
    var title by rememberSaveable(item?.id) { mutableStateOf(item?.title.orEmpty()) }
    var text by rememberSaveable(item?.id) { mutableStateOf(item?.text.orEmpty()) }
    var recall by rememberSaveable(item?.id) { mutableStateOf(item?.recall == true) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (item == null) R.string.memory_new else R.string.memory_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(100) }, label = { Text(stringResource(R.string.memory_key)) },
                    singleLine = true)
                OutlinedTextField(text, { text = it.take(1000) }, label = { Text(stringResource(R.string.memory_value)) },
                    maxLines = 5)
                if (kind != MemoryKind.Authorized) {
                    Text(stringResource(R.string.memory_recall))
                    Switch(checked = recall, onCheckedChange = { recall = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { save(title, text, recall) }, enabled = title.isNotBlank() && text.isNotBlank()) {
                Text(stringResource(R.string.memory_save))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.tool_decline)) } },
    )
}

private val MemoryKind.editable: Boolean get() = this != MemoryKind.Conversation && this != MemoryKind.ToolHistory

private val MemoryKind.label: Int get() = when (this) {
    MemoryKind.Conversation -> R.string.memory_conversations
    MemoryKind.ShortTerm -> R.string.memory_short_term
    MemoryKind.LongTerm -> R.string.memory_long_term
    MemoryKind.Preference -> R.string.memory_preferences
    MemoryKind.Authorized -> R.string.memory_authorized
    MemoryKind.ToolHistory -> R.string.memory_tool_history
}

private val MemoryFailure.label: Int get() = when (this) {
    MemoryFailure.Credential -> R.string.memory_rejected_secret
    MemoryFailure.Invalid -> R.string.memory_invalid
    MemoryFailure.Duplicate -> R.string.memory_duplicate
    MemoryFailure.Missing -> R.string.memory_missing
}

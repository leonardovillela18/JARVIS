package br.com.jarvis.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.jarvis.*
import br.com.jarvis.R
import br.com.jarvis.tasks.Entry
import br.com.jarvis.routines.templates
import br.com.jarvis.utility.normalize

@Composable
private fun Field(label: Int, value: String, update: (String) -> Unit) {
    OutlinedTextField(value, { update(it.take(3000)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(label)) })
}

@Composable
private fun Toggle(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    Row {
        Checkbox(checked, change)
        Text(stringResource(label), Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun Remove(action: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.org_remove)) }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.org_confirm_remove)) },
        confirmButton = { TextButton(onClick = { confirm = false; action() }) { Text(stringResource(R.string.org_remove)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.org_cancel)) } })
}

@Composable
internal fun OrganizationScreen(chat: ChatViewModel) {
    val model = viewModel<OrganizationModel> { OrganizationModel(chat.expansion.organization) }
    val data by model.entries.collectAsStateWithLifecycle()
    val selected by model.editing.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val item = data.firstOrNull { it.id == selected }
    val kinds = listOf("tarefa", "nota", "compra", "rotina", "perfil", "historico")
    var tab by remember { mutableStateOf(0) }
    LaunchedEffect(item?.id) { if (item != null) tab = kinds.indexOf(item.kind).coerceAtLeast(0) }
    val labels = stringArrayResource(R.array.org_tabs)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, title ->
            FilterChip(tab == i, { model.edit(null); tab = i }, label = { Text(title) })
        }
    }
    notice?.let { Text(stringResource(it), color = if (it == R.string.org_error) MaterialTheme.colorScheme.error else Steel) }
    when (tab) {
        4 -> Profile(model)
        5 -> {
            val events by model.events.collectAsStateWithLifecycle()
            JarvisPanel {
                Text(stringResource(R.string.org_history))
                events.forEach { Text(it.at.replace('T', ' ') + " · " + it.label) }
            }
        }
        else -> key(tab) {
            val kind = kinds[tab]
            var query by remember { mutableStateOf("") }
            var draft by remember { mutableStateOf<Entry?>(null) }
            JarvisPanel {
                Field(R.string.org_search, query) { query = it }
                TextButton(onClick = { model.edit(null); draft = Entry(kind = kind, title = "") }) {
                    Text(stringResource(R.string.org_new))
                }
                if (kind == "rotina") {
                    Text(stringResource(R.string.org_examples))
                    FlowRow {
                        templates.forEach { (title, actions) ->
                            TextButton(onClick = {
                                model.edit(null)
                                draft = Entry(kind = kind, title = title, actions = actions)
                            }) { Text(title.replaceFirstChar { it.uppercase() }) }
                        }
                    }
                }
            }
            val existing = item?.takeIf { it.kind == kind }
            val initial = existing ?: draft
            if (initial != null) key(initial.id) {
                Editor(initial, busy, save = {
                    model.save(it, existing)
                }, close = { draft = null; model.edit(null) })
                LaunchedEffect(data, initial.id) {
                    if (existing == null && data.any { it.id == initial.id }) draft = null
                }
            }
            data.filter { it.kind == kind && normalize(it.title + " " + it.category).contains(normalize(query)) }.forEach { entry ->
                key(entry.id) {
                    JarvisPanel {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium)
                        Text(listOf(entry.category, entry.due.replace('T', ' '), entry.actions)
                            .filter(String::isNotBlank).joinToString(" · "), color = Steel)
                        if (kind != "rotina") Text(stringResource(R.string.org_priority_value, entry.priority))
                        FlowRow {
                            if (kind == "rotina") {
                                TextButton(onClick = { chat.runRoutine(entry.title) }, enabled = entry.enabled && !busy) {
                                    Text(stringResource(R.string.org_run))
                                }
                            } else if (kind != "nota") {
                                TextButton(onClick = { model.complete(entry) }, enabled = !busy) {
                                    Text(stringResource(if (entry.done) R.string.org_undo else R.string.org_done))
                                }
                            }
                            TextButton(onClick = { draft = null; model.edit(entry.id) }) { Text(stringResource(R.string.org_edit)) }
                            Remove { model.delete(entry) }
                        }
                    }
                }
            }
            if (kind == "rotina") {
                val chatState by chat.state.collectAsStateWithLifecycle()
                chatState.unsaved?.let { Text(it.assistant) }
            }
        }
    }
}

@Composable
private fun Profile(model: OrganizationModel) {
    val fields by model.fields.collectAsStateWithLifecycle()
    val keys = profileFields + fields.keys.filterNot { it in profileFields }
    val labels = stringArrayResource(R.array.org_fields)
    var key by remember { mutableStateOf("nome") }
    var value by remember(key, fields[key]) { mutableStateOf(fields[key].orEmpty()) }
    JarvisPanel {
        Text(stringResource(R.string.org_profile_help), color = Steel)
        var alias by remember { mutableStateOf("") }
        Field(R.string.org_alias, alias) { alias = it.take(45) }
        FlowRow {
            val names = stringArrayResource(R.array.org_alias_types)
            listOf("site", "destino", "apelido de aplicativo").forEachIndexed { i, type ->
                TextButton(onClick = { key = type + " " + normalize(alias) }, enabled = alias.isNotBlank()) {
                    Text(names[i])
                }
            }
        }
        if (key !in profileFields) Text(key)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            keys.forEachIndexed { index, field ->
                FilterChip(field == key, { key = field }, label = { Text(labels.getOrNull(index) ?: field) })
            }
        }
        if (key == "personalidade") FlowRow {
            stringArrayResource(R.array.org_modes).forEach { option ->
                TextButton(onClick = { value = option }) { Text(option) }
            }
        }
        Field(R.string.org_value, value) { value = it }
        Row {
            TextButton(onClick = { model.set(key, value.trim()) }, enabled = value.isNotBlank()) {
                Text(stringResource(R.string.org_save))
            }
            if (key in fields) Remove { model.set(key, null); key = "nome" }
        }
    }
}

@Composable
private fun Editor(initial: Entry, busy: Boolean, save: (Entry) -> Unit, close: () -> Unit) {
    var draft by remember { mutableStateOf(initial) }
    val context = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        denied = !it
        if (it) save(draft)
    }
    JarvisPanel {
        Field(R.string.org_title, draft.title) { draft = draft.copy(title = it) }
        if (draft.kind == "rotina") {
            Text(stringResource(R.string.org_routine_help), color = Steel)
            Field(R.string.org_actions, draft.actions) { draft = draft.copy(actions = it) }
            Field(R.string.org_triggers, draft.triggers) { draft = draft.copy(triggers = it) }
            Field(R.string.org_condition, draft.condition) { draft = draft.copy(condition = normalize(it)) }
            Toggle(R.string.org_enabled, draft.enabled) { draft = draft.copy(enabled = it) }
            Toggle(R.string.org_confirm, draft.confirm) { draft = draft.copy(confirm = it) }
        } else {
            Field(R.string.org_category, draft.category) { draft = draft.copy(category = it) }
            Text(stringResource(R.string.org_priority_value, draft.priority))
            Slider(draft.priority.toFloat(), { draft = draft.copy(priority = it.toInt()) }, valueRange = 1f..3f, steps = 1)
            if (draft.kind != "nota") {
                Field(R.string.org_due, draft.due.replace('T', ' ')) { draft = draft.copy(due = it) }
                Field(R.string.org_repeat, draft.monthly.takeIf { it != 0 }?.toString().orEmpty()) {
                    if (it.isEmpty() || it.toIntOrNull() in 1..31) draft = draft.copy(monthly = it.toIntOrNull() ?: 0)
                }
                Field(R.string.assist_recur, draft.repeatRule) {
                    draft = draft.copy(repeatRule = normalize(it))
                }
                Toggle(R.string.org_reminder, draft.remind) { draft = draft.copy(remind = it) }
            }
        }
        if (denied) Text(stringResource(R.string.tool_notification_needed))
        Row {
            Button(onClick = {
                if (draft.remind && Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else save(draft)
            }, enabled = !busy && draft.title.isNotBlank()) { Text(stringResource(R.string.org_save)) }
            TextButton(onClick = close) { Text(stringResource(R.string.org_cancel)) }
        }
    }
}

@Composable
internal fun OrganizationDialogs(chat: ChatViewModel, state: ChatState) {
    val tools = chat.expansion.organization
    val password by tools.secret.collectAsStateWithLifecycle()
    val active by chat.expansion.plan.collectAsStateWithLifecycle()
    password?.let { secret ->
        AlertDialog(onDismissRequest = { tools.secret.value = null },
            properties = androidx.compose.ui.window.DialogProperties(
                securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn),
            title = { Text(stringResource(R.string.org_password)) },
            text = { androidx.compose.foundation.text.selection.SelectionContainer { Text(secret) } },
            confirmButton = { TextButton(onClick = { tools.secret.value = null }) { Text(stringResource(R.string.org_close)) } })
    }
    active?.takeIf { state.approval == null }?.let { plan ->
        val steps by plan.steps.collectAsStateWithLifecycle()
        AlertDialog(onDismissRequest = chat::cancel,
            title = { Text(stringResource(R.string.org_sequence)) },
            text = {
                val stages = stringArrayResource(R.array.org_stages)
                Text(steps.joinToString("\n") { "${it.id}. ${it.intent} · ${stages[it.stage.ordinal]}" })
            },
            confirmButton = {
                TextButton(onClick = chat::cancel) { Text(stringResource(R.string.org_cancel_plan)) }
            },
            dismissButton = {
                CancelByVoice(chat)
            })
    }
}

@Composable
internal fun CancelByVoice(chat: ChatViewModel) {
    val plan by chat.expansion.plan.collectAsStateWithLifecycle()
    if (plan == null) return
    val listening by chat.cancelListening.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) chat.listenCancel() else chat.microphoneDenied()
    }
    TextButton(onClick = {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            chat.listenCancel() else mic.launch(Manifest.permission.RECORD_AUDIO)
    }, enabled = !listening) {
        Text(stringResource(if (listening) R.string.org_cancel_listening else R.string.org_voice_cancel))
    }
}

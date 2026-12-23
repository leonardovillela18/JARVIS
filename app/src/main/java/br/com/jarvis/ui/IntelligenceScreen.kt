package br.com.jarvis.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.jarvis.*
import br.com.jarvis.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun IntelligenceScreen(chat: ChatViewModel, open: (Destination)->Unit) {
    val app=LocalContext.current.applicationContext as JarvisApplication
    val core=app.intelligence
    val processing by core.mode.collectAsStateWithLifecycle()
    val level by core.level.collectAsStateWithLifecycle()
    val learning by core.learn.collectAsStateWithLifecycle()
    val suggestions by core.suggest.collectAsStateWithLifecycle()
    val provider by app.aiEngine.selected.collectAsStateWithLifecycle()
    val chatState by chat.state.collectAsStateWithLifecycle()
    val trace by core.trace.collectAsStateWithLifecycle()
    val modes=stringArrayResource(R.array.intel_modes)
    var details by rememberSaveable { mutableStateOf(false) }
    var tools by rememberSaveable { mutableStateOf(false) }
    val size by produceState<Long?>(null,chatState.installed) {
        value=withContext(Dispatchers.IO) {
            app.filesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } / 1048576
        }
    }
    JarvisPanel {
        Text(stringResource(R.string.intel_provider,provider.name,chatState.installed.size,size?.toString()?:"—"))
        Text(stringResource(R.string.intel_process),style=MaterialTheme.typography.titleMedium)
        Processing.entries.forEach { mode ->
            FilterChip(selected=mode==processing,onClick={ core.configure(processing=mode) },
                label={Text(modes[mode.ordinal])},enabled=!chatState.busy)
        }
        Text(stringResource(R.string.intel_scope))
        Text(stringResource(R.string.intel_level),style=MaterialTheme.typography.titleMedium)
        stringArrayResource(R.array.intel_levels).forEachIndexed { i,label ->
            FilterChip(selected=i+1==level,onClick={core.configure(autonomy=i+1)},label={Text(label)},enabled=!chatState.busy)
        }
    }
    JarvisPanel {
        FilterChip(learning,{core.configure(learning=!learning)},{Text(stringResource(R.string.intel_learn))})
        FilterChip(suggestions,{core.configure(suggestions=!suggestions)},{Text(stringResource(R.string.intel_suggest))})
        Text(stringResource(R.string.intel_context))
        OutlinedButton(onClick=core::reset,enabled=!chatState.busy){Text(stringResource(R.string.intel_clear))}
        listOf(Destination.Settings,Destination.Chat,Destination.Organization,Destination.Memories,Destination.Integrations)
            .forEachIndexed { i,dest ->
                val label=stringArrayResource(R.array.intel_links)[i]
                TextButton(onClick={open(dest)}){Text(label)}
            }
    }
    JarvisPanel {
        TextButton(onClick={details=!details}) {Text(stringResource(R.string.nav_diagnostics))}
        if(details) Text(stringResource(R.string.intel_trace,trace.route,trace.intent,trace.tool,trace.state,trace.memories,
            trace.parseUs,trace.executionMs,trace.totalMs,trace.failures.joinToString().ifEmpty { "—" }))
        val catalog=chat.expansion.registry.catalog
        TextButton(onClick={tools=!tools}) {Text(stringResource(R.string.intel_tools,catalog.size))}
        if(tools) {
            var search by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(search,{search=it.take(60)},label={Text(stringResource(R.string.intel_filter))})
            catalog.filter { it.name.contains(search,true) || it.description.contains(search,true) }.forEach { tool ->
                Text(tool.name,style=MaterialTheme.typography.titleSmall)
                Text(tool.description)
                Text(stringResource(R.string.intel_description,tool.parameters.keys.joinToString().ifEmpty{"—"},
                    tool.permissions.joinToString().ifEmpty{"—"},stringResource(if(tool.needsConfirmation || tool.prepare!=null)
                        R.string.intel_confirm else R.string.intel_check)))
            }
        }
    }
}

package br.com.jarvis.ui

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.jarvis.JarvisApplication
import br.com.jarvis.R
import br.com.jarvis.desktop.Link
import br.com.jarvis.remote.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RemoteState(
    val type: Provider = Provider.RustDesk,
    val diagnosis: Diagnosis? = null,
    val busy: Boolean = false,
)

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val engine = (app as JarvisApplication).remoteDesktop
    private val mutable = MutableStateFlow(RemoteState())
    val state = mutable.asStateFlow()

    fun refresh(id: String, type: Provider = state.value.type, launchAllowed: (() -> Boolean)? = null) {
        if (state.value.busy) return
        mutable.value = RemoteState(type, state.value.diagnosis.takeIf { state.value.type == type }, true)
        viewModelScope.launch {
            try {
                val check = if (launchAllowed == null) engine.diagnose(id, type)
                    else engine.connect(id, type, launchAllowed)
                mutable.value = RemoteState(type, check)
            } finally {
                mutable.value = mutable.value.copy(busy = false)
            }
        }
    }
}

class RemoteActivity : ComponentActivity() {
    companion object {
        fun intent(context: Context, id: String) = Intent(context, RemoteActivity::class.java).putExtra("pc", id)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("pc") ?: return finish()
        val model by viewModels<RemoteViewModel>()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.refresh(id)
                while (true) {
                    delay(20_000)
                    val result = model.state.value.diagnosis
                    if (result?.host?.link == Link.Offline || result?.availability == Availability.NotListening ||
                        result?.endpoint?.transport == true) model.refresh(id)
                }
            }
        }
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            JarvisTheme(JarvisAccent.Cyan) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        TextButton(onClick = { finish() }) { Text(stringResource(R.string.remote_back)) }
                        Text(stringResource(R.string.remote_title), style = MaterialTheme.typography.headlineMedium)
                        Text(stringResource(R.string.remote_pc, id))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Provider.entries.forEach { type ->
                                FilterChip(selected = type == state.type, enabled = !state.busy,
                                    onClick = { model.refresh(id, type) },
                                    label = { Text(stringResource(type.label())) })
                            }
                        }
                        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        state.diagnosis?.let { DiagnosticCard(it, state.type) }
                        Button(modifier = Modifier.fillMaxWidth(), enabled = !state.busy &&
                            state.diagnosis?.availability in setOf(Availability.Ready, Availability.Opened, Availability.LaunchFailed),
                            onClick = {
                                model.refresh(id) {
                                    lifecycle.currentState == Lifecycle.State.RESUMED && hasWindowFocus() &&
                                        !getSystemService(KeyguardManager::class.java).isDeviceLocked
                                }
                            }) { Text(stringResource(R.string.remote_connect, stringResource(state.type.label()))) }
                        OutlinedButton(onClick = { model.refresh(id) }, enabled = !state.busy) {
                            Text(stringResource(R.string.remote_refresh))
                        }
                        Text(stringResource(R.string.remote_end), color = Steel)
                    }
                }
            }
        }
    }
}

private fun Provider.label() = if (this == Provider.RustDesk) R.string.remote_rust else R.string.remote_rdp

@Composable
private fun DiagnosticCard(check: Diagnosis, type: Provider) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val host = check.host
            if (host.name.isNotBlank()) Text(host.name, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(if (host.link == Link.Invalid) R.string.remote_version else host.link.label()))
            if (host.link == Link.Online) {
                Text(host.address, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                check.endpoint?.let {
                    Text(stringResource(R.string.remote_service, stringResource(when (it.service) {
                        "running" -> R.string.remote_running
                        "missing" -> R.string.remote_absent
                        "stopped" -> R.string.remote_stopped
                        else -> R.string.remote_unknown
                    })))
                    Text(stringResource(if (it.transport) R.string.remote_active else R.string.remote_idle))
                    Text(stringResource(if (type == Provider.RustDesk) R.string.remote_manual else R.string.remote_nla))
                }
            }
            Text(stringResource(when (check.availability) {
                Availability.Offline -> R.string.remote_unavailable
                Availability.Unverified -> R.string.remote_unverified
                Availability.Unsupported -> R.string.remote_home
                Availability.MissingClient -> R.string.remote_missing
                Availability.NotListening -> R.string.remote_closed
                Availability.Ready -> R.string.remote_ready
                Availability.Opened -> R.string.remote_opened
                Availability.LaunchFailed -> R.string.remote_failed
            }))
        }
    }
}
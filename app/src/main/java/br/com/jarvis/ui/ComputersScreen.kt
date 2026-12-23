package br.com.jarvis.ui

import android.app.Application
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.jarvis.JarvisApplication
import br.com.jarvis.R
import br.com.jarvis.desktop.DesktopConnectionManager
import br.com.jarvis.desktop.Link
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class ComputersViewModel(app: Application) : AndroidViewModel(app) {
    private val manager = (app as JarvisApplication).desktops
    val state = manager.state
    var busy by mutableStateOf(false)
        private set

    fun execute(action: suspend DesktopConnectionManager.() -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try { manager.action() } finally { busy = false }
        }
    }

    suspend fun monitor() {
        var interval = 10_000L
        while (true) {
            val offline = state.value.machines.filter { it.status == Link.Offline }.map { it.id }.toSet()
            manager.refresh()
            val pcs = state.value.machines
            if(pcs.any { it.id in offline && it.status==Link.Online })
                br.com.jarvis.AlertWorker.desktop(getApplication<Application>(), "available")
            interval = if (pcs.isNotEmpty() && pcs.none { it.status == Link.Online })
                (interval * 2).coerceAtMost(60_000L) else 10_000L
            delay(interval)
        }
    }
}

internal fun Link.label() = when (this) {
    Link.Missing -> R.string.pc_missing
    Link.NoVpn -> R.string.pc_vpn
    Link.Ready -> R.string.pc_ready
    Link.Online -> R.string.pc_online
    Link.Offline -> R.string.pc_offline
    Link.Denied -> R.string.pc_denied
    Link.Identity -> R.string.pc_identity
    Link.Invalid -> R.string.pc_invalid
    Link.Removed -> R.string.pc_removed
    Link.Revoked -> R.string.pc_revoked
    Link.Storage -> R.string.pc_storage
}

@Composable
internal fun ComputersScreen(model: ComputersViewModel = viewModel()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.monitor() }
    }
    val state by model.state.collectAsStateWithLifecycle()
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    Text(stringResource(state.network.label()), color = MaterialTheme.colorScheme.primary)
    Text(stringResource(R.string.pc_hint))
    val validAddress = br.com.jarvis.desktop.privateIp(address)
    OutlinedTextField(address, { address = it.trim() }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        isError = address.isNotEmpty() && !validAddress,
        supportingText = {
            Text(stringResource(if (address.isNotEmpty() && !validAddress) R.string.pc_invalid_ip else R.string.pc_ip_example))
        },
        label = { Text(stringResource(R.string.pc_ip)) })
    OutlinedTextField(code, { code = it.take(60) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        label = { Text(stringResource(R.string.pc_code)) })
    Button(enabled = !model.busy && validAddress && code.isNotBlank(), onClick = {
        val input = code
        val ip = address
        code = ""
        model.execute { add(ip, input) }
    }) { Text(stringResource(R.string.pc_add)) }
    if (model.busy) Text(stringResource(R.string.pc_busy))
    else state.result?.let { Text(stringResource(it.label())) }
    state.machines.forEach { machine ->
        HorizontalDivider()
        Text(machine.name + " • " + machine.id + " • " + machine.address, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(machine.status.label()))
        Button(onClick = { context.startActivity(RemoteActivity.intent(context, machine.id)) }) {
            Text(stringResource(R.string.remote_title))
        }
        if (machine.status == Link.Online) {
            Text(stringResource(R.string.pc_details, machine.uptime / 60))
            machine.devices.forEach { Text(it) }
            key(machine.id) { DesktopPanel(machine) }
        }
        OutlinedButton(enabled = !model.busy, onClick = { model.execute { refresh(machine.address) } }) {
            Text(stringResource(R.string.pc_test))
        }
        TextButton(enabled = !model.busy, onClick = { confirm = machine.address to true }) {
            Text(stringResource(R.string.pc_revoke))
        }
        TextButton(enabled = !model.busy, onClick = { confirm = machine.address to false }) {
            Text(stringResource(R.string.pc_remove))
        }
    }
    confirm?.let { (ip, revoke) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(ip) },
            text = { Text(stringResource(if (revoke) R.string.pc_revoke_hint else R.string.pc_forget_hint)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    model.execute { remove(ip, revoke) }
                }) { Text(stringResource(R.string.pc_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.pc_cancel)) } },
        )
    }
}

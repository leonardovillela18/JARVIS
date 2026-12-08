package br.com.jarvis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import br.com.jarvis.DevicesState
import br.com.jarvis.DevicesViewModel
import br.com.jarvis.R
import br.com.jarvis.automation.AppLaunch
import br.com.jarvis.portuguese
import br.com.jarvis.smarthome.OutletState

@Composable
internal fun SmartDevices(state: DevicesState, model: DevicesViewModel) {
    var demo by rememberSaveable { mutableStateOf(false) }
    var confirmStart by rememberSaveable { mutableStateOf(false) }
    var confirmTapo by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !demo, onClick = { demo = false }, label = { Text(stringResource(R.string.smart_real)) })
        FilterChip(selected = demo, onClick = { demo = true }, label = { Text(stringResource(R.string.smart_demo)) })
    }
    if (demo) {
        JarvisPanel {
            Text(stringResource(R.string.smart_demo_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.smart_demo_description))
            Text(stringResource(R.string.smart_demo_state, state.demoState.portuguese()))
            Button(onClick = model::demonstrateStart, enabled = state.demoState == OutletState.Off) {
                Text(stringResource(R.string.smart_demo_start))
            }
        }
        return
    }
    JarvisPanel {
        Text(stringResource(R.string.smart_ha), style = MaterialTheme.typography.titleMedium)
        state.computer?.let {
            Text(stringResource(R.string.smart_selected, it))
            state.outlets.forEach { outlet -> Text("${outlet.id}: ${outlet.state.portuguese()}") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { confirmStart = true }, enabled = !state.busy) {
                    Text(stringResource(R.string.smart_start))
                }
                TextButton(onClick = model::refresh, enabled = !state.busy) { Text(stringResource(R.string.smart_refresh)) }
                TextButton(onClick = model::showConsumption, enabled = !state.busy) {
                    Text(stringResource(R.string.smart_consumption))
                }
                TextButton(onClick = model::disconnect, enabled = !state.busy) {
                    Text(stringResource(R.string.smart_disconnect))
                }
            }
        } ?: HomeAssistantForm(state.busy, model::connect)
        if (state.busy) Text(stringResource(R.string.smart_working), color = Steel)
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    }
    JarvisPanel {
        Text(stringResource(R.string.smart_tapo_description), color = Steel)
        TextButton(onClick = { confirmTapo = true }) { Text(stringResource(R.string.smart_tapo_open)) }
        val error = when (state.launcher) {
            AppLaunch.Missing -> R.string.smart_tapo_missing
            AppLaunch.NotAllowed, AppLaunch.Denied -> R.string.smart_tapo_denied
            AppLaunch.Opened, null -> null
        }
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    }
    if (confirmStart) {
        SmartConfirmation(R.string.smart_start, R.string.smart_start_confirm, { confirmStart = false }) {
            confirmStart = false
            model.startComputer()
        }
    }
    if (confirmTapo) {
        SmartConfirmation(R.string.smart_tapo_open, R.string.smart_tapo_confirm, { confirmTapo = false }) {
            confirmTapo = false
            model.openTapo()
        }
    }
}

@Composable
private fun HomeAssistantForm(
    busy: Boolean,
    onConnect: (String, String, String, String, String, String) -> Unit,
) {
    var address by rememberSaveable { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var computer by rememberSaveable { mutableStateOf("") }
    var outlets by rememberSaveable { mutableStateOf("") }
    var power by rememberSaveable { mutableStateOf("") }
    var energy by rememberSaveable { mutableStateOf("") }
    Text(stringResource(R.string.smart_config_help), color = Steel)
    OutlinedTextField(address, { address = it.take(256) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.smart_address)) }, enabled = !busy, singleLine = true)
    OutlinedTextField(token, { token = it.take(4096) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.smart_token)) }, enabled = !busy, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    OutlinedTextField(computer, { computer = it.take(103) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.smart_computer_entity)) }, enabled = !busy, singleLine = true)
    OutlinedTextField(power, { power = it.take(103) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.smart_power_entity)) }, enabled = !busy, singleLine = true)
    OutlinedTextField(energy, { energy = it.take(103) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.smart_energy_entity)) }, enabled = !busy, singleLine = true)
    OutlinedTextField(outlets, { outlets = it.take(420) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.smart_other_entities)) }, enabled = !busy, maxLines = 4)
    Button(enabled = !busy && address.isNotBlank() && token.isNotBlank() && computer.isNotBlank(), onClick = {
        onConnect(address, token, computer, outlets, power, energy)
        token = ""
    }) { Text(stringResource(R.string.smart_connect)) }
}

@Composable
private fun SmartConfirmation(title: Int, body: Int, dismiss: () -> Unit, accept: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(body)) },
        confirmButton = { Button(onClick = accept) { Text(stringResource(R.string.tool_confirm)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.tool_decline)) } },
    )
}

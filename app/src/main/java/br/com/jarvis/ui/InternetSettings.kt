package br.com.jarvis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.jarvis.InternetSession
import br.com.jarvis.R
import br.com.jarvis.internet.InternetConfig
import br.com.jarvis.internet.InternetException

@Composable
internal fun InternetSettings(session: InternetSession) {
    val active by session.enabled.collectAsStateWithLifecycle()
    var hosts by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var apis by rememberSaveable { mutableStateOf("") }
    var weather by rememberSaveable { mutableStateOf(false) }
    var market by rememberSaveable { mutableStateOf(false) }
    var invalid by rememberSaveable { mutableStateOf(false) }

    JarvisPanel {
        Text(stringResource(R.string.internet_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(if (active) R.string.internet_active else R.string.internet_disabled), color = Steel)
        Text(stringResource(R.string.internet_help), color = Steel)
        OutlinedTextField(hosts, { hosts = it.take(1000) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.internet_hosts)) }, maxLines = 3)
        OutlinedTextField(search, { search = it.take(240) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.internet_search)) }, singleLine = true)
        OutlinedTextField(apis, { apis = it.take(1600) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.internet_apis)) }, maxLines = 4)
        Text(stringResource(R.string.internet_weather))
        Switch(checked = weather, onCheckedChange = { weather = it })
        Text(stringResource(R.string.internet_market))
        Switch(checked = market, onCheckedChange = { market = it })
        if (invalid) Text(stringResource(R.string.internet_invalid), color = MaterialTheme.colorScheme.error)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                invalid = try {
                    session.configure(InternetConfig(
                        hosts.lineSequence().map(String::trim).filter(String::isNotEmpty).toSet(),
                        search.trim().ifBlank { null },
                        parseApis(apis),
                        weather,
                        market,
                    ))
                    false
                } catch (_: InternetException) {
                    true
                } catch (_: IllegalArgumentException) {
                    true
                }
            }, enabled = weather || market || hosts.isNotBlank() || search.isNotBlank() || apis.isNotBlank()) {
                Text(stringResource(R.string.internet_apply))
            }
            TextButton(onClick = session::disable, enabled = active) { Text(stringResource(R.string.internet_disable)) }
        }
    }
}

private fun parseApis(value: String): Map<String, String> {
    val entries = linkedMapOf<String, String>()
    value.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { line ->
        val pair = line.split(Regex("\\s+"), limit = 2)
        require(pair.size == 2 && pair[0] !in entries)
        entries[pair[0]] = pair[1]
    }
    return entries
}

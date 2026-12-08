package br.com.jarvis.ui

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.jarvis.R
import br.com.jarvis.update.UpdateEngine
import br.com.jarvis.update.UpdateStatus
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun UpdateSettings(engine: UpdateEngine) {
    val state by engine.state.collectAsStateWithLifecycle()
    val confirmation by engine.installConfirmation.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var operation by remember { mutableStateOf<Job?>(null) }
    val busy = state.status in setOf(
        UpdateStatus.Checking, UpdateStatus.Downloading, UpdateStatus.Verifying,
        UpdateStatus.Installing, UpdateStatus.InstallerOpened,
    )
    LaunchedEffect(confirmation) {
        if (confirmation != null) {
            val intent = engine.takeConfirmation() ?: return@LaunchedEffect
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                engine.installerFailed()
            } catch (_: SecurityException) {
                engine.installerFailed()
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ota_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.ota_installed, state.installedVersion, state.installedCode))
        Text(state.latest?.let { stringResource(R.string.ota_latest, it.versionName, it.versionCode) }
            ?: stringResource(R.string.ota_unknown))
        Text(if (state.checkedAt == 0L) stringResource(R.string.ota_never) else stringResource(
            R.string.ota_last, DateFormat.getDateTimeInstance().format(Date(state.checkedAt)),
        ))
        if (!state.configured) {
            Text(stringResource(R.string.ota_disabled))
            return@Column
        }
        UpdateSwitch(stringResource(R.string.ota_auto), state.automatic, engine::setAutomatic)
        UpdateSwitch(stringResource(R.string.ota_wifi), state.wifiOnly, engine::setWifiOnly)
        Text(stringResource(when (state.status) {
            UpdateStatus.Idle -> R.string.ota_idle
            UpdateStatus.Checking -> R.string.ota_checking
            UpdateStatus.Current -> R.string.ota_current
            UpdateStatus.Available -> R.string.ota_available
            UpdateStatus.Downloading -> R.string.ota_downloading
            UpdateStatus.Ready -> R.string.ota_ready
            UpdateStatus.Verifying -> R.string.ota_verifying
            UpdateStatus.Installing -> R.string.ota_installing
            UpdateStatus.InstallerOpened -> R.string.ota_installeropened
            UpdateStatus.Installed -> R.string.ota_completed
            UpdateStatus.InstallPermission -> R.string.ota_installpermission
            UpdateStatus.NoRelease -> R.string.ota_norelease
            UpdateStatus.Unavailable -> R.string.ota_unavailable
            UpdateStatus.Offline -> R.string.ota_offline
            UpdateStatus.Timeout -> R.string.ota_timeout
            UpdateStatus.WifiRequired -> R.string.ota_wifirequired
            UpdateStatus.IntegrityError -> R.string.ota_integrityerror
            UpdateStatus.StorageError -> R.string.ota_storageerror
            UpdateStatus.InstallerError -> R.string.ota_installererror
            UpdateStatus.Canceled -> R.string.ota_canceled
        }))
        if (state.status == UpdateStatus.Downloading) {
            LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.ota_percent, (state.progress * 100).roundToInt()))
            OutlinedButton(onClick = { operation?.cancel() }) { Text(stringResource(R.string.ota_cancel)) }
        }
        OutlinedButton(enabled = !busy, onClick = { operation = scope.launch { engine.check() } }) {
            Text(stringResource(R.string.ota_check))
        }
        Button(
            enabled = !busy && !state.downloaded && (state.latest?.versionCode ?: 0) > state.installedCode,
            onClick = { operation = scope.launch { engine.download() } },
        ) { Text(stringResource(R.string.ota_download)) }
        Button(enabled = !busy && state.downloaded, onClick = {
            operation = scope.launch {
                val intent = engine.installationIntent() ?: return@launch
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    engine.installerFailed()
                } catch (_: SecurityException) {
                    engine.installerFailed()
                }
            }
        }) { Text(stringResource(R.string.ota_install)) }
        if (state.history.isNotEmpty()) {
            Text(stringResource(R.string.ota_history), style = MaterialTheme.typography.titleMedium)
            state.history.forEach {
                Text(it.versionName, style = MaterialTheme.typography.titleSmall)
                if (it.notes.isNotBlank()) Text(it.notes)
            }
        }
    }
}

@Composable
private fun UpdateSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

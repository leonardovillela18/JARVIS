package br.com.jarvis.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.jarvis.JarvisApplication
import br.com.jarvis.R
import br.com.jarvis.desktop.Link

class DesktopShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (intent.action != Intent.ACTION_SEND || uri == null || uri.scheme != "content" ||
            uri.authority?.contains(packageName) != false || intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) {
            finish()
            return
        }
        val gateway = (application as JarvisApplication).desktops
        setContent {
            JarvisTheme(JarvisAccent.Cyan) {
                val state by gateway.state.collectAsStateWithLifecycle()
                LaunchedEffect(uri) { gateway.refresh() }
                Surface {
                    Column(Modifier.fillMaxSize().systemBarsPadding().padding(18.dp).verticalScroll(rememberScrollState())) {
                        Text(stringResource(R.string.control_share_in))
                        Text(uri.authority.orEmpty())
                        Text(stringResource(state.network.label()))
                        state.machines.forEach { machine ->
                            Text(machine.name + " • " + machine.id)
                            if (machine.status == Link.Online) key(machine.id) { DesktopPanel(machine, uri) }
                            else Text(stringResource(machine.status.label()))
                        }
                    }
                }
            }
        }
    }
}

class ControlRequestActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val verb = intent.getStringExtra("verb") ?: return finish()
        val arg = intent.getStringExtra("arg").orEmpty()
        val gateway = (application as JarvisApplication).desktops
        setContent {
            JarvisTheme(JarvisAccent.Cyan) {
                val state by gateway.state.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { gateway.refresh() }
                Surface {
                    Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp).verticalScroll(rememberScrollState())) {
                        Text(stringResource(state.network.label()))
                        state.machines.forEach { machine ->
                            Text(machine.name + " • " + machine.id)
                            if (machine.status == Link.Online) key(machine.id) {
                                DesktopPanel(machine, initial = if (state.machines.size == 1) verb to arg else null)
                            } else Text(stringResource(machine.status.label()))
                        }
                    }
                }
            }
        }
    }
}

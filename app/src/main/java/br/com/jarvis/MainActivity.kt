package br.com.jarvis

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import br.com.jarvis.ui.JarvisApp
import br.com.jarvis.ui.JarvisAccent
import br.com.jarvis.ui.JarvisTheme
import br.com.jarvis.ui.MemoryLibrary
import br.com.jarvis.ui.SmartDevices
import br.com.jarvis.ui.InternetSettings
import br.com.jarvis.ui.UpdateSettings
import kotlinx.coroutines.launch
import br.com.jarvis.automation.AllowedAppLauncher
import br.com.jarvis.ui.ToolApprovalDialog

class MainActivity : ComponentActivity() {
    private val model by viewModels<HomeViewModel> {
        viewModelFactory {
            initializer { HomeViewModel((application as JarvisApplication).memory) }
        }
    }
    private val chat by viewModels<ChatViewModel> {
        viewModelFactory {
            initializer {
                val app = application as JarvisApplication
                ChatViewModel(app.agent, app.models, app.voiceEngine, app.speechEngine, app.memory,
                    isForeground = { app.toolForeground },
                    recognitionUnavailableMessage = { app.getString(R.string.voice_network_spoken) },
                )
            }
        }
    }
    private val memories by viewModels<MemoryViewModel> {
        viewModelFactory {
            initializer { MemoryViewModel((application as JarvisApplication).memory, contentResolver) }
        }
    }
    private val devices by viewModels<DevicesViewModel> {
        viewModelFactory {
            initializer {
                val app = application as JarvisApplication
                DevicesViewModel(app.smartHome, AllowedAppLauncher(app, setOf(DevicesViewModel.TAPO_PACKAGE)))
            }
        }
    }
    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) chat.startVoice()
        if (!granted) chat.microphoneDenied()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val chatState by chat.state.collectAsStateWithLifecycle()
            val accentColor by model.accentColor.collectAsStateWithLifecycle()
            val appearanceError by model.appearanceError.collectAsStateWithLifecycle()
            val accent = JarvisAccent.entries.firstOrNull { it.id == accentColor } ?: JarvisAccent.Cyan
            JarvisTheme(accent) {
                JarvisApp(
                    state, model::continueToHome, model::load, chatState, chat, ::startVoice,
                    accent = accent,
                    appearanceError = appearanceError,
                    onAccent = { model.selectAccentColor(it.id) },
                    memories = {
                        val memoryState by memories.state.collectAsStateWithLifecycle()
                        MemoryLibrary(memoryState, memories)
                    },
                    devices = {
                        val devicesState by devices.state.collectAsStateWithLifecycle()
                        SmartDevices(devicesState, devices)
                    },
                    internet = { InternetSettings((application as JarvisApplication).internet) },
                    updates = { UpdateSettings((application as JarvisApplication).updates) },
                )
                chatState.approval?.let { ToolApprovalDialog(it, chat::confirmTool) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val app = application as JarvisApplication
        app.toolForeground = true
        app.updates.schedule()
        lifecycleScope.launch { app.updates.check(onlyAutomatic = true) }
    }

    override fun onStop() {
        val app = application as JarvisApplication
        app.toolForeground = false
        app.internet.cancelPending()
        chat.declinePendingTool()
        chat.stopVoice()
        super.onStop()
    }

    private fun startVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            chat.startVoice()
        } else {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

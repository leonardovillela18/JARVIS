package br.com.jarvis

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import br.com.jarvis.ui.AssistantSettings
import br.com.jarvis.ui.VoiceOptions
import br.com.jarvis.ui.AIProviderSettings
import br.com.jarvis.ui.YouTubeControlSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

class MainActivity : ComponentActivity() {
    private val assistantVoice get() = (application as JarvisApplication).assistantVoice
    private var assistantSelected by mutableStateOf(false)
    private var enrollment: Job? = null
    private var wakeVerification: Job? = null
    private var assistantInvocation by mutableStateOf<String?>(null)
    private var assistantSettingsUnavailable by mutableStateOf(false)
    private val wakePermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && hasWakePermissions()) trainWakePhrase()
        else assistantVoice.stop(failed = true)
    }
    private val model by viewModels<HomeViewModel> {
        viewModelFactory {
            initializer { HomeViewModel((application as JarvisApplication).memory) }
        }
    }
    private val chat by viewModels<ChatViewModel> {
        viewModelFactory {
            initializer {
                val app = application as JarvisApplication
                ChatViewModel(app.expansion, app.assistantVoice, { app.getString(R.string.audio_farewell) },
                    { app.getString(R.string.voice_uncertain) }, app.agent, app.models, app.voiceEngine,
                    app.speechEngine, app.memory,
                    isForeground = { app.toolForeground && !app.getSystemService(KeyguardManager::class.java).isKeyguardLocked },
                    recognitionUnavailableMessage = { app.getString(R.string.voice_network_spoken) },
                    providerOptions = app.aiEngine::options,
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
            val brightness by (application as JarvisApplication).phone.brightness.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(brightness) {
                window.attributes = window.attributes.apply { screenBrightness = brightness ?: -1f }
            }
            val state by model.state.collectAsStateWithLifecycle()
            val chatState by chat.state.collectAsStateWithLifecycle()
            val accentColor by model.accentColor.collectAsStateWithLifecycle()
            val appearanceError by model.appearanceError.collectAsStateWithLifecycle()
            val accent = JarvisAccent.entries.firstOrNull { it.id == accentColor } ?: JarvisAccent.Cyan
            JarvisTheme(accent) {
                JarvisApp(
                    vision = (application as JarvisApplication).vision,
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
                    providers = { AIProviderSettings((application as JarvisApplication).aiEngine, chatState.busy) },
                    assistantInvocation = assistantInvocation,
                    updates = { UpdateSettings((application as JarvisApplication).updates) },
                    assistant = {
                        val wake by assistantVoice.state.collectAsStateWithLifecycle()
                        val ready by assistantVoice.ready.collectAsStateWithLifecycle()
                        if (Build.VERSION.SDK_INT >= 31) {
                            val samples by assistantVoice.samples.collectAsStateWithLifecycle()
                            val phrase by assistantVoice.choice.collectAsStateWithLifecycle()
                            val diagnosis by assistantVoice.diagnostic.collectAsStateWithLifecycle()
                            AssistantSettings(assistantSelected, ready, wake, samples, phrase, diagnosis, chatState.busy,
                                assistantSettingsUnavailable, ::selectAssistant, assistantVoice::select,
                                { requestWakePermissions(false) }, ::stopWakePhrase, ::verifyWakePhrase, ::verifyAssistantLaunch)
                            val youtubeControls by assistantVoice.youtubeEnabled.collectAsStateWithLifecycle()
                            YouTubeControlSettings(youtubeControls != null, ::openAccessibilitySettings)
                        }
                        VoiceOptions(chat, assistantSelected && ready, !chatState.busy && wake != WakeState.Training,
                            { requestWakePermissions(true) }, {
                                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                                    chat.startVoice(testOnly = true)
                                else testPermission.launch(Manifest.permission.RECORD_AUDIO)
                            })
                    },
                )
                br.com.jarvis.ui.OrganizationDialogs(chat, chatState)
                chatState.approval?.let { ToolApprovalDialog(it, chat::confirmTool) { br.com.jarvis.ui.CancelByVoice(chat) } }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val app = application as JarvisApplication
        assistantVoice.activityVisibility(true)
        app.toolForeground = true
        app.updates.schedule()
        lifecycleScope.launch { app.updates.check(onlyAutomatic = true) }
    }

    override fun onStop() {
        val app = application as JarvisApplication
        if (!isChangingConfigurations) app.vision.close()
        if (isFinishing) app.vision.queries.clearExport()
        app.organizer.secret.value = null
        app.toolForeground = false
        app.internet.cancelPending()
        chat.declinePendingTool()
        chat.stopVoice()
        enrollment?.cancel()
        wakeVerification?.cancel()
        assistantVoice.activityVisibility(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        assistantSelected = Build.VERSION.SDK_INT >= 31 && AssistantVoice.selected(this)
        acceptAssistantIntent()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) acceptAssistantIntent()
    }

    private fun acceptAssistantIntent() {
        val intent = intent ?: return
        val ticket = intent.getStringExtra(AssistantVoice.EXTRA_TICKET)
        intent.removeExtra(AssistantVoice.EXTRA_TICKET)
        val invocation = assistantVoice.consumeTicket(ticket) ?: return
        if (AssistantVoice.selected(this) &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
        ) {
            assistantInvocation = ticket
            when {
                invocation.navigateHome -> chat.navigateHomeByVoice()
                invocation.command != null && hasWakePermissions() -> chat.startVoice(initial = invocation.command)
                else -> startVoice()
            }
        }
    }

    private fun selectAssistant() {
        assistantSettingsUnavailable = false
        for (action in listOf(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS)) {
            try {
                startActivity(Intent(action))
                return
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
        assistantSettingsUnavailable = true
    }

    private fun openAccessibilitySettings(): Boolean = try {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    private fun hasWakePermissions() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    private val testPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) chat.startVoice(testOnly = true)
        else chat.microphoneDenied()
    }
    private var restoring = false

    private fun requestWakePermissions(restore: Boolean) {
        restoring = restore
        if (hasWakePermissions()) {
            trainWakePhrase()
            return
        }
        val permissions = buildList {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (permissions.isEmpty()) assistantVoice.stop(failed = true, reason = WakeDiagnostic.Notification)
        else wakePermissions.launch(permissions.toTypedArray())
    }

    private fun trainWakePhrase() {
        if (enrollment?.isActive == true || chat.state.value.busy || !AssistantVoice.selected(this) ||
            assistantVoice.state.value == WakeState.Active ||
            !assistantVoice.ready.value) return
        enrollment = lifecycleScope.launch {
            try {
                if (assistantVoice.train(restoring)) {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                        AssistantVoice.selected(this@MainActivity) && hasWakePermissions()) {
                        startForegroundService(Intent(this@MainActivity, JarvisWakeService::class.java))
                    } else assistantVoice.stop(failed = true)
                }
            } catch (cancelled: CancellationException) {
                assistantVoice.stop()
                throw cancelled
            } catch (_: RuntimeException) {
                assistantVoice.stop(failed = true, reason = WakeDiagnostic.Microphone)
            }
        }
    }

    private fun stopWakePhrase() {
        enrollment?.cancel()
        wakeVerification?.cancel()
        assistantVoice.audio.interrupt()
        assistantVoice.stop()
        stopService(Intent(this, JarvisWakeService::class.java))
    }

    private fun verifyWakePhrase() {
        if (wakeVerification?.isActive == true || chat.state.value.busy ||
            assistantVoice.state.value != WakeState.Active) return
        wakeVerification = lifecycleScope.launch {
            try {
                assistantVoice.verifyPhrase()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                assistantVoice.report(WakeDiagnostic.Microphone)
            }
        }
    }

    private fun verifyAssistantLaunch() {
        if (chat.state.value.busy || !assistantVoice.showAssistant()) return
        lifecycleScope.launch {
            kotlinx.coroutines.delay(8_000)
            if (assistantVoice.diagnostic.value == WakeDiagnostic.Launching) {
                assistantVoice.report(WakeDiagnostic.LaunchFailed)
            }
        }
    }

    private fun startVoice() {
        if (assistantVoice.state.value == WakeState.Training || wakeVerification?.isActive == true) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            chat.startVoice()
        } else {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

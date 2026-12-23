package br.com.jarvis

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.widget.Toast
import br.com.jarvis.tool.GOOGLE_MAPS_PACKAGE
import br.com.jarvis.tool.isHomeNavigationCommand
import br.com.jarvis.voice.RecognitionRoute
import br.com.jarvis.voice.VoiceException
import br.com.jarvis.voice.VoiceFailure
import br.com.jarvis.voice.WakePhrase
import br.com.jarvis.voice.listenForWakeSamples
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class WakeState { Off, Training, Active, Failed }
internal enum class WakeChoice(val label: Int) {
    Portuguese(R.string.wake_portuguese),
    English(R.string.wake_english),
    Oi(R.string.wake_oi),
    Hey(R.string.wake_hey),
    Short(R.string.wake_short),
}

internal enum class WakeDiagnostic(val label: Int) {
    Separate(R.string.audio_separate),
    Testing(R.string.wake_verify_wait),
    Matched(R.string.wake_verify_match),
    NoMatch(R.string.wake_verify_miss),
    NoSamples(R.string.wake_no_samples),
    Inconsistent(R.string.wake_inconsistent),
    Microphone(R.string.wake_mic_error),
    Notification(R.string.wake_notification_error),
    Service(R.string.wake_service_error),
    Launching(R.string.wake_launching),
    Opened(R.string.wake_opened),
    LaunchFailed(R.string.wake_launch_error),
}

internal class AssistantVoice(val store: VoiceStore, val appHints: suspend () -> List<String>) {
    val audio = AudioSession()
    val testing = MutableStateFlow(false)
    val paused = MutableStateFlow(false)
    var rememberProfile = false
    private val mutableState = MutableStateFlow(WakeState.Off)
    val state = mutableState.asStateFlow()
    private val mutableReady = MutableStateFlow(false)
    val ready = mutableReady.asStateFlow()
    private val mutableSamples = MutableStateFlow(0)
    val samples = mutableSamples.asStateFlow()
    private val mutableChoice = MutableStateFlow(WakeChoice.Portuguese)
    val choice = mutableChoice.asStateFlow()
    private val mutableDiagnostic = MutableStateFlow<WakeDiagnostic?>(null)
    val diagnostic = mutableDiagnostic.asStateFlow()
    private val mutableActivityVisible = MutableStateFlow(false)
    val activityVisible = mutableActivityVisible.asStateFlow()
    private var visibleActivities = 0
    private var service: JarvisAssistantService? = null
    var profile: WakePhrase? = null
        private set
    internal data class Invocation(val navigateHome: Boolean, val command: String?)
    private var pendingCommand: Pair<String, String>? = null
    private val tickets = InvocationTickets { SystemClock.elapsedRealtime() }
    internal data class AppFollowUp(val packageName: String, val expiresAt: Long)
    private var followUp: AppFollowUp? = null
    private val mutableYouTubeControls = MutableStateFlow<YouTubeAccessibilityService?>(null)
    val youtubeEnabled = mutableYouTubeControls.asStateFlow()
    var youtubeControls: YouTubeAccessibilityService?
        get() = mutableYouTubeControls.value
        set(value) { mutableYouTubeControls.value = value }

    fun bind(value: JarvisAssistantService) {
        service = value
        mutableReady.value = true
    }

    fun unbind(value: JarvisAssistantService): Boolean {
        if (service !== value) return false
        service = null
        mutableReady.value = false
        stop()
        return true
    }

    fun select(choice: WakeChoice) {
        if (state.value == WakeState.Off || state.value == WakeState.Failed) mutableChoice.value = choice
    }

    fun report(value: WakeDiagnostic?) {
        if (value == WakeDiagnostic.LaunchFailed) pendingCommand = null
        mutableDiagnostic.value = value
    }

    fun showAssistant(navigateHome: Boolean = false, command: String? = null): Boolean {
        if (diagnostic.value == WakeDiagnostic.Launching) return false
        val active = service ?: run { report(WakeDiagnostic.Service); return false }
        report(WakeDiagnostic.Launching)
        return try {
            pendingCommand = command?.let { UUID.randomUUID().toString() to it }
            active.showSession(Bundle().apply {
                putBoolean(EXTRA_NAVIGATE_HOME, navigateHome)
                putString(EXTRA_COMMAND_ID, pendingCommand?.first)
            }, 0)
            true
        } catch (_: RuntimeException) {
            report(WakeDiagnostic.LaunchFailed)
            false
        }
    }

    fun activityVisibility(visible: Boolean) {
        visibleActivities = (visibleActivities + if (visible) 1 else -1).coerceAtLeast(0)
        mutableActivityVisible.value = visibleActivities > 0
    }

    fun offerAppFollowUp(packageName: String) {
        if (packageName != GOOGLE_MAPS_PACKAGE && packageName != YOUTUBE_PACKAGE) return
        if (state.value == WakeState.Active) {
            followUp = AppFollowUp(packageName, SystemClock.elapsedRealtime() + 15_000)
        }
    }

    fun takeAppFollowUp(): AppFollowUp? = followUp?.takeIf { it.expiresAt > SystemClock.elapsedRealtime() }.also {
        followUp = null
    }

    fun issueTicket(navigateHome: Boolean, commandId: String?): String {
        val command = pendingCommand?.takeIf { pair -> pair.first == commandId }?.second
        pendingCommand = null
        return tickets.issue(Invocation(navigateHome, command))
    }

    fun consumeTicket(value: String?): Invocation? = tickets.consume(value)?.also { report(WakeDiagnostic.Opened) }

    suspend fun train(restore: Boolean): Boolean = audio.useAudio {
        if (restore) {
            val choice = store.saved.value ?: return@useAudio false
            select(choice)
            mutableState.value = WakeState.Training
            profile = store.restore()
            if (profile == null) stop(failed = true)
            return@useAudio profile != null
        }
        mutableState.value = WakeState.Training
        mutableSamples.value = 0
        report(null)
        val examples = mutableListOf<List<FloatArray>>()
        try {
            val completed = withTimeoutOrNull(25_000) {
                listenForWakeSamples(store.settings.value.noise) { sample ->
                    examples.add(sample)
                    mutableSamples.value = examples.size
                    examples.size == WakePhrase.EXAMPLE_COUNT
                }
                true
            } == true
            profile = if (completed) WakePhrase.enroll(examples) else null
            if (profile == null) report(if (completed) WakeDiagnostic.Inconsistent else WakeDiagnostic.NoSamples)
            if (rememberProfile && profile != null) {
                store.save(choice.value, profile)
                rememberProfile = false
            }
            profile != null
        } finally {
            mutableState.value = if (profile == null) WakeState.Failed else WakeState.Training
        }
    }

    fun active() { paused.value = false; mutableState.value = WakeState.Active }

    suspend fun verifyPhrase() {
        val current = profile ?: return
        report(WakeDiagnostic.Testing)
        try {
            val matched = withTimeoutOrNull(10_000) {
                audio.useAudio {
                    val settings = store.settings.value
                    listenForWakeSamples(settings.noise, calibrate = settings.calibrate) { current.matches(it, settings.sensitivity) }
                }
                true
            } == true
            report(if (matched) WakeDiagnostic.Matched else WakeDiagnostic.NoMatch)
        } finally {
            if (diagnostic.value == WakeDiagnostic.Testing) report(null)
        }
    }

    fun clearSession() {
        pendingCommand = null
        tickets.clear()
        followUp = null
    }

    fun stop(failed: Boolean = false, reason: WakeDiagnostic? = null) {
        paused.value = false
        profile = null
        clearSession()
        report(reason)
        mutableState.value = if (failed) WakeState.Failed else WakeState.Off
    }

    companion object {
        const val EXTRA_COMMAND_ID = "br.com.jarvis.assistant.COMMAND_ID"
        const val EXTRA_TICKET = "br.com.jarvis.assistant.TICKET"
        const val EXTRA_NAVIGATE_HOME = "br.com.jarvis.assistant.NAVIGATE_HOME"

        fun selected(context: Context): Boolean = VoiceInteractionService.isActiveService(
            context, ComponentName(context, JarvisAssistantService::class.java),
        )
    }
}

class JarvisAssistantService : VoiceInteractionService() {
    private val voice get() = (application as JarvisApplication).assistantVoice

    override fun onReady() {
        super.onReady()
        setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
        voice.bind(this)
    }

    override fun onShutdown() {
        unregisterAssistant()
        super.onShutdown()
    }

    override fun onDestroy() {
        unregisterAssistant()
        super.onDestroy()
    }

    private fun unregisterAssistant() {
        if (!voice.unbind(this)) return
        stopService(Intent(this, JarvisWakeService::class.java))
    }

    override fun onShowSessionFailed(args: Bundle) {
        super.onShowSessionFailed(args)
        voice.report(WakeDiagnostic.LaunchFailed)
    }
}

class JarvisSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        object : VoiceInteractionSession(this) {
            override fun onShow(args: Bundle?, showFlags: Int) {
                setUiEnabled(false)
                super.onShow(args, showFlags)
                if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                    val voice = (application as JarvisApplication).assistantVoice
                    try {
                        startAssistantActivity(Intent(this@JarvisSessionService, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .putExtra(AssistantVoice.EXTRA_TICKET,
                                voice.issueTicket(args?.getBoolean(AssistantVoice.EXTRA_NAVIGATE_HOME) == true,
                                    args?.getString(AssistantVoice.EXTRA_COMMAND_ID))))
                    } catch (_: RuntimeException) {
                        voice.report(WakeDiagnostic.LaunchFailed)
                    }
                }
                hide()
            }
        }
}

class JarvisWakeService : Service() {
    private val voice get() = (application as JarvisApplication).assistantVoice
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listener: Job? = null
    private val screen = MutableStateFlow(Screen(false, true))
    private val call = MutableStateFlow(false)
    private var removeModeListener: (() -> Unit)? = null
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screen.value = currentScreen()
        }
    }
    private var receiverRegistered = false

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
        receiverRegistered = true
        val manager = getSystemService(android.media.AudioManager::class.java)
        call.value = manager.mode != android.media.AudioManager.MODE_NORMAL
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val listener=android.media.AudioManager.OnModeChangedListener { mode ->
                call.value=mode!=android.media.AudioManager.MODE_NORMAL
            }
            manager.addOnModeChangedListener(mainExecutor,listener)
            removeModeListener={ manager.removeOnModeChangedListener(listener) }
        } else {
            scope.launch {
                while (scope.coroutineContext[kotlinx.coroutines.Job]?.isActive == true) {
                    delay(1500)
                    call.value=manager.mode!=android.media.AudioManager.MODE_NORMAL
                }
            }
        }
        screen.value = currentScreen()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || voice.profile == null || !AssistantVoice.selected(this)) {
            voice.audio.interrupt()
            listener?.cancel()
            listener = null
            voice.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (intent?.action == PAUSE) {
                voice.paused.value = true
                voice.audio.interrupt()
                voice.clearSession()
            }
            if (intent?.action == RESUME) voice.paused.value = false
            val notice = notification()
            val manager = getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled() ||
                manager.getNotificationChannel(CHANNEL).importance == NotificationManager.IMPORTANCE_NONE
            ) {
                voice.stop(failed = true, reason = WakeDiagnostic.Notification)
                stopSelf()
                return START_NOT_STICKY
            }
            startForeground(NOTIFICATION, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (_: RuntimeException) {
            voice.stop(failed = true, reason = WakeDiagnostic.Microphone)
            stopSelf()
            return START_NOT_STICKY
        }
        if (listener == null) {
            voice.active()
            scope.launch {
                voice.audio.metrics.collect { stats ->
                    if (stats.phase != AudioPhase.Disabled && voice.state.value == WakeState.Active) {
                        try {
                            getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification())
                        } catch (_: SecurityException) {
                            voice.stop(failed = true, reason = WakeDiagnostic.Notification)
                            stopSelf()
                        }
                    }
                }
            }
            listener = scope.launch {
                val suspended = combine(voice.paused, call, voice.testing) { paused, calling, testing -> paused || calling || testing }
                combine(voice.activityVisible, screen, suspended, voice.audio.demand, voice.store.settings) {
                        visible, state, paused, demand, settings ->
                    (state to visible).takeIf { !paused && demand == 0 && state.allowed(settings) }
                }.collectLatest { state ->
                    if (state != null) monitor(state.first, state.second)
                    else if (voice.audio.demand.value == 0) voice.audio.phase(AudioPhase.Paused)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun screenAvailable(): Boolean = currentScreen().open

    private fun currentScreen() = Screen(getSystemService(PowerManager::class.java).isInteractive,
        getSystemService(KeyguardManager::class.java).run { isKeyguardLocked || isDeviceLocked })

    private suspend fun monitor(state: Screen, visible: Boolean) {
        var failures = 0
        while (AssistantVoice.selected(this) && voice.state.value == WakeState.Active) {
            try {
                voice.audio.useAudio(background = true) {
                    if (state.open && !visible) {
                        val followUp = voice.takeAppFollowUp()
                        when (followUp?.packageName) {
                            GOOGLE_MAPS_PACKAGE -> if (listenForMapsFollowUp(followUp.expiresAt - SystemClock.elapsedRealtime())) {
                                waitForAssistantLaunch()
                                delay(1800)
                                return@useAudio
                            }
                            YOUTUBE_PACKAGE -> listenForYouTube(followUp.expiresAt)
                        }
                    }
                    val phrase = checkNotNull(voice.profile)
                    val prefs = voice.store.settings.value
                    val manager = getSystemService(android.media.AudioManager::class.java)
                    check(manager.mode == android.media.AudioManager.MODE_NORMAL)
                    voice.audio.phase(AudioPhase.Waiting)
                    val combined = state.open && prefs.combined && android.os.Build.VERSION.SDK_INT >= 33
                    val pcm = listenForWakeSamples(prefs.noise, listOf(3.2, 2.5, 2.1)[prefs.energy],
                        calibrate = prefs.calibrate,
                        prefix = if (combined) { frames -> phrase.prefix(frames, prefs.sensitivity) } else null,
                    ) { phrase.matches(it, prefs.sensitivity) }
                    val command = if (pcm == null) null else try {
                        voice.audio.phase(AudioPhase.Transcribing)
                        val started = System.nanoTime()
                        val result = (application as JarvisApplication).voiceEngine.recorded(pcm)
                        if (result != null) voice.audio.transcribed((System.nanoTime() - started) / 1_000_000)
                        result?.let { br.com.jarvis.voice.afterWake(it, getString(voice.choice.value.label)) }
                    } finally {
                        pcm.fill(0)
                    }
                    if (pcm != null && command == null) {
                        voice.report(WakeDiagnostic.Separate)
                        delay(600)
                        return@useAudio
                    }
                    if (voice.testing.value || currentScreen() != state || voice.activityVisible.value != visible || voice.paused.value ||
                        !AssistantVoice.selected(this)) return@useAudio
                    voice.audio.activated()
                    failures = 0
                    feedback(prefs)
                    if (!state.open) {
                        restrictedTurn(prefs)
                    } else if (screenAvailable() && voice.showAssistant(command = command)) {
                        waitForAssistantLaunch()
                    }
                    delay(1800)
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                voice.audio.failed((failure as? VoiceException)?.androidCode)
                if (++failures > 3 || failure is SecurityException) {
                    voice.stop(failed = true, reason = WakeDiagnostic.Microphone)
                    stopSelf()
                    return
                }
                voice.audio.phase(AudioPhase.Recovering)
                delay(1000L shl failures)
            }
        }
    }

    private suspend fun feedback(prefs: VoicePreferences) {
        if (prefs.vibrate) {
            val vibrator=if(android.os.Build.VERSION.SDK_INT>=31)
                getSystemService(android.os.VibratorManager::class.java).defaultVibrator
            else getSystemService(android.os.Vibrator::class.java)
            vibrator.vibrate(
                android.os.VibrationEffect.createOneShot(70, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        }
        if (prefs.tone) {
            val tone = runCatching { android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 45) }
                .getOrNull() ?: return
            try {
                tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 100)
                delay(160)
            } finally {
                tone.release()
            }
        }
    }

    private suspend fun restrictedTurn(prefs: VoicePreferences) {
        val app = application as JarvisApplication
        val answer = if (!prefs.locked) getString(R.string.lock_unlock)
        else if (app.voiceEngine.support().route(false) != RecognitionRoute.OnDevice) {
            getString(R.string.voice_local_required)
        } else {
            voice.audio.phase(AudioPhase.Listening)
            val text = try {
                withTimeoutOrNull(12_000) {
                    app.voiceEngine.recognize(RecognitionRoute.OnDevice, {}, {}, { voice.audio.phase(AudioPhase.Transcribing) })
                } ?: return
            } catch (failure: VoiceException) {
                voice.audio.failed(failure.androidCode)
                return
            }
            when (val command = safeCommand(text)) {
                "time" -> android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date())
                "date" -> android.text.format.DateFormat.getLongDateFormat(this).format(java.util.Date())
                "battery" -> {
                    val level = getSystemService(android.os.BatteryManager::class.java)
                        .getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    if (level !in 0..100) return
                    getString(R.string.lock_battery, level)
                }
                null -> getString(R.string.lock_unlock)
                else -> command
            }
        }
        if (prefs.replies) {
            try {
                voice.audio.playback { app.speechEngine.speak(answer, prefs.speech) {} }
            } catch (_: br.com.jarvis.speech.SpeechException) {
                voice.audio.failed()
            }
        }
    }

    private suspend fun listenForYouTube(launchDeadline: Long) {
        val controls = voice.youtubeControls ?: return
        val engine = (application as JarvisApplication).voiceEngine
        voice.audio.phase(AudioPhase.FollowUp)
        if (engine.support().route(allowSystem = false) != RecognitionRoute.OnDevice) {
            Toast.makeText(this, R.string.youtube_local_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        while (!controls.isYouTubeVisible() && SystemClock.elapsedRealtime() < launchDeadline) delay(250)
        val deadline = SystemClock.elapsedRealtime() + 30 * 60_000L
        Toast.makeText(this, R.string.youtube_listening, Toast.LENGTH_SHORT).takeIf { controls.isYouTubeVisible() }?.show()
        while (controls.isYouTubeVisible() && voice.youtubeControls === controls &&
            screenAvailable() && AssistantVoice.selected(this) && SystemClock.elapsedRealtime() < deadline
        ) {
            val command = try {
                coroutineScope {
                    val utterance = async { engine.recognize(RecognitionRoute.OnDevice, {}, {}, {}) }
                    try {
                        while (!utterance.isCompleted && controls.isYouTubeVisible() &&
                            voice.youtubeControls === controls && SystemClock.elapsedRealtime() < deadline) delay(300)
                        if (utterance.isCompleted) YouTubeCommand.fromSpeech(utterance.await()) else null
                    } finally {
                        utterance.cancel()
                    }
                }
            } catch (error: VoiceException) {
                if (error.reason != VoiceFailure.NoSpeech && error.reason != VoiceFailure.Timeout) {
                    Toast.makeText(this, R.string.youtube_local_unavailable, Toast.LENGTH_LONG).show()
                    return
                }
                null
            }
            if (command == YouTubeCommand.Stop) return
            if (command != null && controls.isYouTubeVisible() && voice.youtubeControls === controls &&
                screenAvailable() && AssistantVoice.selected(this)) controls.execute(command)
            delay(350)
        }
    }

    private fun waitForAssistantLaunch() {
        scope.launch {
            delay(8_000)
            if (voice.diagnostic.value == WakeDiagnostic.Launching) voice.report(WakeDiagnostic.LaunchFailed)
        }
    }

    private suspend fun listenForMapsFollowUp(window: Long): Boolean {
        val text = withTimeoutOrNull(window) {
            val engine = (application as JarvisApplication).voiceEngine
            if (engine.support().route(allowSystem = false) != RecognitionRoute.OnDevice) return@withTimeoutOrNull null
            try {
                engine.recognize(RecognitionRoute.OnDevice, {}, {}, {})
            } catch (_: VoiceException) {
                null
            }
        }
        return text != null && isHomeNavigationCommand(text) && screenAvailable() &&
            !voice.activityVisible.value && AssistantVoice.selected(this) && voice.showAssistant(navigateHome = true)
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.wake_title), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, JarvisWakeService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE)
        val testing = MutableStateFlow(false)
    val paused = voice.paused.value
        val toggle = PendingIntent.getService(this, 1, Intent(this, JarvisWakeService::class.java)
            .setAction(if (paused) RESUME else PAUSE), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(when {
                paused -> getString(R.string.audio_pause)
                voice.audio.metrics.value.phase in setOf(AudioPhase.Waiting, AudioPhase.Disabled) ->
                    getString(R.string.wake_notice, getString(voice.choice.value.label))
                else -> getString(voice.audio.metrics.value.phase.label)
            })
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, getString(if (paused) R.string.wake_resume else R.string.wake_pause), toggle).build())
            .addAction(Notification.Action.Builder(null, getString(R.string.wake_open), open).build())
            .addAction(Notification.Action.Builder(null, getString(R.string.wake_stop), stop).build())
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        if (receiverRegistered) unregisterReceiver(screenReceiver)
        removeModeListener?.invoke()
        removeModeListener=null
        if (voice.state.value == WakeState.Active) voice.stop()
        if (voice.audio.demand.value == 0) voice.audio.phase(AudioPhase.Disabled)
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "jarvis-wake"
        const val PAUSE = "br.com.jarvis.assistant.PAUSE"
        const val RESUME = "br.com.jarvis.assistant.RESUME"
        const val STOP = "br.com.jarvis.assistant.STOP"
        const val NOTIFICATION = 7004
    }
}

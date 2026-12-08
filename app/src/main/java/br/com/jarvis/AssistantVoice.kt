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
}

internal enum class WakeDiagnostic(val label: Int) {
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

internal class AssistantVoice {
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
    private data class Ticket(val token: String, val expiry: Long, val navigateHome: Boolean)
    private var ticket: Ticket? = null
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
        mutableDiagnostic.value = value
    }

    fun showAssistant(navigateHome: Boolean = false): Boolean {
        if (diagnostic.value == WakeDiagnostic.Launching) return false
        val active = service ?: run { report(WakeDiagnostic.Service); return false }
        report(WakeDiagnostic.Launching)
        return try {
            active.showSession(Bundle().apply { putBoolean(EXTRA_NAVIGATE_HOME, navigateHome) }, 0)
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

    fun issueTicket(navigateHome: Boolean): String = UUID.randomUUID().toString().also {
        ticket = Ticket(it, SystemClock.elapsedRealtime() + 8_000, navigateHome)
    }

    fun consumeTicket(value: String?): Boolean? {
        val pending = ticket ?: return null
        if (value != pending.token) return null
        ticket = null
        val fresh = SystemClock.elapsedRealtime() <= pending.expiry
        report(if (fresh) WakeDiagnostic.Opened else WakeDiagnostic.LaunchFailed)
        return pending.navigateHome.takeIf { fresh }
    }

    suspend fun train(): Boolean {
        mutableState.value = WakeState.Training
        mutableSamples.value = 0
        report(null)
        val examples = mutableListOf<List<FloatArray>>()
        try {
            val completed = withTimeoutOrNull(25_000) {
                listenForWakeSamples { sample ->
                    examples.add(sample)
                    mutableSamples.value = examples.size
                    examples.size == WakePhrase.EXAMPLE_COUNT
                }
                true
            } == true
            profile = if (completed) WakePhrase.enroll(examples) else null
            if (profile == null) report(if (completed) WakeDiagnostic.Inconsistent else WakeDiagnostic.NoSamples)
            return profile != null
        } finally {
            mutableState.value = if (profile == null) WakeState.Failed else WakeState.Training
        }
    }

    fun active() { mutableState.value = WakeState.Active }

    suspend fun verifyPhrase() {
        val current = profile ?: return
        report(WakeDiagnostic.Testing)
        try {
            val matched = withTimeoutOrNull(10_000) {
                listenForWakeSamples(current::matches)
                true
            } == true
            report(if (matched) WakeDiagnostic.Matched else WakeDiagnostic.NoMatch)
        } finally {
            if (diagnostic.value == WakeDiagnostic.Testing) report(null)
        }
    }

    fun stop(failed: Boolean = false, reason: WakeDiagnostic? = null) {
        profile = null
        ticket = null
        followUp = null
        report(reason)
        mutableState.value = if (failed) WakeState.Failed else WakeState.Off
    }

    companion object {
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
                                voice.issueTicket(args?.getBoolean(AssistantVoice.EXTRA_NAVIGATE_HOME) == true)))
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
    private val unlocked = MutableStateFlow(false)
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            unlocked.value = intent.action != Intent.ACTION_SCREEN_OFF && screenAvailable()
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
        unlocked.value = screenAvailable()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || voice.profile == null || !AssistantVoice.selected(this)) {
            voice.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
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
        } catch (_: SecurityException) {
            voice.stop(failed = true, reason = WakeDiagnostic.Microphone)
            stopSelf()
            return START_NOT_STICKY
        }
        if (listener == null) {
            voice.active()
            listener = scope.launch {
                combine(voice.activityVisible, unlocked) { visible, ready -> !visible && ready }
                    .collectLatest { canListen ->
                        if (canListen) listen()
                    }
            }
        }
        return START_NOT_STICKY
    }

    private fun screenAvailable(): Boolean = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private suspend fun listen() {
        try {
            val followUp = voice.takeAppFollowUp()
            when (followUp?.packageName) {
                GOOGLE_MAPS_PACKAGE -> if (listenForMapsFollowUp(followUp.expiresAt - SystemClock.elapsedRealtime())) {
                    waitForAssistantLaunch()
                }
                YOUTUBE_PACKAGE -> listenForYouTube(followUp.expiresAt)
            }
            while (screenAvailable() && AssistantVoice.selected(this)) {
                val phrase = voice.profile ?: return
                listenForWakeSamples(phrase::matches)
                if (screenAvailable() && !voice.activityVisible.value && voice.showAssistant()) {
                    waitForAssistantLaunch()
                }
                delay(1_800)
            }
        } catch (error: RuntimeException) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            voice.stop(failed = true, reason = WakeDiagnostic.Microphone)
            stopSelf()
        }
    }

    private suspend fun listenForYouTube(launchDeadline: Long) {
        val controls = voice.youtubeControls ?: return
        val engine = (application as JarvisApplication).voiceEngine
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
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.wake_active))
            .setContentText(getString(R.string.wake_notice))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.wake_stop), stop).build())
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        if (receiverRegistered) unregisterReceiver(screenReceiver)
        if (voice.state.value == WakeState.Active) voice.stop()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "jarvis-wake"
        const val STOP = "br.com.jarvis.assistant.STOP"
        const val NOTIFICATION = 7004
    }
}

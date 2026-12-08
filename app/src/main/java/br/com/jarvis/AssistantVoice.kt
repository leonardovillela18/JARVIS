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
import br.com.jarvis.voice.WakePhrase
import br.com.jarvis.voice.listenForWakeSamples
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class WakeState { Off, Training, Active, Failed }

internal class AssistantVoice {
    private val mutableState = MutableStateFlow(WakeState.Off)
    val state = mutableState.asStateFlow()
    private val mutableActivityVisible = MutableStateFlow(false)
    val activityVisible = mutableActivityVisible.asStateFlow()
    private var visibleActivities = 0
    var service: JarvisAssistantService? = null
    var profile: WakePhrase? = null
        private set
    private var ticket: Pair<String, Long>? = null

    fun activityVisibility(visible: Boolean) {
        visibleActivities = (visibleActivities + if (visible) 1 else -1).coerceAtLeast(0)
        mutableActivityVisible.value = visibleActivities > 0
    }

    fun issueTicket(): String = UUID.randomUUID().toString().also {
        ticket = it to (SystemClock.elapsedRealtime() + 8_000)
    }

    fun consumeTicket(value: String?): Boolean {
        val pending = ticket ?: return false
        if (value != pending.first) return false
        ticket = null
        return SystemClock.elapsedRealtime() <= pending.second
    }

    suspend fun train(): Boolean {
        mutableState.value = WakeState.Training
        val examples = mutableListOf<List<FloatArray>>()
        try {
            val completed = withTimeoutOrNull(18_000) {
                listenForWakeSamples { sample ->
                    examples.add(sample)
                    examples.size == WakePhrase.EXAMPLE_COUNT
                }
                true
            } == true
            profile = if (completed) WakePhrase.enroll(examples) else null
            return profile != null
        } finally {
            mutableState.value = if (profile == null) WakeState.Failed else WakeState.Training
        }
    }

    fun active() { mutableState.value = WakeState.Active }

    fun stop(failed: Boolean = false) {
        profile = null
        ticket = null
        mutableState.value = if (failed) WakeState.Failed else WakeState.Off
    }

    companion object {
        const val EXTRA_TICKET = "br.com.jarvis.assistant.TICKET"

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
        voice.service = this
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
        if (voice.service !== this) return
        voice.service = null
        voice.stop()
        stopService(Intent(this, JarvisWakeService::class.java))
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
                            .putExtra(AssistantVoice.EXTRA_TICKET, voice.issueTicket()))
                    } catch (_: SecurityException) {
                        voice.stop(failed = true)
                        stopService(Intent(this@JarvisSessionService, JarvisWakeService::class.java))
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
            unlocked.value = screenAvailable()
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
                voice.stop(failed = true)
                stopSelf()
                return START_NOT_STICKY
            }
            startForeground(NOTIFICATION, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (_: SecurityException) {
            voice.stop(failed = true)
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
            while (screenAvailable() && AssistantVoice.selected(this)) {
                val phrase = voice.profile ?: return
                listenForWakeSamples(phrase::matches)
                if (screenAvailable() && !voice.activityVisible.value) voice.service?.showSession(Bundle(), 0)
                delay(1_800)
            }
        } catch (error: RuntimeException) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            voice.stop(failed = true)
            stopSelf()
        }
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.wake_title), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, JarvisWakeService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.wake_active))
            .setContentText(getString(R.string.wake_notice))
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

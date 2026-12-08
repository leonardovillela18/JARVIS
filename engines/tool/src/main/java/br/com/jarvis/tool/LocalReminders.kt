package br.com.jarvis.tool

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.UUID

internal object LocalReminders {
    const val channel = "jarvis_reminders"
    const val titleKey = "title"
    private val format = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm").withResolverStyle(ResolverStyle.STRICT)

    fun schedule(context: Context, clock: Clock, whenText: String, title: String): ToolResult {
        val trigger = resolve(clock, whenText) ?: return ToolResult(
            ToolStatus.InvalidCall, "Informe um horário futuro válido nos próximos 30 dias.",
        )
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(
            channel, context.getString(R.string.jarvis_reminder_channel), NotificationManager.IMPORTANCE_DEFAULT,
        ))
        if (notifications.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) {
            return ToolResult(ToolStatus.PermissionDenied, "O canal de lembretes do JARVIS está bloqueado.")
        }
        val intent = Intent(context, ReminderReceiver::class.java)
            .setData(Uri.parse("jarvis-reminder:${UUID.randomUUID()}"))
            .putExtra(titleKey, title)
        val pending = PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
        context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.toEpochMilli(), pending)
        return ToolResult.success("Lembrete agendado para cerca de ${format.format(trigger.atZone(clock.zone))}. O Android pode atrasar a notificação.")
    }

    fun resolve(clock: Clock, value: String): Instant? {
        val now = clock.instant()
        val instant = if (value.startsWith("+")) {
            val minutes = value.drop(1).toLongOrNull() ?: return null
            if (minutes !in 1..43_200) return null
            now.plus(Duration.ofMinutes(minutes))
        } else {
            val local = try {
                LocalDateTime.parse(value, format)
            } catch (_: java.time.DateTimeException) {
                return null
            }
            val offset = clock.zone.rules.getValidOffsets(local).singleOrNull() ?: return null
            local.toInstant(offset)
        }
        return instant.takeIf { it > now && it <= now.plus(Duration.ofDays(30)) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(LocalReminders.titleKey) ?: return
        val id = intent.dataString ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        val notice = Notification.Builder(context, LocalReminders.channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(R.string.jarvis_reminder_title))
            .setContentText(title)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(id, 1, notice)
        } catch (_: SecurityException) {
            // Notification permission may have changed after scheduling.
        }
    }
}

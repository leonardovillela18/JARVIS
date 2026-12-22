package br.com.jarvis.tasks

import android.app.*
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class DueWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = Organization.get(applicationContext)
        val item = store.due(inputData.getString("id").orEmpty(), inputData.getString("due").orEmpty())
            ?: return Result.success()
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        val label = applicationContext.getString(R.string.task_reminder)
        val channel = "organization"
        manager.createNotificationChannel(NotificationChannel(channel, label, NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.areNotificationsEnabled() && manager.getNotificationChannel(channel).importance != NotificationManager.IMPORTANCE_NONE) {
            val notice = Notification.Builder(applicationContext, channel)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(label)
                .setContentText(item.title).setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).build()
            try { manager.notify(item.id, 1, notice) }
            catch (_: SecurityException) { store.log("Notificação bloqueada") }
        } else store.log("Canal de lembretes bloqueado")
        store.advance(item)
        return Result.success()
    }
}

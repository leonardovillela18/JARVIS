package br.com.jarvis

import android.app.*
import android.content.Context
import androidx.work.*
import br.com.jarvis.communication.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*
import java.util.concurrent.TimeUnit

class AlertWorker(context:Context, params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result = delivery.withLock { deliver() }
    private suspend fun deliver():Result = withContext(Dispatchers.IO) {
        val app=applicationContext as JarvisApplication
        val personal=app.personal
        val vault=personal.vault
        if(!app.unlocked() || personal.driving.value)return@withContext Result.success()
        try {
            val p=vault.all()
            val now=LocalDateTime.now()
            val manager=app.getSystemService(NotificationManager::class.java)
            if(p["alerts"]!="on" || !manager.areNotificationsEnabled() ||
                now.hour !in (p["start"]?.toIntOrNull()?:8)..(p["end"]?.toIntOrNull()?:20) ||
                now.dayOfWeek.value.toString() !in p["days"].orEmpty() ||
                manager.currentInterruptionFilter!=NotificationManager.INTERRUPTION_FILTER_ALL)
                return@withContext Result.success()
            val interval=p["frequency"]?.toIntOrNull()?:60
            val time=System.currentTimeMillis()
            if(time-(p["lastAlert"]?.toLongOrNull()?:0L)<interval*60000L)return@withContext Result.success()
            val trigger=inputData.getString("event")
            if(trigger!=null && p["desktopAlerts"]!="on")return@withContext Result.success()
            val calendar=if(app.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)==android.content.pm.PackageManager.PERMISSION_GRANTED)
                personal.agenda.range(time,time+1800000) else emptyList()
            if(calendar.any { it.start<=time })return@withContext Result.success()
            val level=app.getSystemService(android.os.BatteryManager::class.java).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val overdue=app.organizer.store.items.first().count { !it.done && it.kind=="tarefa" && it.due.isNotEmpty() && LocalDateTime.parse(it.due)<now }
            val priority=InboxService.current?.available(history=false)?.count { it.important }?:0
            val base=when {
                trigger=="available" -> app.getString(R.string.pa_pc_online)
                trigger=="transfer" -> app.getString(R.string.pa_transfer)
                calendar.isNotEmpty() -> app.getString(R.string.pa_next)
                priority>0 -> app.getString(R.string.pa_priority_notice,priority)
                level in 0..(p["battery"]?.toIntOrNull()?:20) -> app.getString(R.string.pa_low)
                now.hour==p["daily"]?.toIntOrNull() -> personal.briefing("resumo rapido local")
                now.hour==p["lunch"]?.toIntOrNull() -> app.getString(R.string.pa_lunch)
                overdue>0 -> app.getString(R.string.pa_late,overdue)
                else -> return@withContext Result.success()
            }
            val content=if(!app.intelligence.suggest.value || trigger!=null) base else when {
                calendar.isNotEmpty() && base==app.getString(R.string.pa_next) -> base+" "+app.getString(R.string.intel_route)
                overdue>0 && base==app.getString(R.string.pa_late,overdue) -> base+" "+app.getString(R.string.intel_due)
                else -> base
            }
            val kind=when {
                trigger!=null -> trigger
                calendar.isNotEmpty() -> "calendar"
                priority>0 -> "priority"
                level in 0..(p["battery"]?.toIntOrNull()?:20) -> "battery"
                now.hour==p["daily"]?.toIntOrNull() -> "daily"
                now.hour==p["lunch"]?.toIntOrNull() -> "lunch"
                else -> "due"
            }
            val key=now.toLocalDate().toString()+"-"+kind
            if(p["sent.$kind"]==key)return@withContext Result.success()
            if(p["lastKey"]==key || !app.unlocked() || personal.driving.value || vault.all()["alerts"]!="on")
                return@withContext Result.success()
            val quiet=p["sound"]!="on"
            val channel=if(quiet)"personal.silent" else "personal.normal"
            val label=app.getString(R.string.pa_alerts)
            manager.createNotificationChannel(NotificationChannel(channel,label,
                if(quiet) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT).apply { enableVibration(!quiet) })
            manager.notify(4635,Notification.Builder(app,channel).setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(label).setVisibility(Notification.VISIBILITY_SECRET).setContentText(content)
                .setStyle(Notification.BigTextStyle().bigText(content)).setAutoCancel(true).build())
            vault.set("sent.$kind",key)
            vault.set("lastKey",key)
            vault.set("lastAlert",time.toString())
            Result.success()
        }catch(e:CancellationException){throw e}catch(_:Exception){Result.failure()}
    }
    companion object {
        private val delivery=Mutex()
        suspend fun desktop(context:Context,event:String) {
            try {
                val prefs=Vault.get(context).all()
                if(prefs["alerts"]!="on" || prefs["desktopAlerts"]!="on")return
                val work=OneTimeWorkRequestBuilder<AlertWorker>().setInputData(workDataOf("event" to event)).build()
                WorkManager.getInstance(context).enqueueUniqueWork("personal-event-$event",ExistingWorkPolicy.KEEP,work)
            } catch(e:CancellationException){throw e}catch(_:Exception){ /* Falha no aviso não altera o resultado da transferência. */ }
        }
        fun configure(context:Context,enabled:Boolean) {
            val work=WorkManager.getInstance(context)
            if(enabled)work.enqueueUniquePeriodicWork("personal-alerts",ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<AlertWorker>(30,TimeUnit.MINUTES).build())
            else work.cancelUniqueWork("personal-alerts")
        }
    }
}

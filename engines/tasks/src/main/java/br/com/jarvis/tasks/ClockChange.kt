package br.com.jarvis.tasks

import android.content.*
import androidx.work.*

class ClockChange: BroadcastReceiver() {
    override fun onReceive(context:Context, intent:Intent) {
        if (intent.action !in listOf(Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED))return
        WorkManager.getInstance(context).enqueueUniqueWork("organization.clock",ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<RescheduleWorker>().build())
    }
}

class RescheduleWorker(context:Context, params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        Organization.get(applicationContext).resetClock()
        return Result.success()
    }
}

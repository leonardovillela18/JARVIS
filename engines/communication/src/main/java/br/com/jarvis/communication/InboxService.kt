package br.com.jarvis.communication

import android.app.*
import android.content.*
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.*
import org.json.JSONArray

fun Context.unlocked() = !getSystemService(KeyguardManager::class.java).isDeviceLocked
fun Context.listenerAccess() = getSystemService(NotificationManager::class.java)
    .isNotificationListenerAccessGranted(ComponentName(this, InboxService::class.java))

class InboxService : NotificationListenerService() {
    companion object {
        @Volatile var current: InboxService? = null
            private set
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val vault by lazy { Vault.get(this) }
    override fun onListenerConnected() { current = this }
    override fun onListenerDisconnected() {
        if (current === this) current = null
        if(!listenerAccess())scope.launch { vault.forget() }
    }
    override fun onDestroy() {
        if(current === this)current=null
        scope.cancel()
        super.onDestroy()
    }
    private fun preview(s: StatusBarNotification, prefs: Map<String,String>): Notice? {
        val pkg = s.packageName
        if (!permitted(pkg, prefs["apps"].orEmpty().split(',').toSet()) || pkg == packageName ||
            s.isOngoing || s.user != android.os.Process.myUserHandle()) return null
        val n = s.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || n.visibility == Notification.VISIBILITY_SECRET) return null
        val from = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return null
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return null
        if (!safe("$from $text") || from.length > 100 || text.isBlank()) return null
        val category = prefs["category:$pkg"] ?: when (pkg) {
            "com.google.android.gm","com.microsoft.teams","com.microsoft.office.outlook" -> "Trabalho"
            "com.google.android.calendar" -> "Compromissos"
            "com.instagram.android","com.discord" -> "Redes sociais"
            "com.whatsapp","org.telegram.messenger" -> "Pessoal"
            else -> "Outros"
        }
        return Notice(s.key,pkg,from,text.take(300),s.postTime,category,
            priority(from,prefs["priority"].orEmpty()) || n.category == Notification.CATEGORY_CALL)
    }
    override fun onNotificationPosted(s: StatusBarNotification) {
        if (!unlocked() || s.packageName == packageName) return
        scope.launch {
            try {
                val prefs = vault.all()
                val hours = prefs["hours"]?.toIntOrNull() ?: return@launch
                if (hours !in 1..168 || !unlocked() || !listenerAccess()) return@launch
                val row = preview(s,prefs) ?: return@launch
                val data = JSONArray(listOf(row.key,row.pkg,row.sender,row.body,row.at,row.category,row.important))
                vault.set("history:"+row.key,data.toString(),row.at + hours*3600000L)
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }
    suspend fun available(query: String = "", since: Long = 0, history: Boolean = true): List<Notice> {
        check(unlocked() && listenerAccess())
        val prefs = vault.all(history)
        val past = if (!history || prefs["hours"].isNullOrBlank()) emptyList() else
            prefs.filterKeys { it.startsWith("history:") }.values.map { encoded ->
                val j = JSONArray(encoded)
                Notice(j.getString(0),j.getString(1),j.getString(2),j.getString(3),j.getLong(4),j.getString(5),j.getBoolean(6))
            }
        val active = activeNotifications.orEmpty().mapNotNull { preview(it,prefs) }
        check(unlocked() && listenerAccess())
        return notices(active + past,prefs["apps"].orEmpty().split(',').toSet(),since,query)
    }
    suspend fun reply(row: Notice, message: String) {
        val prefs = vault.all()
        val source = activeNotifications.single { it.key == row.key }
        check(row.pkg in listOf("com.whatsapp","com.whatsapp.w4b") && preview(source,prefs) == row)
        val action = source.notification.actions.orEmpty().single { it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY }
        val input = action.remoteInputs.single { it.allowFreeFormInput }
        val intent = Intent()
        RemoteInput.addResultsToIntent(arrayOf(input),intent,Bundle().apply { putCharSequence(input.resultKey,message) })
        check(unlocked() && listenerAccess() && action.actionIntent.creatorPackage == row.pkg)
        action.actionIntent.send(this,0,intent)
    }
}

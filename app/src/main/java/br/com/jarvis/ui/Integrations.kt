package br.com.jarvis.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.*
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.jarvis.*
import br.com.jarvis.R
import br.com.jarvis.communication.*
import br.com.jarvis.tasks.Entry
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalDateTime

internal class IntegrationModel(app:Application):AndroidViewModel(app) {
    val jarvis=app as JarvisApplication
    val assistant=jarvis.personal
    private val state=MutableStateFlow<Map<String,String>>(emptyMap())
    val settings=state.asStateFlow()
    private val status=MutableStateFlow("")
    val message=status.asStateFlow()
    private val running=MutableStateFlow(false)
    val busy=running.asStateFlow()
    private val notices=MutableStateFlow<List<Notice>>(emptyList())
    val inbox=notices.asStateFlow()
    fun updateInbox(rows:List<Notice>){ notices.value=rows.toList() }
    fun report(label:Int) { status.value=jarvis.getString(label) }
    fun clearResult() { status.value=""; updateInbox(emptyList()); assistant.mail.dismiss() }
    fun runAction(action:suspend ()->String) {
        if(!running.compareAndSet(false,true))return
        viewModelScope.launch {
            try {
                val response=withContext(Dispatchers.IO) { check(jarvis.unlocked());action() }
                if(jarvis.unlocked())status.value=response
            } catch(e:CancellationException){throw e}catch(_:Exception){report(R.string.pa_error)}
            finally { running.value=false }
        }
    }
    suspend fun refresh() {
        if(!jarvis.unlocked())return
        state.value=assistant.vault.all().filterKeys { !it.startsWith("history:") && it!="lastKey" }
    }
    fun save(data:Map<String,String>,wipe:Boolean=false) = runAction {
        if(wipe)assistant.vault.forget()
        data.forEach { (key,value)->assistant.vault.set(key,value.ifBlank { null }) }
        refresh()
        jarvis.getString(R.string.pa_saved)
    }
}

@Composable private fun Action(label:Int,enabled:Boolean=true,execute:()->Unit) {
    OutlinedButton(onClick=execute,enabled=enabled){Text(stringResource(label))}
}
@Composable private fun Input(label:Int,initial:String="",multi:Boolean=false):MutableState<String> {
    val state=remember(initial){mutableStateOf(initial)}
    OutlinedTextField(state.value,{state.value=it.take(2000)},singleLine=!multi,label={Text(stringResource(label))},modifier=Modifier.fillMaxWidth())
    return state
}
@Composable private fun Option(label:Int,initial:Boolean):MutableState<Boolean> {
    val state=remember(initial){mutableStateOf(initial)}
    Row { Checkbox(state.value,{state.value=it});Text(stringResource(label)) }
    return state
}

@Composable
internal fun Integrations(chat:(String)->Unit) {
    val model=viewModel<IntegrationModel>()
    val app=model.jarvis
    val assistant=model.assistant
    val prefs by model.settings.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val labels=stringArrayResource(R.array.pa_sections)
    var page by remember { mutableIntStateOf(0) }
    var permissionUpdate by remember { mutableIntStateOf(0) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){permissionUpdate++}
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            permissionUpdate++
            try { model.refresh() } catch(e:CancellationException){throw e} catch(_:Exception){model.report(R.string.pa_error)}
        }
    }
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_STOP)model.clearResult()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); model.clearResult() }
    }
    var dialog by remember { mutableStateOf<Pair<String,()->Unit>?>(null) }
    fun confirm(text:String, action:()->Unit){dialog=text to action}
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { dialog=null }
    val request=when(page) {
        0,2 -> Manifest.permission.READ_CONTACTS
        4 -> Manifest.permission.READ_CALENDAR
        6 -> Manifest.permission.ACCESS_COARSE_LOCATION
        9 -> if(Build.VERSION.SDK_INT>=33)Manifest.permission.POST_NOTIFICATIONS else null
        else -> null
    }
    val granted=remember(request,permissionUpdate){request==null || context.checkSelfPermission(request)==android.content.pm.PackageManager.PERMISSION_GRANTED}
    val listener=remember(permissionUpdate){app.listenerAccess()}
    val share=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null)confirm(app.getString(R.string.pa_shareconfirm)) {
            val intent=Intent(Intent.ACTION_SEND).setType(context.contentResolver.getType(uri)?:"application/octet-stream")
                .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent,null))
        }
    }
    FlowRow(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        labels.forEachIndexed { i,label ->
            FilterChip(page==i,{page=i;model.clearResult()},label={Text(label)})
        }
    }
    JarvisPanel {
        Text(labels[page],style=MaterialTheme.typography.titleMedium)
        if(request!=null) {
            Text(stringResource(if(granted)R.string.pa_available else R.string.pa_permission))
            if(!granted)Action(R.string.pa_grant){permission.launch(request)}
        }
        if(page==1 || page==5) {
            Text(stringResource(if(!listener)R.string.pa_permission else if(InboxService.current!=null)R.string.pa_connected else R.string.pa_disconnected))
            Action(R.string.pa_access){context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))}
        }
        key(page) {
            when(page) {
                0 -> {
                    val name by Input(R.string.pa_names)
                    val body by Input(R.string.pa_msg)
                    Action(R.string.pa_preview,granted && name.isNotBlank()){chat(if(body.isBlank())"abra a conversa da $name" else "mande para $name que $body")}
                    Action(R.string.pa_share){share.launch(arrayOf("*/*"))}
                }
                1 -> {
                    Text(stringResource(R.string.pa_privacy))
                    val defaults=listOf("com.whatsapp","com.whatsapp.w4b","com.instagram.android","org.telegram.messenger","com.discord",
                        "com.google.android.gm","com.microsoft.office.outlook","com.microsoft.teams","com.google.android.calendar","com.google.android.apps.messaging")
                    val allowed=prefs["apps"].orEmpty().split(',').filter(String::isNotBlank)
                    var apps by remember(allowed){mutableStateOf(allowed.toSet())}
                    val other by Input(R.string.pa_other)
                    val categories=stringArrayResource(R.array.pa_categories)
                    var changes by remember { mutableStateOf(mapOf<String,String>()) }
                    (defaults+allowed+other.trim()).distinct().filter { it.isNotBlank() }.forEach { pkg ->
                        val valid=permitted(pkg,setOf(pkg)) && pkg.matches(Regex("[a-zA-Z0-9_.]+")) && pkg!=app.packageName
                        Row {
                            Checkbox(pkg in apps,{apps=if(it)apps+pkg else apps-pkg},enabled=valid)
                            Text(pkg)
                        }
                        if(pkg in apps) {
                            val key="category:$pkg"
                            val current=changes[key]?:prefs[key]
                            TextButton(onClick={changes=changes+(key to categories[(categories.indexOf(current.orEmpty())+1)%categories.size])}) {
                                Text(current?:stringResource(R.string.pa_category))
                            }
                        }
                    }
                    val hours by Input(R.string.pa_history,prefs["hours"]?:"0")
                    Action(R.string.pa_save,hours.toIntOrNull() in 0..168){
                        confirm(app.getString(R.string.pa_reset)){
                            model.save(changes+mapOf("apps" to apps.joinToString(","),"hours" to if(hours=="0")"" else hours),true)
                            model.updateInbox(emptyList())
                        }
                    }
                    val filter by Input(R.string.pa_search)
                    Action(R.string.pa_status,listener){model.runAction {
                        val rows=requireNotNull(InboxService.current).available(filter)
                        model.updateInbox(rows.take(50))
                        summary(rows)
                    }}
                    val rows by model.inbox.collectAsStateWithLifecycle()
                    if(listener)rows.forEach { Text("${it.category} • ${it.pkg} • ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it.at))}\n${it.sender} • ${it.body}") }
                }
                2 -> {
                    val priority by Input(R.string.pa_priority,prefs["priority"].orEmpty())
                    val fav by Input(R.string.pa_favorite,prefs["favorite"].orEmpty())
                    val name by Input(R.string.pa_names)
                    val relationship by Input(R.string.pa_relationship,prefs["relation:"+fold(name)].orEmpty())
                    Action(R.string.pa_save){model.save(mapOf("priority" to priority,"favorite" to fav)+
                        if(name.isNotBlank())mapOf("relation:"+fold(name) to relationship) else emptyMap())}
                    var results by remember { mutableStateOf(emptyList<Person>()) }
                    Action(R.string.pa_search,granted && name.isNotBlank()){model.runAction {
                        results=assistant.people(name,false)
                        if(results.isEmpty())app.getString(R.string.pa_missing) else ""
                    }}
                    prefs.filterKeys { it.startsWith("relation:") }.forEach { (key,value) -> Text(key.removePrefix("relation:")+" • "+value) }
                    results.take(10).forEach { person ->
                        Text(person.name+" • "+person.number)
                        Action(R.string.pa_number){confirm(person.name+" • "+person.number){ model.save(mapOf("number:"+person.id to person.number)) }}
                    }
                }
                3 -> MailPanel(model,::confirm)
                4 -> {
                    Action(R.string.pa_today,granted){chat(app.getString(R.string.pa_today))}
                    val title by Input(R.string.pa_subject)
                    val start by Input(R.string.pa_when)
                    val duration by Input(R.string.pa_duration,"60")
                    val place by Input(R.string.pa_place)
                    Action(R.string.pa_event,title.isNotBlank() && duration.toIntOrNull() in 1..1440){
                        confirm(app.getString(R.string.pa_calendar)+"\n$title • $start • $duration min • $place") {
                            model.runAction { assistant.agenda.open(title,LocalDateTime.parse(start.replace(' ','T')),duration.toInt(),place,"");"" }
                        }
                    }
                }
                5 -> {
                    Action(R.string.pa_song,listener){chat(app.getString(R.string.pa_song))}
                    val name by Input(R.string.pa_media)
                    val id by Input(R.string.pa_playlist)
                    val url by Input(R.string.pa_video)
                    Action(R.string.pa_save,name.isNotBlank() && (id.isNotBlank() || url.isNotBlank())) {
                        model.save(buildMap {
                            if(id.isNotBlank())put("playlist:"+fold(name),id)
                            if(url.isNotBlank())put("video:"+fold(name),url)
                        })
                    }
                }
                6 -> {
                    Action(R.string.pa_current,granted){chat(app.getString(R.string.pa_current))}
                    val name by Input(R.string.pa_route)
                    Action(R.string.pa_maps,name.isNotBlank()){chat("abra a rota para $name")}
                    Action(R.string.pa_waze,name.isNotBlank()){chat("me leve para $name no waze")}
                }
                7 -> {
                    val driving by assistant.driving.collectAsStateWithLifecycle()
                    Text(stringResource(R.string.pa_safety))
                    Action(if(driving)R.string.pa_stop else R.string.pa_driving){assistant.driving.value=!driving}
                }
                8 -> {
                    Text(stringResource(R.string.pa_briefhelp))
                    val sources by Input(R.string.pa_brief,prefs["brief"]?:"agenda,tarefas,bateria,prioridade")
                    val length by Input(R.string.pa_length,prefs["length"]?:"5")
                    Action(R.string.pa_save,length.toIntOrNull() in 1..9){model.save(mapOf("brief" to sources,"length" to length))}
                    Action(R.string.pa_summary){chat(app.getString(R.string.pa_summary))}
                }
                9 -> {
                    Text(stringResource(R.string.pa_rules))
                    val enabled by Option(R.string.pa_enable,prefs["alerts"]=="on")
                    val desktop by Option(R.string.pa_desktop_alerts,prefs["desktopAlerts"]=="on")
                    val sound by Option(R.string.pa_sound,prefs["sound"]=="on")
                    val start by Input(R.string.pa_start,prefs["start"]?:"8")
                    val end by Input(R.string.pa_end,prefs["end"]?:"20")
                    val days by Input(R.string.pa_days,prefs["days"]?:"1234567")
                    val frequency by Input(R.string.pa_frequency,prefs["frequency"]?:"60")
                    val battery by Input(R.string.pa_battery,prefs["battery"]?:"20")
                    val daily by Input(R.string.pa_daily,prefs["daily"]?:"8")
                    val lunch by Input(R.string.pa_lunchtime,prefs["lunch"]?:"12")
                    Action(R.string.pa_save,(!enabled||granted) && listOf(start,end,daily,lunch).all { it.toIntOrNull() in 0..23 } &&
                        start.toInt()<=end.toInt() && battery.toIntOrNull() in 0..100 && frequency.toIntOrNull() in 30..1440) {
                        model.save(mapOf("desktopAlerts" to if(desktop)"on" else "off","alerts" to if(enabled)"on" else "off","sound" to if(sound)"on" else "off","start" to start,
                            "end" to end,"days" to days,"frequency" to frequency,"battery" to battery,"daily" to daily,"lunch" to lunch))
                        AlertWorker.configure(app,enabled)
                    }
                }
                10 -> {
                    Text(stringResource(R.string.pa_profile))
                    Action(R.string.pa_clear){confirm(app.getString(R.string.pa_clear_hint)){model.runAction {
                        AlertWorker.configure(app,false)
                        assistant.clearDraft()
                        assistant.mail.clear()
                        assistant.vault.clear()
                        model.refresh()
                        app.getString(R.string.pa_saved)
                    }}}
                }
            }
        }
        if(busy)LinearProgressIndicator()
        if(message.isNotEmpty())Text(message)
    }
    dialog?.let { (question,action) ->
        AlertDialog(onDismissRequest={dialog=null},text={Text(question)},confirmButton={
            TextButton(onClick={dialog=null;action()}){Text(stringResource(R.string.pa_confirm))}
        },dismissButton={TextButton(onClick={dialog=null}){Text(stringResource(R.string.pa_cancel))}})
    }
}

@Composable
private fun MailPanel(model:IntegrationModel, confirm:(String,()->Unit)->Unit) {
    val app=model.jarvis
    val mail=model.assistant.mail
    val context=LocalContext.current
    val auth=remember(context){ Identity.getAuthorizationClient(context) }
    val connected by mail.connected.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    var authorizing by remember { mutableStateOf(false) }
    LaunchedEffect(connected,refresh) {
        if(connected) {
            while(listOf("readonly","send","compose").any { mail.authorized(it) }) delay(15000)
            mail.clear()
        }
    }
    fun accept(result:AuthorizationResult) {
        mail.accept(requireNotNull(result.accessToken),result.grantedScopes)
        refresh++
        model.report(R.string.pa_connected)
    }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        authorizing=false
        try { accept(auth.getAuthorizationResultFromIntent(result.data)) }
        catch(_:Exception){model.report(R.string.pa_error)}
    }
    fun authorize(scope:String) {
        if(authorizing)return
        authorizing=true
        val request=AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(gmailScope+scope))).build()
        auth.authorize(request).addOnSuccessListener { result ->
            try {
                if(result.hasResolution())launcher.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent)).build())
                else { authorizing=false; accept(result) }
            } catch(_:Exception){authorizing=false;model.report(R.string.pa_error)}
        }.addOnFailureListener { authorizing=false; model.report(R.string.pa_error) }
    }
    Text(stringResource(R.string.pa_gmail))
    key(connected,refresh) {
        Text(stringResource(if(connected && listOf("readonly","send","compose").any { mail.authorized(it) })R.string.pa_connected else R.string.pa_disconnected))
        Action(R.string.pa_read){authorize("readonly")}
        Action(R.string.pa_draft){authorize("compose")}
        Action(R.string.pa_send){authorize("send")}
        Action(R.string.pa_disconnect,connected && !authorizing){model.runAction {
            app.getString(if(mail.revoke())R.string.pa_revoked else R.string.pa_localout)
        }}
        val search by Input(R.string.pa_query,"is:unread")
        Action(R.string.pa_search,mail.authorized()){model.runAction { mail.search("q:$search",true) }}
    }
    val rows by mail.results.collectAsStateWithLifecycle()
    var to by Input(R.string.pa_to)
    var subject by Input(R.string.pa_subject)
    var body by Input(R.string.pa_body,multi=true)
    rows.forEach { row ->
        Text(row.sender + " • " + row.subject)
        Action(R.string.pa_reply) {
            to=row.sender.substringAfter('<').substringBefore('>').trim()
            subject="Re: "+row.subject
            body=""
        }
        Action(R.string.pa_import) { subject=row.subject; to=""; body="" }
        Regex("""\b\d{1,2}/\d{1,2}(?:/\d{2,4})?\b""").find(row.excerpt+" "+row.subject)?.let {
            Text(stringResource(R.string.pa_possible,it.value))
        }
    }
    Text(stringResource(R.string.pa_email_hint))
    val busy by model.busy.collectAsStateWithLifecycle()
    for(send in listOf(false,true)) {
        val label=if(send)R.string.pa_submit else R.string.pa_create
        Action(label,!busy && !authorizing && connected && mail.authorized(if(send)"send" else "compose") && to.isNotBlank() && body.isNotBlank()){
            confirm(app.getString(label)+"?\n$to\n$subject\n$body"){model.runAction {
                mail.compose(to,subject,body,send)
                app.getString(R.string.pa_accepted)
            }}
        }
    }
    val whenText by Input(R.string.pa_when)
    Action(R.string.pa_event,subject.isNotBlank() && whenText.isNotBlank()){
        confirm(app.getString(R.string.pa_calendar)+"\n"+subject+" • "+whenText){
            model.runAction { model.assistant.agenda.open(subject,LocalDateTime.parse(whenText.replace(' ','T')),60,"","");"" }
        }
    }
    Action(R.string.pa_task,subject.isNotBlank()) {
        confirm(app.getString(R.string.pa_confirmtask)+"\n"+subject){model.runAction {
            check(app.organizer.store.items.first().none { it.title==subject && !it.done && it.kind=="tarefa" })
            app.organizer.store.save(Entry(title=subject,kind="tarefa"))
            app.getString(R.string.pa_savedtask)
        }}
    }
}

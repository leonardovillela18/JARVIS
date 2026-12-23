package br.com.jarvis.ui

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.jarvis.*
import br.com.jarvis.R
import br.com.jarvis.ai.AIProvider
import br.com.jarvis.desktop.desktopAction
import br.com.jarvis.memory.MemoryKind
import br.com.jarvis.voice.RecognitionRoute
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

private enum class Condition { OK, OFF, PERMISSION, CONFIG, ABSENT, OFFLINE, ERROR, PENDING, UNSUPPORTED }

private suspend fun inspectHealth(app:JarvisApplication):List<Condition> = withContext(Dispatchers.IO) {
    val list=mutableListOf<Condition>()
    suspend fun checkOne(block:suspend ()->Condition) {
        list+=try { withTimeoutOrNull(8000) { block() } ?: Condition.ERROR }
        catch(c:CancellationException){throw c}catch(_:Exception){Condition.ERROR}
    }
    fun pending(on:Boolean)=if(on)Condition.PENDING else Condition.CONFIG
    fun permission(p:String)=app.checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED
    checkOne {
        val voice=app.voiceEngine.support()
        when {
            !permission(Manifest.permission.RECORD_AUDIO)->Condition.PERMISSION
            voice.route(false)==RecognitionRoute.OnDevice -> Condition.PENDING
            voice.systemAvailable && !app.intelligence.offline -> Condition.CONFIG
            else -> Condition.ABSENT
        }
    }
    checkOne { if(app.speechEngine.voices().isEmpty())Condition.ABSENT else Condition.PENDING }
    checkOne { when(app.assistantVoice.state.value) {
        WakeState.Off -> Condition.OFF
        WakeState.Failed -> Condition.ERROR
        else -> Condition.PENDING
    } }
    checkOne { pending(app.models.installed().isNotEmpty()) }
    checkOne { if(app.intelligence.offline)Condition.OFF else pending(app.aiEngine.options().provider==AIProvider.Gemini) }
    checkOne { if(app.intelligence.offline)Condition.OFF else pending(app.internet.enabled.value) }
    checkOne { app.memory.observe(MemoryKind.Preference,1).first();Condition.OK }
    checkOne { app.organizer.store.items.first();Condition.OK }
    checkOne { if(app.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) Condition.OK else Condition.PERMISSION }
    checkOne { when {
        !app.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)->Condition.UNSUPPORTED
        !permission(Manifest.permission.CAMERA)->Condition.PERMISSION
        else->Condition.PENDING
    } }
    checkOne {
        if(app.desktops.targets().isEmpty())Condition.CONFIG
        else if(app.desktops.state.value.machines.any { it.status==br.com.jarvis.desktop.Link.Offline }) Condition.OFFLINE
        else Condition.PENDING
    }
    checkOne { pending(app.smartHome.linked.value!=null) }
    checkOne { if(permission(Manifest.permission.READ_CALENDAR))Condition.PENDING else Condition.PERMISSION }
    checkOne { pending(app.personal.mail.authorized()) }
    for(pkg in listOf("com.spotify.music","com.whatsapp","com.google.android.youtube","com.waze","com.google.android.apps.maps"))
        checkOne { if(app.packageManager.getLaunchIntentForPackage(pkg)==null) Condition.ABSENT else Condition.PENDING }
    checkOne { app.organizer.store.routines();Condition.OK }
    checkOne { if(VoiceLab.inspect("Abre o zap").intent=="Open") Condition.OK else Condition.ERROR }
    list.toList()
}

@Composable internal fun HealthScreen(open:(Destination)->Unit) {
    val app=LocalContext.current.applicationContext as JarvisApplication
    val scope=rememberCoroutineScope()
    val names=stringArrayResource(R.array.health_names)
    val labels=stringArrayResource(R.array.health_states)
    val machines by app.desktops.state.collectAsStateWithLifecycle()
    var result by remember { mutableStateOf(emptyList<Condition>()) }
    var busy by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf("") }
    fun perform(block:suspend ()->Unit) {
        busy=true
        scope.launch {
            try { block() }catch(c:CancellationException){throw c}
            catch(_:Exception){ detail=app.getString(R.string.lab_error) }
            finally { busy=false }
        }
    }
    JarvisPanel {
        Text(stringResource(R.string.health_title),style=MaterialTheme.typography.titleLarge)
        TextButton({open(Destination.VoiceLab)}){Text(stringResource(R.string.lab_title))}
        Text(stringResource(R.string.health_note))
        Button({perform { result=inspectHealth(app) }},enabled=!busy){ Text(stringResource(R.string.health_run)) }
        if(busy)LinearProgressIndicator()
        if(result.isNotEmpty()) {
            val rows=result.mapIndexed { i,state -> names[i]+" · "+labels[state.ordinal] }
            rows.forEach { Text(it) }
            ExportReport(rows.joinToString("\n"))
        }
        Text(stringResource(R.string.health_external),style=MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.health_setup))
        TextButton({open(Destination.Integrations)}){Text(stringResource(R.string.pa_title))}
    }
    JarvisPanel {
        Text(stringResource(R.string.nav_computers),style=MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.health_pc))
        OutlinedButton({perform {
            detail=""
            app.desktops.refresh()
            if(app.desktops.state.value.machines.isEmpty()) detail=app.getString(R.string.health_empty)
        }},enabled=!busy){Text(stringResource(R.string.health_connect))}
        machines.machines.forEach { pc ->
            Text(stringResource(R.string.health_machine,pc.name,pc.status.name,pc.desktopVersion.ifBlank{"—"},
                pc.version,pc.updated.takeIf { it>0 }?.let { java.util.Date(it).toString() }?:"—",pc.latencyMs?.toString()?:"—"))
            if(pc.version!=1)Text(stringResource(R.string.health_version))
            val tests=stringArrayResource(R.array.health_tests)
            listOf("state","overview","disks","catalog","probe").forEachIndexed { i,verb ->
                OutlinedButton({perform {
                    detail=""
                    val bytes=if(verb=="probe") java.security.SecureRandom().generateSeed(256) else null
                    val arg=bytes?.joinToString("") { "%02x".format(it) }.orEmpty()
                    val reply=app.desktops.request(pc.id,if(i==0)verb else desktopAction(verb,arg))
                    val summary=if(bytes!=null && reply.ok) {
                        val hash=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
                        app.getString(if(hash==reply.message)R.string.health_match else R.string.health_corrupt)
                    }else reply.message.take(1500)
                    detail=pc.name+" · "+tests[i]+" · "+summary
                }},enabled=!busy && pc.status==br.com.jarvis.desktop.Link.Online && (i==0 || pc.version==1)){
                    Text(tests[i])
                }
            }
        }
        Text(detail)
        TextButton({open(Destination.Computers)}){Text(stringResource(R.string.nav_computers))}
    }
}

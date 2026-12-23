package br.com.jarvis.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.jarvis.*
import br.com.jarvis.R
import br.com.jarvis.voice.*
import kotlinx.coroutines.*

@Composable internal fun ExportReport(report:String) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var message by remember { mutableIntStateOf(0) }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if(uri!=null) scope.launch {
            message=try {
                withContext(Dispatchers.IO) { requireNotNull(context.contentResolver.openOutputStream(uri,"wt"))
                    .bufferedWriter().use { it.write(report) } }
                R.string.lab_saved
            } catch(c:CancellationException){throw c} catch(_:Exception){ R.string.lab_error }
        }
    }
    OutlinedButton({export.launch("jarvis-diagnostico.txt")}) { Text(stringResource(R.string.lab_export)) }
    if(message!=0)Text(stringResource(message))
}

@Composable internal fun VoiceLabScreen(chat:ChatState) {
    val app=LocalContext.current.applicationContext as JarvisApplication
    val assistant=app.assistantVoice
    val choice by assistant.choice.collectAsStateWithLifecycle()
    val scope=rememberCoroutineScope()
    var limit by remember { mutableIntStateOf(10) }
    var rows by remember { mutableStateOf(emptyList<VoiceLab.Trial>()) }
    var wakes by remember { mutableStateOf(emptyList<Boolean>()) }
    var detail by remember { mutableStateOf("") }
    var rms by remember { mutableStateOf<Int?>(null) }
    var running by remember { mutableStateOf<Job?>(null) }
    val ready=running==null && !chat.busy
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        detail=app.getString(if(it)R.string.lab_retry else R.string.lab_denied)
    }
    DisposableEffect(assistant) {
        assistant.testing.value=true
        onDispose { running?.cancel(); assistant.testing.value=false }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { running?.cancel(); detail=""; rms=null }
    fun test(wake:Boolean) {
        if(app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        rms=null
        detail=app.getString(R.string.lab_wait)
        running=scope.launch(start=CoroutineStart.LAZY) {
            val start=SystemClock.elapsedRealtime()
            var alternatives=emptyList<String>()
            var provider="—"
            try {
                if(wake) {
                    if(assistant.profile==null) {
                        detail=app.getString(R.string.lab_train)
                        return@launch
                    }
                    assistant.verifyPhrase()
                    val matched=assistant.diagnostic.value==WakeDiagnostic.Matched
                    wakes=wakes+matched
                    detail=app.getString(if(matched) R.string.lab_hit else R.string.lab_miss)
                } else assistant.audio.useAudio {
                    val route=app.voiceEngine.support().route(chat.voice.allowSystem && !app.intelligence.offline)
                        ?: throw VoiceException(VoiceFailure.Unavailable)
                    provider=route.name
                    val raw=app.voiceEngine.probe(route,{ rms=it.toInt() },{ alternatives=it })
                    val latency=SystemClock.elapsedRealtime()-start
                    val expected=VoiceLab.phrases[rows.size]
                    val before=System.nanoTime()
                    val reading=VoiceLab.inspect(raw)
                    val us=(System.nanoTime()-before)/1000
                    val trial=VoiceLab.trial(expected,raw,latency)
                    rows=rows+trial
                    detail=app.getString(R.string.lab_detail,alternatives.firstOrNull()?:raw,
                        alternatives.drop(1).joinToString(" • "),reading.finalText,reading.intent,latency,us,provider,
                        app.getString(if(trial.text)R.string.lab_hit else R.string.lab_diff))
                }
            }catch(c:CancellationException){throw c}
            catch(e:Exception) {
                if(wake) wakes=wakes+false
                else rows=rows+VoiceLab.trial(VoiceLab.phrases[rows.size],null,SystemClock.elapsedRealtime()-start)
                detail=app.getString(R.string.lab_error)+" · "+provider+" · "+
                    ((e as? VoiceException)?.reason?.name?:"—")+"\n"+alternatives.joinToString(" • ")
            }finally { running=null }
        }
        running?.start()
    }
    JarvisPanel {
        Text(stringResource(R.string.lab_about))
        Row { listOf(10,25,50,100).forEach { size ->
            FilterChip(limit==size,{limit=size},{Text(size.toString())},enabled=ready && rows.isEmpty())
        } }
        Text(stringResource(R.string.lab_progress,rows.size,limit))
        VoiceLab.phrases.getOrNull(rows.size)?.takeIf { rows.size<limit }?.let { Text(it,style=MaterialTheme.typography.titleMedium) }
        Button({test(false)},enabled=ready && rows.size<limit){Text(stringResource(R.string.lab_command))}
        Text(stringResource(R.string.lab_phrase,stringResource(choice.label)))
        OutlinedButton({test(true)},enabled=ready){Text(stringResource(R.string.lab_wake))}
        OutlinedButton({wakes=wakes+false},enabled=ready){Text(stringResource(R.string.lab_manual))}
        if(running!=null)Button({running?.cancel();detail=""}) { Text(stringResource(android.R.string.cancel)) }
        rms?.let { Text(stringResource(R.string.lab_rms,it)) }
        Text(detail)
        val report=VoiceLab.report(rows,wakes)
        Text(report)
        ExportReport(report)
        TextButton({rows=emptyList();wakes=emptyList();detail="";rms=null},enabled=ready){Text(stringResource(R.string.lab_reset))}
    }
}

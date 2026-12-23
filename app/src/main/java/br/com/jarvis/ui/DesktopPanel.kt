package br.com.jarvis.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.com.jarvis.JarvisApplication
import br.com.jarvis.R
import br.com.jarvis.desktop.*
import java.io.File
import kotlinx.coroutines.*

private val controls = listOf(
    "overview state uptime".split(" "),
    "cpu ram gpu temperature disks network".split(" "),
    "catalog running launch minimize maximize restore focus close force".split(" "),
    "topcpu topram topdisk hung usage".split(" "),
    "folders list search today biggest info mkdir rename copy move view trash preview organize".split(" "),
    "upload download sendtext gettext".split(" "),
    "audio media outputs louder quieter volume mute unmute mic micoff micon pause play next previous".split(" "),
    "capture".split(" "),
    "lock sleep hibernate restart shutdown schedule abort".split(" "),
    "projects editor folder branch changes commit repo build test".split(" "),
    "game gamervolume endgame".split(" "),
    "apps".split(" "),
)
private val noArgs = ("overview state uptime cpu ram gpu temperature disks network topcpu topram topdisk hung folders " +
    "gettext audio media outputs louder quieter mute unmute mic micoff micon pause play next previous lock sleep hibernate " +
    "restart shutdown abort projects endgame apps").split(" ")

@Composable
internal fun DesktopPanel(machine: Machine, shared: Uri? = null, initial: Pair<String,String>? = null) {
    val context = LocalContext.current
    val gateway = (context.applicationContext as JarvisApplication).desktops
    val scope = rememberCoroutineScope()
    val sections = stringArrayResource(R.array.control_sections)
    val labels = stringArrayResource(R.array.control_labels)
    val verbs = controls.flatten()
    fun label(verb: String) = labels[verbs.indexOf(verb)]
    var open by remember { mutableStateOf(shared != null || initial != null) }
    var selected by remember { mutableIntStateOf(if (initial != null) controls.indexOfFirst { initial.first in it }.coerceAtLeast(0) else if (shared != null) 5 else 0) }
    var input by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(initial?.takeUnless { it.first in listOf("upload", "download", "sendtext") }) }
    var result by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableLongStateOf(0) }
    var history by remember { mutableStateOf(emptyList<String>()) }
    var cached by remember { mutableStateOf<File?>(null) }
    var picture by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var analyze by remember { mutableStateOf(false) }
    var external by remember { mutableStateOf(false) }
    var destination by remember { mutableStateOf("") }
    val failed = stringResource(R.string.control_failed)
    val folder = remember { File(context.cacheDir, "desktop-control").apply { mkdirs() } }
    DisposableEffect(Unit) {
        folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3600000 }?.forEach { it.delete() }
        onDispose { cached?.delete() }
    }
    fun start(verb: String, arg: String, uri: Uri? = null) {
        if (job != null) return
        progress = 0
        result = ""
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                when (verb) {
                    "upload", "download", "capture" -> {
                        val transfer = DesktopTransfer(gateway, machine.id)
                        val update: (Long, Long) -> Unit = { bytes, _ -> progress = bytes }
                        if (verb == "upload") withContext(Dispatchers.IO) {
                            requireNotNull(context.contentResolver.openInputStream(requireNotNull(uri))).use {
                                transfer.copy(arg, input = it, progress = update)
                            }
                        } else {
                            val image = verb == "capture"
                            val file = File.createTempFile("pc-", if (image) ".png" else ".bin", folder)
                            try {
                                val bitmap = withContext(Dispatchers.IO) {
                                    file.outputStream().use { transfer.copy(arg, output = it, capture = image, progress = update) }
                                    if (image) BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 2 }) else null
                                }
                                cached?.delete()
                                cached = file
                                picture = bitmap
                                destination = if (image) "monitor.png" else arg.substringAfterLast('/')
                            } finally { if (cached != file) file.delete() }
                        }
                        result = context.getString(R.string.control_done)
                        if(verb!="capture")br.com.jarvis.AlertWorker.desktop(context.applicationContext,"transfer")
                    }
                    "analyze" -> {
                        val app = context.applicationContext as JarvisApplication
                        val jpeg = withContext(Dispatchers.Default) {
                            java.io.ByteArrayOutputStream().use { stream ->
                                check(requireNotNull(picture).compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, stream))
                                stream.toByteArray()
                            }
                        }
                        result = app.aiEngine.analyzeImage(context.getString(R.string.control_question), jpeg).answer
                    }
                    "save" -> {
                        withContext(Dispatchers.IO) {
                            requireNotNull(context.contentResolver.openOutputStream(requireNotNull(uri), "wt")).use { out ->
                                requireNotNull(cached).inputStream().use { it.copyTo(out) }
                            }
                        }
                        result = context.getString(R.string.control_saved)
                    }
                    else -> {
                        val action = if (verb in listOf("state","uptime","cpu","ram","temperature","lock","restart","shutdown","apps"))
                            verb else desktopAction(verb, arg)
                        result = gateway.request(machine.id, action).message
                    }
                }
            } catch (e: CancellationException) {
                result = failed
                throw e
            } catch (e: TransferFailure) { result = e.reason }
            catch (_: Exception) { result = failed }
            finally {
                if (verb !in listOf("save", "analyze")) history = (listOf(label(verb)) + history).take(8)
                job = null
            }
        }
        job?.start()
    }
    var uploadPath by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) start("upload", uploadPath, uri)
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        if (uri != null) start("save", "", uri)
    }
    if (machine.updated > 0) Text(stringResource(R.string.control_updated,
        java.text.DateFormat.getTimeInstance().format(java.util.Date(machine.updated))))
    OutlinedButton(onClick = { open = !open }) { Text(stringResource(R.string.control_title)) }
    if (!open) return
    if (machine.version < 1) { Text(stringResource(R.string.control_update)); return }
    Text(stringResource(R.string.control_help))
    sections.forEachIndexed { index, title ->
        if (shared == null || index == 5) {
            TextButton(enabled = job == null, onClick = { selected = index; input = ""; result = "" }) {
                Text(if (selected == index) "▾ $title" else "› $title")
            }
            if (selected == index) {
                if (index in 4..5) Text(stringResource(R.string.control_files))
                if (index == 7) Text(stringResource(R.string.control_monitor))
                if (controls[index].any { it !in noArgs }) OutlinedTextField(input, { input = it.take(2048) },
                    label = { Text(stringResource(R.string.control_input)) }, singleLine = true, enabled = job == null)
                controls[index].filter { shared == null || it == "upload" }.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { verb ->
                            OutlinedButton(modifier = Modifier.weight(1f), enabled = job == null &&
                                (verb in noArgs || verb in listOf("catalog","running") || input.isNotBlank()),
                                onClick = { pending = verb to if (verb in noArgs) "" else input.trim() }) {
                                Text(label(verb))
                            }
                        }
                    }
                }
                if (job != null) {
                    LinearProgressIndicator()
                    Text(stringResource(R.string.control_wait))
                    if (progress > 0) Text(stringResource(R.string.control_progress, progress))
                    TextButton(onClick = { job?.cancel() }) { Text(stringResource(R.string.pc_cancel)) }
                }
                if (result.isNotBlank()) androidx.compose.foundation.text.selection.SelectionContainer { Text(result) }
            }
        }
    }
    picture?.let { bitmap ->
        var zoom by remember(bitmap) { mutableFloatStateOf(1f) }
        var offset by remember(bitmap) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        val transform = rememberTransformableState { scale, pan, _ ->
            zoom = (zoom * scale).coerceIn(1f, 8f)
            offset = if (zoom == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan
        }
        Image(bitmap.asImageBitmap(), stringResource(R.string.control_monitor),
            Modifier.fillMaxWidth().height(240.dp).clipToBounds().transformable(transform)
                .graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = offset.x, translationY = offset.y))
        TextButton(enabled = job == null, onClick = { analyze = true }) { Text(stringResource(R.string.control_analyze)) }
        TextButton(onClick = { external = true }) { Text(stringResource(R.string.control_share)) }
    }
    if (cached != null) Button(enabled = job == null, onClick = { save.launch(destination) }) { Text(stringResource(R.string.control_save)) }
    if (history.isNotEmpty()) Text(stringResource(R.string.control_history) + " • " + history.joinToString())
    if (analyze) AlertDialog(onDismissRequest = { analyze = false },
        text = { Text(stringResource(R.string.control_gemini)) },
        confirmButton = { TextButton(onClick = { analyze = false; start("analyze", "") }) { Text(stringResource(R.string.pc_confirm)) } },
        dismissButton = { TextButton(onClick = { analyze = false }) { Text(stringResource(R.string.pc_cancel)) } })
    if (external) AlertDialog(onDismissRequest = { external = false },
        text = { Text(stringResource(R.string.control_external)) },
        confirmButton = { TextButton(onClick = {
            external = false
            try {
                val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".desktop", requireNotNull(cached))
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
            } catch (_: Exception) { result = failed }
        }) { Text(stringResource(R.string.pc_confirm)) } })
    pending?.let { (verb, arg) ->
        AlertDialog(onDismissRequest = { pending = null }, text = {
            Text(stringResource(R.string.control_confirm, label(verb), machine.name + " • " + machine.id,
                if (verb == "force") arg + " " + stringResource(R.string.control_force) else arg))
        }, confirmButton = {
            TextButton(onClick = {
                pending = null
                if (verb == "sendtext") input = ""
                if (verb == "upload" && shared == null) { uploadPath = arg; pick.launch(arrayOf("*/*")) }
                else start(verb, arg, shared)
            }) { Text(stringResource(R.string.pc_confirm)) }
        }, dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.pc_cancel)) } })
    }
}

package br.com.jarvis.vision

import android.content.*
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.*
import java.math.BigDecimal

internal fun values(text: String, currency: Boolean): List<BigDecimal> {
    val prefix = if (currency) """(?:R\$|\$)\s*""" else ""
    return Regex(prefix + """-?(?:\d{1,3}(?:\.\d{3})+|\d+)(?:,\d+)?""").findAll(text)
        .mapNotNull { it.value.replace(Regex("""[R\$.\s]"""), "").replace(',', '.').toBigDecimalOrNull() }.toList()
}

@Composable
internal fun DocumentActions(queries: VisionQueryEngine, text: String, photo: Bitmap, code: Boolean,
                             busy: Boolean, ask: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember(text) { mutableStateOf("") }
    var confirm by remember(text) { mutableStateOf(false) }
    fun perform(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                status = context.getString(R.string.document_ok)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { status = context.getString(R.string.query_failure) }
        }
    }
    val uri = Uri.parse(text)
    FlowRow {
        TextButton(onClick = { perform {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("JARVIS", text))
        } }) { Text(stringResource(R.string.document_copy)) }
        TextButton(onClick = { perform {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text), null))
        } }) { Text(stringResource(R.string.document_share)) }
        TextButton(onClick = { perform { requireNotNull(queries.saveNote).invoke(text) } }) {
            Text(stringResource(R.string.document_note))
        }
        TextButton(onClick = { perform { requireNotNull(queries.readText).invoke(text) } }, enabled = !busy) {
            Text(stringResource(R.string.document_read))
        }
        TextButton(onClick = { queries.export.value = photo }) { Text(stringResource(R.string.document_pdf)) }
        val translate = stringResource(R.string.document_translate)
        TextButton(onClick = { ask(translate) }, enabled = !busy) { Text(translate) }
        if (code && uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null) {
            TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.document_link)) }
        }
        for (money in listOf(true, false)) {
            val amounts = remember(text, money) { values(text, money) }
            if (amounts.isNotEmpty()) TextButton(onClick = {
                status = (amounts.joinToString(" + ") { it.toPlainString() } + " = " +
                    amounts.reduce(BigDecimal::add).toPlainString()).replace('.', ',')
            }) { Text(stringResource(if (money) R.string.document_money else R.string.document_numbers)) }
        }
    }
    if (status.isNotEmpty()) Text(status)
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, text = { Text(text) },
        confirmButton = { TextButton(onClick = {
            confirm = false
            perform { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        }) { Text(stringResource(R.string.document_link)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.query_cancel)) } })
}

/** Registered outside the camera surface so onStop can still release CameraX. */
@Composable
fun DocumentExport(queries: VisionQueryEngine) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photo by queries.export.collectAsState()
    var launched by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val image = queries.export.value
        queries.export.value = null
        launched = false
        if (uri != null) scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    requireNotNull(image)
                    val pdf = PdfDocument()
                    try {
                        val page = pdf.startPage(PdfDocument.PageInfo.Builder(image.width, image.height, 1).create())
                        try { page.canvas.drawBitmap(image, 0f, 0f, null) }
                        finally { pdf.finishPage(page) }
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { pdf.writeTo(it) }
                    } finally { pdf.close() }
                }
                R.string.document_ok
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { R.string.query_failure }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(photo) {
        if (photo != null && !launched) {
            launched = true
            try { picker.launch("JARVIS.pdf") }
            catch (_: ActivityNotFoundException) {
                queries.export.value = null
                launched = false
                android.widget.Toast.makeText(context, R.string.query_failure, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
}

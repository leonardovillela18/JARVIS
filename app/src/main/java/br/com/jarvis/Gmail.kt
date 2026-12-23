package br.com.jarvis

import br.com.jarvis.communication.safe
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.util.Base64
import javax.net.ssl.HttpsURLConnection

internal const val gmailScope = "https://www.googleapis.com/auth/gmail."
internal fun validSession(until: Long, now: Long, scopes: Set<String>, required: String) =
    now < until && gmailScope+required in scopes

internal data class MailPreview(val sender:String,val subject:String,val excerpt:String)
internal class Gmail {
    private val previews=MutableStateFlow<List<MailPreview>>(emptyList())
    val results=previews.asStateFlow()
    fun dismiss() { previews.value=emptyList() }
    private var token: String? = null
    private var scopes = emptySet<String>()
    private var until = 0L
    val connected = MutableStateFlow(false)
    @Synchronized fun accept(access: String, granted: List<String>) {
        require(access.isNotBlank() && granted.any { it.startsWith(gmailScope) })
        dismiss()
        token=access
        scopes=granted.toSet()
        until=android.os.SystemClock.elapsedRealtime()+45*60000
        connected.value=true
    }
    @Synchronized fun authorized(required:String="readonly") = token!=null &&
        validSession(until,android.os.SystemClock.elapsedRealtime(),scopes,required)
    @Synchronized fun clear() {
        dismiss()
        token=null
        scopes=emptySet()
        until=0
        connected.value=false
    }
    suspend fun revoke() = withContext(Dispatchers.IO) {
        val value=synchronized(this@Gmail){token.also { clear() }} ?: return@withContext false
        val connection=URL("https://oauth2.googleapis.com/revoke").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout=8000
            connection.readTimeout=8000
            connection.doOutput=true
            connection.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
            connection.outputStream.use { it.write(("token="+URLEncoder.encode(value,"UTF-8")).toByteArray()) }
            connection.responseCode==200
        } finally { connection.disconnect() }
    }
    private fun request(path:String, required:String, data:JSONObject?=null):JSONObject {
        val access=synchronized(this){ check(authorized(required)); requireNotNull(token) }
        val connection=URL("https://gmail.googleapis.com/gmail/v1/users/me/$path").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout=6000
            connection.readTimeout=8000
            connection.setRequestProperty("Authorization","Bearer $access")
            if(data!=null) {
                connection.doOutput=true
                connection.setRequestProperty("Content-Type","application/json")
                connection.outputStream.use { it.write(data.toString().toByteArray()) }
            }
            if(connection.responseCode==401) synchronized(this){ if(token==access)clear() }
            check(connection.responseCode in 200..299)
            val result=connection.inputStream.bufferedReader().use { it.readText() }
            check(synchronized(this){token==access})
            return JSONObject(result)
        } finally { connection.disconnect() }
    }
    suspend fun search(text:String, display:Boolean=false) = withContext(Dispatchers.IO) {
        val session=synchronized(this@Gmail) { check(authorized()); token }
        if(display)dismiss()
        val rows=mutableListOf<MailPreview>()
        val query=when {
            text.startsWith("q:") -> text.drop(2)
            "anexo" in text -> "has:attachment"
            "assunto " in text -> "subject:"+text.substringAfter("assunto ")
            "importante" in text -> "is:important newer_than:1d"
            "faculdade" in text -> "faculdade"
            "hoje" in text -> "after:"+java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()
            "ontem" in text -> "newer_than:2d older_than:1d"
            "remetente " in text -> "from:"+text.substringAfter("remetente ")
            "recentes" in text -> "newer_than:7d"
            "nao lidos" in text || "novo" in text -> "is:unread"
            else -> error("Use a pesquisa por remetente ou assunto")
        }
        val ids=request("messages?maxResults=5&q="+URLEncoder.encode(query,"UTF-8"),"readonly").optJSONArray("messages")
            ?: return@withContext "Nenhum e-mail nessa busca."
        val results=mutableListOf<String>()
        for(i in 0 until ids.length()) {
            ensureActive()
            val id=ids.getJSONObject(i).getString("id")
            require(id.matches(Regex("[a-zA-Z0-9_-]+")))
            val msg=request("messages/$id?format=full&fields=snippet%2Cpayload%2Fheaders","readonly")
            val headers=msg.getJSONObject("payload").getJSONArray("headers")
            fun header(key:String)=(0 until headers.length()).map { headers.getJSONObject(it) }
                .firstOrNull { it.getString("name").equals(key,true) }?.optString("value").orEmpty()
            val line=header("From")+" • "+header("Subject")+" • "+msg.optString("snippet")
            if(safe(line)) {
                results+=line.take(280)
                rows+=MailPreview(header("From"),header("Subject"),msg.optString("snippet").take(250))
            } else results+="Conteúdo potencialmente sensível oculto."
        }
        synchronized(this@Gmail) {
            check(token==session)
            if(display)previews.value=rows.toList()
        }
        "Amostra de e-mails • "+results.joinToString("\n")
    }
    suspend fun compose(to:String,subject:String,body:String,send:Boolean) = withContext(Dispatchers.IO) {
        require(to.matches(Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[A-Za-z]{2,}")) && body.isNotBlank())
        fun encode(value:String)=Base64.getEncoder().encodeToString(value.toByteArray())
        val raw="To: $to\r\nSubject: =?UTF-8?B?${encode(subject)}?=\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n"+encode(body).chunked(76).joinToString("\r\n")
        val message=JSONObject().put("raw",Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray()))
        val result=if(send)request("messages/send","send",message) else request("drafts","compose",JSONObject().put("message",message))
        check(result.getString("id").isNotBlank())
    }
}

package br.com.jarvis

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import br.com.jarvis.communication.*
import br.com.jarvis.memory.MemoryKind
import br.com.jarvis.tasks.Entry
import br.com.jarvis.tool.*
import br.com.jarvis.utility.normalize
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.*
import java.time.format.DateTimeFormatter

internal class PersonalAssistant(val app: JarvisApplication) {
    val vault = Vault.get(app)
    val agenda = Agenda(app)
    val mail = Gmail()
    val driving = MutableStateFlow(false)
    private val store get() = app.organizer.store
    @Volatile private var pending: Pair<Person,String>? = null
    fun clearDraft() { pending=null }
    private val params = mapOf("tipo" to ToolParameter.Text("Integração",20),"pedido" to ToolParameter.Text("Pedido pessoal",1000))
    fun definitions() = listOf(
        ToolDefinition("consultarPessoal","Consulta privada",params,localOnly=true,privateTurn=true,timeoutMillis=20000) {
            withContext(Dispatchers.IO) {
                if(it.text("tipo")=="agenda" && app.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                    return@withContext ToolResult(ToolStatus.PermissionDenied,"Autorize a Agenda em Integrações.")
                val result = read(it.text("tipo"),normalize(it.text("pedido")))
                check(app.unlocked())
                ToolResult.success(result,true)
            }
        },
        ToolDefinition("autorizarPessoal","Ação pessoal",params,localOnly=true,privateTurn=true,timeoutMillis=30000,
            prepare = { call -> withContext(Dispatchers.IO) { prepare(call.text("tipo"),call.text("pedido")) } }) { error("Prévia necessária") }
    )

    private fun reject(reason:String) = ToolPreparation.Rejected(ToolResult(ToolStatus.Unavailable,reason))
    private fun approve(prompt:String, run:suspend ()->String) = ToolPreparation.Ready(prompt) {
        withContext(Dispatchers.IO) {
            check(app.unlocked() && app.toolForeground)
            ToolResult.success(run(),true)
        }
    }
    fun launch(intent:Intent) {
        check(app.unlocked())
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    suspend fun people(name:String, preferences:Boolean=true):List<Person> = withContext(Dispatchers.IO) {
        val query=fold(name).removePrefix("minha ").removePrefix("meu ")
        val alias=app.memory.observe(MemoryKind.Preference,200).first().singleOrNull {
            it.title=="Apelido de contato: "+query && !it.recall
        }?.text
        val people=mutableListOf<Person>()
        app.contentResolver.query(Phone.CONTENT_URI,arrayOf(Phone.CONTACT_ID,Phone.DISPLAY_NAME,Phone.NUMBER),null,null,null)!!.use { cursor ->
            while(cursor.moveToNext()) {
                ensureActive()
                val person=Person(cursor.getLong(0),cursor.getString(1)?:continue,cursor.getString(2)?:continue)
                people.add(person)
            }
        }
        val candidates=matches(people,alias?:query)
        if (!preferences || candidates.map { it.id }.distinct().size != 1) return@withContext candidates
        val prefs=vault.all()
        candidates.filter { person ->
            val preferred=prefs["number:"+person.id]
            preferred==null || preferred==person.number
        }
    }

    private suspend fun prepare(kind:String, raw:String):ToolPreparation {
        val text=normalize(raw)
        if (driving.value && kind !in setOf("maps","whatsapp","search")) return reject("Faça isso quando estiver estacionado em segurança.")
        when(kind) {
            "priority" -> {
                val name=text.removePrefix("adicione ").removePrefix("o ").removePrefix("a ").substringBefore(" aos contatos")
                return approve("Priorizar notificações com o nome $name?") {
                    vault.set("priority",(vault.all()["priority"].orEmpty().split(',')+name).filter(String::isNotBlank).distinct().joinToString(","))
                    "Prioridade atualizada."
                }
            }
            "reply" -> {
                val service=InboxService.current ?: return reject("Autorize as notificações em Integrações.")
                val row=service.available(history=false).filter { it.pkg in listOf("com.whatsapp","com.whatsapp.w4b") }.singleOrNull()
                    ?:return reject("Preciso de uma única notificação ativa de WhatsApp para responder.")
                val message=raw.substringAfter(" que ","").trim()
                if(message.isBlank() || !safe(message))return reject("Revise o texto antes de responder.")
                return approve("Responder à notificação de ${row.sender} em ${row.pkg} com “$message”?") {
                    service.reply(row,message)
                    "Resposta entregue à ação do aplicativo. Envio e leitura não verificados."
                }
            }
            "whatsapp" -> {
                if(app.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)!=android.content.pm.PackageManager.PERMISSION_GRANTED && text!="abra o whatsapp" && !text.startsWith("cancele"))
                    return reject("Autorize Contatos em Integrações.")
                if(text=="cancele a mensagem" || text=="cancele a mensagem preparada")return approve("Descartar a mensagem preparada?") {
                    pending=null
                    "Mensagem descartada."
                }
                if(text=="abra o whatsapp" && driving.value)return reject("Abra o aplicativo quando estiver estacionado.")
                if(text=="abra o whatsapp")return approve("Abrir WhatsApp?") {
                    launch(requireNotNull(app.packageManager.getLaunchIntentForPackage("com.whatsapp")))
                    "Abertura solicitada."
                }
                val previous=pending
                val parts=messageParts(raw)
                val editing=text.startsWith("corrija") || text.startsWith("revise") || text.contains("mensagem preparada") || text.startsWith("confirme")
                val name=parts?.first ?: if(editing) previous?.first?.name else
                    Regex("""^abra a conversa (?:d[aoe] |com (?:o |a )?)(.+)$""").matchEntire(text)?.groupValues?.get(1)
                if(name==null)return reject("Diga o nome e o texto da mensagem. Para corrigir, diga corrija a mensagem para e o novo texto.")
                val person=people(name).singleOrNull() ?: return reject("Contato ausente ou ambíguo. Confira o nome completo e o número preferencial.")
                if(editing && person!=previous?.first)return reject("O destinatário mudou. Prepare novamente.")
                val body=parts?.second ?: if(text.startsWith("corrija")) raw.substringAfter(" para ","") else if(editing) previous!!.second else ""
                if(!safe(body) || text.startsWith("corrija") && body.isBlank())return reject("Revise a mensagem sem incluir dados sensíveis.")
                val number=whatsapp(person.number)
                val draft=text.startsWith("prepare") || text.startsWith("corrija") || text.startsWith("revise") || driving.value
                return approve("${if(draft) "Preparar" else "Abrir WhatsApp para"} ${person.name}, final ${number.takeLast(4)} • “$body”?") {
                    check(people(name).singleOrNull()==person)
                    if(draft) {
                        pending=person to body
                        "Rascunho em memória. Diga confirme a mensagem quando estiver estacionado ou puder revisar."
                    } else {
                        val url=Uri.parse("https://wa.me/$number").buildUpon().apply { if(body.isNotEmpty())appendQueryParameter("text",body) }.build()
                        launch(Intent(Intent.ACTION_VIEW,url).setPackage("com.whatsapp"))
                        pending=null
                        "Abertura solicitada. Confira a conversa e confirme o envio no WhatsApp."
                    }
                }
            }
            "event" -> return event(text)
            "lunch" -> {
                val duration=app.organizer.profile.values.first()["horario de almoco"]?.let { br.com.jarvis.utility.minutes(it) }
                    ?:return reject("Cadastre a duração do almoço no perfil.")
                val time=hour(text.replace(","," ")) ?: return reject("Informe a hora de saída.")
                val due=LocalDate.now().atTime(time).plusMinutes(duration.toLong()-5)
                if(due<=LocalDateTime.now())return reject("O horário do alerta já passou.")
                return approve("Criar lembrete de retorno às ${due.toLocalTime()}?") {
                    store.save(Entry(kind="tarefa",title="Retorno do almoço",due=due.toString(),remind=true))
                    "Alerta registrado, sujeito a atraso do Android."
                }
            }
            "reminder" -> return reminder(text)
            "mail" -> {
                if (text.startsWith("envie") || text.startsWith("prepare") || text.startsWith("crie") || text.startsWith("transforme"))
                    return reject("Revise o destinatário e o texto em Integrações, E-mail.")
                if (!mail.authorized())return reject("Autorize a leitura do Gmail em Integrações.")
                return approve("Consultar Gmail? $raw") { mail.search(text) }
            }
            "distance" -> {
                val places=raw.substringAfter("entre ","").split(" e ")
                if(places.size!=2 || places.any(String::isBlank))return reject("Informe dois locais separados por e.")
                return approve("Consultar o geocodificador do Android para ${places.joinToString(" e ")}?") {
                    distance(app,places)
                }
            }
            "maps","search" -> {
                if(driving.value && kind=="search" && "playlist" !in text)return reject("Faça a busca quando estiver estacionado em segurança.")
                val target=destination(app,text,vault.all())
                return approve(if(kind=="maps")"Abrir rota ou pesquisa para ${text.take(180)}?" else "Abrir ${text.take(180)}?") { launch(target); "Abertura solicitada. Confira o resultado no aplicativo." }
            }
        }
        return reject("Pedido indisponível.")
    }

    private suspend fun read(kind:String,text:String):String {
        check(app.unlocked())
        return when(kind) {
            "contact" -> {
                if(driving.value)return "Consulte o número quando estiver estacionado."

                val rows=people(text.substringAfter("telefone ").substringAfter(" "))
                if(rows.size!=1)"Contato ausente ou ambíguo." else rows.single().let { it.name+" • "+it.number }
            }
            "driving" -> {
                driving.value = "encerre" !in text && "cheguei" !in text
                if(driving.value)"Modo dirigir ativo. Use a voz. Estacione para revisar mensagens." else "Modo dirigir encerrado."
            }
            "inbox" -> {
                val service=InboxService.current ?: return "Autorize o acesso e escolha aplicativos em Integrações."
                val query=when {
                    "whatsapp" in text -> "whatsapp"
                    "mensagem da " in text -> text.substringAfter("mensagem da ")
                    "recebida da " in text -> text.substringAfter("recebida da ")
                    "mensagem do " in text -> text.substringAfter("mensagem do ")
                    text.startsWith("pesquise notificacoes ") -> text.substringAfter("notificacoes ")
                    else -> ""
                }
                val since=if("duas horas" in text) System.currentTimeMillis()-7200000 else 0L
                val rows=service.available(since=since).filter {
                    val matches=when {
                        query=="whatsapp" -> it.pkg=="com.whatsapp" || it.pkg=="com.whatsapp.w4b"
                        text.startsWith("pesquise notificacoes ") -> query in fold(it.sender+" "+it.body+" "+it.category)
                        query!="" -> fold(it.sender)==query
                        else -> true
                    }
                    matches && (!driving.value && "prioritari" !in text && "importante" !in text || it.important)
                }
                if(driving.value)"${rows.size} prévias prioritárias."
                else if(text.startsWith("leia") && rows.isNotEmpty()) "Prévia parcial • "+rows.take(if("ultima" in text)1 else 4).joinToString(" • ") {
                    "${it.sender} em ${it.pkg} às ${Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).toLocalTime().withNano(0)} • ${it.body}"
                } else summary(rows)
            }
            "privateFallback" -> "Use Integrações para revisar esse pedido privado."
            "where" -> locate(app)
            "agenda" -> if(driving.value)"Consulte a agenda quando estiver estacionado." else if(app.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)==android.content.pm.PackageManager.PERMISSION_GRANTED) agendaRead(text) else "Autorize a Agenda em Integrações."
            "media" -> media(app,text)
            "brief" -> briefing(text)
            "due" -> store.items.first().filter { it.remind && !it.done && (LocalDateTime.parse(it.due)<LocalDateTime.now())==("atrasados" in text) }
                .sortedBy { it.due }.take(8).joinToString(" • ") { it.title+" "+it.due }.ifEmpty { "Nenhum lembrete nesse período." }
            else -> error("Pedido desconhecido")
        }
    }

    private fun agendaRead(text:String):String {
        if(text=="meus calendarios")return agenda.calendars().joinToString().ifBlank { "Nenhum calendário visível." }
        if(text.startsWith("agenda entre ")) {
            val dates=text.removePrefix("agenda entre ").split(" e ").map {
                LocalDate.parse(it,DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT))
            }
            require(dates.size==2)
            return agenda.range(dates.first().atStartOfDay().millis(),dates.last().plusDays(1).atStartOfDay().millis())
                .take(20).joinToString(" • ") { it.label() }.ifBlank { "Sem eventos visíveis nesse período." }
        }
        val date=relative(text)
        val start=date.atStartOfDay()
        val limit=when {
            "semana" in text -> 7L
            "proximo" in text -> 90L
            else -> 1L
        }
        val events=agenda.range(start.millis(),start.plusDays(limit).millis())
        if(text=="agenda de hoje pela manha") {
            val morning=events.filter { it.overlaps(start.millis(),start.plusHours(12).millis()) }.sortedBy { it.start }
            val conflict=morning.zipWithNext().any { (a,b) -> b.start<a.end }
            val free=(8..11).map { start.plusHours(it.toLong()) }.firstOrNull { at ->
                at>LocalDateTime.now() && morning.none { it.overlaps(at.millis(),at.plusHours(1).millis()) }
            }
            return buildString {
                append(morning.take(10).joinToString(" • ") { it.label() }.ifBlank { "Sem eventos visíveis nesta manhã." })
                if(conflict) append(" Há compromissos simultâneos.")
                if(free!=null) append(" Primeiro bloco livre de uma hora a partir das oito, ${free.toLocalTime()}.")
            }
        }
        if("livre" in text) {
            val time=hour(text)
            val free=(if(time==null)(8..18).map { LocalTime.of(it,0) } else listOf(time)).filter { hour ->
                val at=date.atTime(hour)
                at>LocalDateTime.now() && events.none { it.overlaps(at.millis(),at.plusHours(1).millis()) }
            }
            return if(free.isEmpty())"Nenhum bloco de uma hora livre nesse período." else "Livres em $date • "+free.joinToString()
        }
        return events.filter { "proximo" !in text || it.start>System.currentTimeMillis() }.take(if("proximo" in text)1 else 10)
            .joinToString(" • ") { it.label() }.ifBlank { "Sem eventos visíveis nesse período." }
    }

    private fun event(text:String):ToolPreparation {
        val date=relative(text)
        val cancel=text.startsWith("cancele")
        if(cancel || text.startsWith("edite")) {
            val target=text.substringAfter(' ').removePrefix("a ").removePrefix("o ").substringBefore(" de ").substringBefore(" amanha")
            val event=agenda.range(date.atStartOfDay().millis(),date.plusDays(1).atStartOfDay().millis())
                .singleOrNull { target in fold(it.title) } ?: return reject("Evento ausente ou ambíguo. Verifique a Agenda.")
            return approve("Abrir ${event.label()} para ${if(cancel)"cancelamento" else "edição"}?") {
                agenda.edit(event,cancel)
                "Conclua a alteração no calendário."
            }
        }
        val time=hour(text) ?: return reject("Informe horário, por exemplo amanhã às 14h.")
        val start=date.atTime(time)
        val title=text.substringAfter(' ').removePrefix("uma ").removePrefix("um ")
            .split(Regex(" (?:para dia|dia |amanha|hoje|depois de amanha|de segunda a sexta|as |todo dia|toda semana|dias uteis|proxima |daqui a |no final do mes)")).first()
        val minutes=Regex("por ([0-9]+) minutos").find(text)?.groupValues?.get(1)?.toIntOrNull()?:60
        if(minutes !in 1..1440 || start<=LocalDateTime.now())return reject("Confira data, duração e horário futuro.")
        val place=text.substringAfter(" local ","")
        val rule=when {
            "segunda a sexta" in text || "dias uteis" in text -> "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
            "todo dia" in text -> "FREQ=DAILY"
            "toda semana" in text -> "FREQ=WEEKLY"
            else -> ""
        }
        val conflicts=if(app.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)==android.content.pm.PackageManager.PERMISSION_GRANTED)
            "Conflitos no primeiro horário • "+agenda.range(start.millis(),start.plusMinutes(minutes.toLong()).millis()).size else "Conflitos não verificados."
        return approve("Abrir evento $title em $date às $time por $minutes minutos? $place $rule. $conflicts") {
            agenda.open(title,start,minutes,place,rule)
            "Confira o lembrete e salve na Agenda. Criação ainda não confirmada."
        }
    }

    private suspend fun reminder(text:String):ToolPreparation {
        val now=LocalDateTime.now()
        if(text.startsWith("adie") || text.startsWith("cancele")) {
            val target=text.substringAfter("lembrete ").substringBefore(" por ")
            val item=store.items.first().singleOrNull { it.remind && !it.done && fold(it.title)==target }
                ?:return reject("Lembrete ausente ou ambíguo.")
            val cancel=text.startsWith("cancele")
            val minutes=text.substringAfter(" por ","10").substringBefore(" ").toLong()
            require(minutes in 1..1440)
            return approve(if(cancel)"Cancelar lembrete $target?" else "Adiar $target por $minutes minutos?") {
                store.save(if(cancel)item.copy(remind=false) else item.copy(due=maxOf(now,LocalDateTime.parse(item.due)).plusMinutes(minutes).toString()),item)
                "Lembrete atualizado."
            }
        }
        val time=hour(text)?:return reject("Informe o horário.")
        val weekday=weekdays.indexOfFirst { text.startsWith("todo $it ") || text.startsWith("toda $it ") }
        val rule=when {
            "segunda a sexta" in text -> "uteis"
            weekday>=0 -> (weekday+1).toString()
            text.startsWith("a cada ") -> "intervalo "+text.removePrefix("a cada ").substringBefore(' ')
            text.startsWith("todo ano") -> "anual"
            text.startsWith("todo dia") -> "diaria"
            else -> return reject("Confira a recorrência em Organização.")
        }
        val month=Regex("todo dia ([0-9]{1,2}) ").find(text)?.groupValues?.get(1)?.toInt()?:0
        val due=if(month!=0) br.com.jarvis.tasks.nextMonth(month,now,time) else {
            val first=relative(text.substringBefore("me lembre"),now.toLocalDate()).atTime(time)
            if(first>now)first else br.com.jarvis.tasks.recurrence(first,rule,now)
        }
        val title=text.substringAfter("me lembre ").removePrefix("de ").substringBefore(" as ")
        if(title.isBlank())return reject("Informe o texto do lembrete.")
        val item=Entry(kind="tarefa",title=title,due=due.toString(),remind=true,monthly=month,repeatRule=if(month==0)rule else "")
        return approve("Criar lembrete $title • $due • ${if(month==0)rule else "mensal"}?") {
            check(store.items.first().none { it.title==title && it.due==item.due && !it.done })
            store.save(item)
            "Lembrete registrado. O horário depende do Android."
        }
    }

    suspend fun briefing(text:String):String {
        val prefs=vault.all()
        val profile=app.organizer.profile.values.first()
        val name=profile["tratamento"]?:profile["apelido"]?:profile["nome"]?:""
        val now=LocalDateTime.now()
        val selected=(prefs["brief"]?.split(',')?:listOf("agenda","tarefas","bateria","prioridade")).filter {
            when(text) {
                "resumo profissional" -> it in listOf("agenda","tarefas","email","pc")
                "resumo pessoal" -> it !in listOf("email","pc")
                else -> true
            }
        }
        val limit=when {
            driving.value || "rapido" in text -> 2
            "completo" in text || profile["tamanho das respostas"]=="detalhadas" -> 9
            profile["tamanho das respostas"]=="curtas" -> 2
            else -> prefs["length"]?.toIntOrNull()?.coerceIn(1,9)?:5
        }
        val lines=mutableListOf<String>()
        var pendingTasks:List<Entry>?=null
        for(part in selected.map(String::trim).distinct()) {
            if(lines.size>=limit)break
            val before=lines.size
            if(text.endsWith(" local") && part in setOf("clima","email","pc"))continue
            try {
                when(part) {
                    "agenda" -> if(driving.value) lines+="Agenda indisponível ao dirigir" else if(app.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)==android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        val today=now.toLocalDate()
                        val events=agenda.range(today.atStartOfDay().millis(),today.plusDays(1).atStartOfDay().millis())
                        lines+="${events.size} compromissos hoje"
                    }
                    "tarefas","lembretes" -> {
                        val tasks=pendingTasks ?: store.items.first().filter { it.kind=="tarefa" && !it.done }.also { pendingTasks=it }
                        val list=tasks.filter { part=="tarefas" || it.remind }
                        lines+="${list.size} $part pendentes"
                    }
                    "prioridade" -> InboxService.current?.let { lines+="${it.available(history=false).count { row-> row.important }} prévias prioritárias" }
                    "bateria" -> app.getSystemService(android.os.BatteryManager::class.java).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
                        .takeIf { it in 0..100 }?.let { lines+="Bateria $it%" }
                    "aniversarios" -> if(app.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)==android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        val suffix=now.format(DateTimeFormatter.ofPattern("-MM-dd"))
                        app.contentResolver.query(android.provider.ContactsContract.Data.CONTENT_URI,
                            arrayOf("display_name"),"mimetype=? AND data2=? AND data1 LIKE ?",
                            arrayOf(android.provider.ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                                android.provider.ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString(),"%"+suffix),null)?.use {
                            lines+="${it.count} aniversários hoje"
                        }
                    }
                    "clima" -> profile["cidade"]?.let { city -> if(app.internet.enabled.value) lines+=app.internet.run { weather(city,true) }.message }
                    "pc" -> app.desktops.targets().singleOrNull()?.let { lines+=app.desktops.request(it.id,"state").message }
                    "email" -> if(mail.authorized())lines+=mail.search("importantes hoje")
                }
                if(lines.size==before)lines+="$part indisponível"
            } catch(e:CancellationException){throw e} catch(_:Exception){ lines+="$part indisponível" }
        }
        val greeting=when {
            text=="resumo da manha" -> "Resumo da manhã"
            text=="resumo da tarde" -> "Resumo da tarde"
            text=="resumo da noite" -> "Resumo da noite"
            now.hour in 5..11 -> "Bom dia"
            now.hour in 12..17 -> "Boa tarde"
            else -> "Boa noite"
        }
        return "$greeting $name. "+now.format(DateTimeFormatter.ofPattern("EEEE dd/MM HH:mm",java.util.Locale.forLanguageTag("pt-BR")))+" • "+lines.joinToString(". ").take(if(limit<=2)220 else 1000)
    }
}

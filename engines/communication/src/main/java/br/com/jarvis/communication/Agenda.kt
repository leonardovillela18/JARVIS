package br.com.jarvis.communication

import android.content.*
import android.provider.CalendarContract
import android.provider.CalendarContract.Instances
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.*

val weekdays = listOf("segunda","terca","quarta","quinta","sexta","sabado","domingo")
fun relative(text:String, today: LocalDate=LocalDate.now()): LocalDate {
    val day = weekdays.indexOfFirst { Regex("\\b$it\\b").containsMatchIn(text) }
    val number = Regex("""\bdia (\d{1,2})\b""").find(text)?.groupValues?.get(1)?.toInt()
    return when {
        "depois de amanha" in text -> today.plusDays(2)
        "amanha" in text -> today.plusDays(1)
        "daqui a duas semanas" in text -> today.plusWeeks(2)
        "final do mes" in text -> today.with(TemporalAdjusters.lastDayOfMonth())
        "segunda a sexta" in text || "dias uteis" in text -> generateSequence(today){it.plusDays(1)}.first { it.dayOfWeek.value<=5 }
        day >= 0 -> today.with(TemporalAdjusters.next(DayOfWeek.of(day+1)))
        number != null -> {
            require(number in 1..31)
            generateSequence(YearMonth.from(today)){it.plusMonths(1)}.first { it.isValidDay(number) && it.atDay(number)>=today }.atDay(number)
        }
        else -> today
    }
}
fun hour(text:String): LocalTime? {
    val match=Regex("""\bas (\d{1,2})(?:[h:](\d{2})?| horas?)?(?:\s|$)""").find(text) ?: return null
    return LocalTime.of(match.groupValues[1].toInt(),match.groupValues[2].toIntOrNull()?:0)
}

data class Appointment(val id:Long,val title:String,val start:Long,val end:Long) {
    fun overlaps(begin:Long,finish:Long) = start<finish && begin<end
    fun label() = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM HH:mm"))+" • "+title
}
fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
class Agenda(private val app:Context) {
    fun calendars() = app.contentResolver.query(CalendarContract.Calendars.CONTENT_URI,
        arrayOf(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME),"visible=1",null,null)!!.use { c ->
        buildList { while(c.moveToNext()) add(c.getString(0)) }
    }
    fun range(start:Long,end:Long):List<Appointment> {
        require(end>start && end-start<=367L*86400000)
        val uri = Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uri,start)
        ContentUris.appendId(uri,end)
        return app.contentResolver.query(uri.build(),arrayOf(Instances.EVENT_ID,Instances.TITLE,Instances.BEGIN,Instances.END),
            "visible=1 AND deleted=0",null,Instances.BEGIN+" ASC")!!.use { c ->
            buildList {
                while(c.moveToNext()) {
                    val event=Appointment(c.getLong(0),c.getString(1)?:"Sem título",c.getLong(2),c.getLong(3))
                    if(event.overlaps(start,end)) add(event)
                }
            }
        }
    }
    fun open(title:String, start:LocalDateTime, minutes:Int, place:String, rule:String) {
        require(minutes in 1..1440 && title.isNotBlank() && start.isAfter(LocalDateTime.now()))
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE,title).putExtra(CalendarContract.Events.EVENT_LOCATION,place)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,start.millis())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,start.atZone(ZoneId.systemDefault()).plusMinutes(minutes.toLong()).toInstant().toEpochMilli())
        if(rule.isNotEmpty())intent.putExtra(CalendarContract.Events.RRULE,rule)
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    fun edit(event:Appointment, cancel:Boolean) {
        app.startActivity(Intent(if(cancel) Intent.ACTION_VIEW else Intent.ACTION_EDIT,
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI,event.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,event.start).putExtra(CalendarContract.EXTRA_EVENT_END_TIME,event.end)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

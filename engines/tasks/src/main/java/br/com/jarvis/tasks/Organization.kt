package br.com.jarvis.tasks

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import androidx.room.*
import kotlinx.coroutines.flow.*
import br.com.jarvis.memory.MemoryCipher
import java.util.Base64
import java.time.*
import java.util.UUID

@Entity
data class Entry(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val kind: String, val title: String, val category: String = "", val priority: Int = 1,
    val due: String = "", val done: Boolean = false, val monthly: Int = 0, val remind: Boolean = false,
    val actions: String = "", val triggers: String = "", val condition: String = "",
    val enabled: Boolean = true, val confirm: Boolean = true,
    @ColumnInfo(defaultValue = "''") val repeatRule: String = "",
) {
    fun validate() {
        require(title.isNotBlank() && title.length <= 3000 && priority in 1..3 && monthly in 0..31)
        if (due.isNotEmpty()) LocalDateTime.parse(due)
        if (repeatRule.isNotEmpty()) {
            require(monthly == 0 && due.isNotEmpty())
            recurrence(LocalDateTime.parse(due),repeatRule,LocalDateTime.parse(due))
        }
        require(!remind && monthly == 0 || due.isNotBlank())
        require(kind in listOf("nota", "compra", "tarefa", "rotina"))
        require(actions.length <= 3000 && triggers.length <= 500 && category.length <= 100)
        require(condition in listOf("", "manha", "tarde", "noite"))
    }
    fun complete(now: LocalDateTime): Entry {
        if (repeatRule.isNotEmpty()) return copy(due = recurrence(LocalDateTime.parse(due),repeatRule,now).toString())
        if (monthly == 0) return copy(done = !done)
        val time = LocalDateTime.parse(due)
        return copy(due = nextMonth(monthly, maxOf(now, time), time.toLocalTime()).toString())
    }
}

fun nextMonth(day: Int, now: LocalDateTime, time: LocalTime = LocalTime.of(9, 0)): LocalDateTime {
    require(day in 1..31)
    var month = YearMonth.from(now)
    while (true) {
        if (month.isValidDay(day)) {
            val date = month.atDay(day).atTime(time)
            if (date > now) return date
        }
        month = month.plusMonths(1)
    }
}

@Entity
data class Event(@PrimaryKey(autoGenerate = true) val number: Long = 0, val at: String, val label: String)

@Dao
interface OrganizerDao {
    @Query("SELECT * FROM Event ORDER BY number DESC LIMIT 100")
    fun history(): Flow<List<Event>>
    @Insert suspend fun record(event: Event)
    @Query("DELETE FROM Event WHERE number <= (SELECT MAX(number) FROM Event) - 100")
    suspend fun prune()
    @Query("SELECT * FROM Entry ORDER BY done, priority DESC, due, title")
    fun observe(): Flow<List<Entry>>
    @Query("SELECT * FROM Entry WHERE kind = 'rotina'")
    suspend fun routines(): List<Entry>
    @Query("SELECT * FROM Entry WHERE id = :id")
    suspend fun get(id: String): Entry?
    @Insert suspend fun insert(item: Entry)
    @Update suspend fun update(item: Entry): Int
    @Delete suspend fun remove(item: Entry): Int
}

@Database(entities = [Entry::class, Event::class], version = 3, exportSchema = true)
abstract class OrganizerDatabase : RoomDatabase() {
    abstract fun dao(): OrganizerDao
}

val migration1To2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS Event (number INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, at TEXT NOT NULL, label TEXT NOT NULL)")
    }
}

private val cipher = MemoryCipher()
private fun protect(key: String, data: String) =
    Base64.getEncoder().encodeToString(cipher.encrypt("organization:$key",data.toByteArray()))
private fun reveal(key: String, data: String) =
    String(cipher.decrypt("organization:$key", Base64.getDecoder().decode(data)))
private fun Entry.convert(fn: (String,String)->String) = copy(
    title=fn("$id:title",title), category=fn("$id:category",category),
    actions=fn("$id:actions",actions), triggers=fn("$id:triggers",triggers))

val migration2To3 = object : Migration(2,3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Entry ADD COLUMN repeatRule TEXT NOT NULL DEFAULT ''")
        db.query("SELECT id,title,category,actions,triggers FROM Entry").use { cursor ->
            while(cursor.moveToNext()) {
                val id=cursor.getString(0)
                val fields=listOf("title","category","actions","triggers").mapIndexed { i,key ->
                    protect("$id:$key",cursor.getString(i+1))
                }
                db.execSQL("UPDATE Entry SET title=?,category=?,actions=?,triggers=? WHERE id=?", (fields+id).toTypedArray())
            }
        }
        db.query("SELECT number,at,label FROM Event").use { cursor ->
            while(cursor.moveToNext()) db.execSQL("UPDATE Event SET label=? WHERE number=?",
                arrayOf(protect("log:"+cursor.getString(1),cursor.getString(2)),cursor.getLong(0)))
        }
    }
}

interface OrganizationRepository {
    val items: Flow<List<Entry>>
    val history: Flow<List<Event>>
    suspend fun routines(): List<Entry>
    suspend fun log(label: String)
    suspend fun save(item: Entry, prior: Entry? = null)
    suspend fun delete(item: Entry)
}

class Organization private constructor(context: Context) : OrganizationRepository {
    private val db = Room.databaseBuilder(context, OrganizerDatabase::class.java, "organization.db")
        .addMigrations(migration1To2, migration2To3).build()
    private val dao = db.dao()
    private val work by lazy { WorkManager.getInstance(context) }
    override val items = dao.observe().map { list -> list.map { it.convert(::reveal) } }.flowOn(Dispatchers.IO)
    override val history = dao.history().map { list -> list.map { it.copy(label=reveal("log:"+it.at,it.label)) } }.flowOn(Dispatchers.IO)
    override suspend fun routines() = withContext(Dispatchers.IO) { dao.routines().map { it.convert(::reveal) } }

    override suspend fun log(label: String) = db.withTransaction {
        val at = LocalDateTime.now().withNano(0).withSecond(0).toString()
        dao.record(Event(at = at, label = protect("log:$at",label.take(250))))
        dao.prune()
    }

    override suspend fun save(item: Entry, prior: Entry?) {
        item.validate()
        db.withTransaction {
            if (prior == null) dao.insert(item.convert(::protect)) else {
                require(prior.id == item.id && dao.get(item.id)?.convert(::reveal) == prior)
                check(dao.update(item.convert(::protect)) == 1)
            }
            log((if (prior == null) "Criado" else "Atualizado") + " · " + item.kind)
        }
        if (item.remind && !item.done) schedule(item)
        else if (prior?.remind == true) work.cancelUniqueWork(prior.id)
    }

    override suspend fun delete(item: Entry) {
        db.withTransaction {
            check(dao.get(item.id)?.convert(::reveal) == item && dao.remove(item) == 1)
            log("Excluído · " + item.kind)
        }
        work.cancelUniqueWork(item.id)
    }

    private suspend fun schedule(item: Entry, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) = withContext(Dispatchers.IO) {
        val delay = Duration.between(Instant.now(), LocalDateTime.parse(item.due).atZone(ZoneId.systemDefault()).toInstant())
        val request = OneTimeWorkRequestBuilder<DueWorker>()
            .setInitialDelay(delay.toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("id" to item.id, "due" to item.due)).build()
        work.enqueueUniqueWork(item.id, policy, request).result.get()
        Unit
    }

    internal suspend fun resetClock() {
        items.first().filter { it.remind && !it.done && it.due.isNotBlank() }.forEach { schedule(it) }
    }

    internal suspend fun due(id: String, due: String): Entry? =
        dao.get(id)?.convert(::reveal)?.takeIf { it.remind && !it.done && it.due == due }

    internal suspend fun advance(item: Entry) {
        if (item.monthly == 0 && item.repeatRule.isEmpty()) return
        val next = item.complete(LocalDateTime.now())
        db.withTransaction {
            if (dao.get(item.id)?.convert(::reveal) == item) dao.update(next.convert(::protect))
        }
        if (dao.get(item.id)?.convert(::reveal) == next) schedule(next, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    companion object {
        @Volatile private var instance: Organization? = null
        fun get(context: Context): Organization = instance ?: synchronized(this) {
            instance ?: Organization(context.applicationContext).also { instance = it }
        }
    }
}

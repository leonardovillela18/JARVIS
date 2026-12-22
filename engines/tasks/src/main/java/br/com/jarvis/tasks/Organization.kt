package br.com.jarvis.tasks

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.time.*
import java.util.UUID

@Entity
data class Entry(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val kind: String, val title: String, val category: String = "", val priority: Int = 1,
    val due: String = "", val done: Boolean = false, val monthly: Int = 0, val remind: Boolean = false,
    val actions: String = "", val triggers: String = "", val condition: String = "",
    val enabled: Boolean = true, val confirm: Boolean = true,
) {
    fun validate() {
        require(title.isNotBlank() && title.length <= 3000 && priority in 1..3 && monthly in 0..31)
        if (due.isNotEmpty()) LocalDateTime.parse(due)
        require(!remind && monthly == 0 || due.isNotBlank())
        require(kind in listOf("nota", "compra", "tarefa", "rotina"))
        require(actions.length <= 3000 && triggers.length <= 500 && category.length <= 100)
        require(condition in listOf("", "manha", "tarde", "noite"))
    }
    fun complete(now: LocalDateTime): Entry {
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

@Database(entities = [Entry::class, Event::class], version = 2, exportSchema = true)
abstract class OrganizerDatabase : RoomDatabase() {
    abstract fun dao(): OrganizerDao
}

val migration1To2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS Event (number INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, at TEXT NOT NULL, label TEXT NOT NULL)")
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
        .addMigrations(migration1To2).build()
    private val dao = db.dao()
    private val work by lazy { WorkManager.getInstance(context) }
    override val items = dao.observe()
    override val history = dao.history()
    override suspend fun routines() = dao.routines()

    override suspend fun log(label: String) = db.withTransaction {
        dao.record(Event(at = LocalDateTime.now().withNano(0).withSecond(0).toString(), label = label.take(250)))
        dao.prune()
    }

    override suspend fun save(item: Entry, prior: Entry?) {
        item.validate()
        db.withTransaction {
            if (prior == null) dao.insert(item) else {
                require(prior.id == item.id && dao.get(item.id) == prior)
                check(dao.update(item) == 1)
            }
            log((if (prior == null) "Criado" else "Atualizado") + " · " + item.kind)
        }
        if (item.remind && !item.done) schedule(item)
        else if (prior?.remind == true) work.cancelUniqueWork(prior.id)
    }

    override suspend fun delete(item: Entry) {
        db.withTransaction {
            check(dao.get(item.id) == item && dao.remove(item) == 1)
            log("Excluído · " + item.kind)
        }
        work.cancelUniqueWork(item.id)
    }

    private suspend fun schedule(item: Entry, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) = withContext(Dispatchers.IO) {
        val delay = Duration.between(LocalDateTime.now(), LocalDateTime.parse(item.due))
        val request = OneTimeWorkRequestBuilder<DueWorker>()
            .setInitialDelay(delay.toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("id" to item.id, "due" to item.due)).build()
        work.enqueueUniqueWork(item.id, policy, request).result.get()
        Unit
    }

    internal suspend fun due(id: String, due: String): Entry? =
        dao.get(id)?.takeIf { it.remind && !it.done && it.due == due }

    internal suspend fun advance(item: Entry) {
        if (item.monthly == 0) return
        val next = item.complete(LocalDateTime.now())
        db.withTransaction {
            if (dao.get(item.id) == item) dao.update(next)
        }
        if (dao.get(item.id) == next) schedule(next, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    companion object {
        @Volatile private var instance: Organization? = null
        fun get(context: Context): Organization = instance ?: synchronized(this) {
            instance ?: Organization(context.applicationContext).also { instance = it }
        }
    }
}

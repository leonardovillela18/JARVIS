package br.com.jarvis.memory

import android.content.Context
import android.util.JsonWriter
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Entity(tableName = "preferences")
internal data class Preference(@PrimaryKey val name: String)

@Dao
internal interface PreferenceDao {
    @Query("SELECT EXISTS(SELECT 1 FROM preferences WHERE name = :name)")
    fun contains(name: String): Flow<Boolean>

    @Query("SELECT name FROM preferences WHERE name LIKE 'appearance:accent:%' LIMIT 1")
    fun observeAccent(): Flow<String?>

    @Query("DELETE FROM preferences WHERE name LIKE 'appearance:accent:%'")
    suspend fun clearAccent()

    @Query("SELECT name FROM preferences WHERE name LIKE :pattern LIMIT 1")
    suspend fun voiceValue(pattern: String): String?

    @Query("DELETE FROM preferences WHERE name LIKE :pattern")
    suspend fun clearVoice(pattern: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(preference: Preference)
}

interface AssistantMemory {
    suspend fun find(key: String): String?
    suspend fun save(key: String, value: String): Boolean
}

@Database(entities = [Preference::class, MemoryRecord::class], version = 3, exportSchema = true)
internal abstract class MemoryDatabase : RoomDatabase() {
    abstract fun preferences(): PreferenceDao
    abstract fun records(): MemoryRecordDao
}

class RoomMemoryRepository(context: Context) : MemoryRepository, AssistantMemory, MemoryEngine, MemoryRetriever {
    private val cipher = MemoryCipher()
    private val database = Room.databaseBuilder(
        context.applicationContext, MemoryDatabase::class.java, "jarvis.db",
    ).addMigrations(createLegacyTable, migrateLegacy()).build()
    private val preferences = database.preferences()
    private val records = database.records()

    enum class VoiceSlot { Settings, Profile }

    suspend fun loadVoice(slot: VoiceSlot): ByteArray? = withContext(Dispatchers.IO) {
        val prefix = "voice:v1:$slot:"
        preferences.voiceValue("$prefix%")?.let {
            cipher.decrypt(prefix, java.util.Base64.getDecoder().decode(it.removePrefix(prefix)))
        }
    }

    suspend fun saveVoice(slot: VoiceSlot, data: ByteArray?) = database.withTransaction {
        val prefix = "voice:v1:$slot:"
        preferences.clearVoice("$prefix%")
        if (data != null) {
            val value = java.util.Base64.getEncoder().encodeToString(cipher.encrypt(prefix, data))
            preferences.insert(Preference(prefix + value))
        }
    }

    override val introductionAcknowledged = preferences.contains("introduction_acknowledged")
    override val accentColor = preferences.observeAccent().map { it?.removePrefix("appearance:accent:") }

    override suspend fun setAccentColor(color: String) = database.withTransaction {
        preferences.clearAccent()
        preferences.insert(Preference("appearance:accent:$color"))
    }

    override suspend fun acknowledgeIntroduction() {
        preferences.insert(Preference("introduction_acknowledged"))
    }

    override fun observe(kind: MemoryKind, limit: Int): Flow<List<MemoryItem>> =
        records.observe(kind.name, limit).map { rows ->
            val now = System.currentTimeMillis()
            rows.filter { it.expiresAt == null || it.expiresAt > now }.map(::decode)
        }.flowOn(Dispatchers.IO)

    override suspend fun recordTurn(user: String, assistant: String, carryContext: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            if (MemoryPolicy.likelyCredential(user, assistant)) return@withContext false
            val now = System.currentTimeMillis()
            database.withTransaction {
                records.purgeExpired(now)
                val turn = encode(MemoryKind.Conversation, user, assistant, now, carryContext)
                records.insert(turn)
                if (carryContext) {
                    records.insert(encode(MemoryKind.ShortTerm, user.take(160), assistant.take(300), now, true,
                        id = shortTermId(turn.id),
                        expires = now + SHORT_LIFETIME))
                }
            }
            true
        }

    override suspend fun recordTool(name: String, status: String) = withContext(Dispatchers.IO) {
        require(name.matches(Regex("[A-Za-z][A-Za-z0-9]{0,47}")) && status.matches(Regex("[A-Za-z]{1,32}")))
        records.insert(encode(MemoryKind.ToolHistory, name, status, System.currentTimeMillis(), false))
    }

    override suspend fun retrieve(query: String): List<MemoryMatch> = withContext(Dispatchers.IO) {
        if (MemoryPolicy.likelyCredential(query)) return@withContext emptyList()
        val now = System.currentTimeMillis()
        val items = MemoryKind.entries.filter(MemoryPolicy::eligible).flatMap { kind ->
            records.candidates(kind.name, now, if (kind == MemoryKind.LongTerm) 256 else 64)
        }.map(::decode)
        MemoryPolicy.select(query, items, now)
    }

    override suspend fun saveMemory(id: String?, kind: MemoryKind, title: String, text: String, recall: Boolean) =
        withContext(Dispatchers.IO) {
            val name = title.trim()
            validate(kind, name, text)
            val now = System.currentTimeMillis()
            database.withTransaction {
                val prior = id?.let { records.find(it) ?: throw MemoryException(MemoryFailure.Missing) }
                if (prior != null && prior.kind != kind.name) throw MemoryException(MemoryFailure.Invalid)
                if (kind == MemoryKind.Authorized && findAuthorized(name)?.id?.let { it != id } == true) {
                    throw MemoryException(MemoryFailure.Duplicate)
                }
                if (kind == MemoryKind.Preference || kind == MemoryKind.LongTerm) {
                    val recent = records.page(kind.name, 256, 0)
                    if (recent.any { row ->
                        row.id != id && decode(row).let { saved ->
                            saved.title.equals(name, true) && (kind==MemoryKind.Preference || saved.text==text.trim())
                        }
                    }) throw MemoryException(MemoryFailure.Duplicate)
                }
                val record = encode(kind, name, text.trim(), now, recall && MemoryPolicy.eligible(kind),
                    id = prior?.id ?: UUID.randomUUID().toString(),
                    expires = if (kind == MemoryKind.ShortTerm) now + SHORT_LIFETIME else null)
                if (prior == null) records.insert(record) else records.update(record)
            }
            Unit
        }

    override suspend fun deleteMemory(id: String) = database.withTransaction {
        val kind = records.find(id)?.kind
        records.delete(id)
        if (kind == MemoryKind.Conversation.name) records.delete(shortTermId(id))
    }

    override suspend fun clearConversation() =
        records.clear(listOf(MemoryKind.Conversation.name, MemoryKind.ShortTerm.name))

    override suspend fun find(key: String): String? = withContext(Dispatchers.IO) {
        findAuthorized(key)?.takeUnless { MemoryPolicy.likelyCredential(it.title, it.text) }?.text
    }

    override suspend fun save(key: String, value: String): Boolean = try {
        saveMemory(null, MemoryKind.Authorized, key, value, false)
        true
    } catch (error: MemoryException) {
        if (error.reason == MemoryFailure.Duplicate) false else throw error
    }

    override suspend fun export(kind: MemoryKind, destination: () -> OutputStream): Unit = withContext(Dispatchers.IO) {
        database.withTransaction {
            JsonWriter(destination().bufferedWriter(Charsets.UTF_8)).use { writer ->
                writer.beginObject().name("version").value(1).name("category").value(kind.name)
                    .name("records").beginArray()
                val now = System.currentTimeMillis()
                var offset = 0
                do {
                    val page = records.page(kind.name, PAGE_SIZE, offset)
                    for (row in page) {
                        currentCoroutineContext().ensureActive()
                        if (row.expiresAt != null && row.expiresAt <= now) continue
                        val item = decode(row)
                        if (MemoryPolicy.likelyCredential(item.title, item.text)) continue
                        writer.beginObject().name("title").value(item.title).name("text").value(item.text)
                            .name("updatedAt").value(item.updatedAt).name("recall").value(item.recall)
                            .name("expiresAt").value(item.expiresAt).endObject()
                    }
                    offset += page.size
                } while (page.size == PAGE_SIZE)
                writer.endArray().endObject()
            }
        }
    }

    private suspend fun findAuthorized(key: String): MemoryItem? {
        val normalized = key.trim().lowercase(Locale.ROOT)
        var offset = 0
        do {
            val page = records.page(MemoryKind.Authorized.name, PAGE_SIZE, offset)
            for (row in page) {
                currentCoroutineContext().ensureActive()
                val item = decode(row)
                if (item.title.lowercase(Locale.ROOT) == normalized) return item
            }
            offset += page.size
        } while (page.size == PAGE_SIZE)
        return null
    }

    private fun validate(kind: MemoryKind, title: String, text: String) {
        if (!MemoryPolicy.editable(kind) || title.isBlank() || title.length > 100 ||
            text.isBlank() || text.length > 1000
        ) throw MemoryException(MemoryFailure.Invalid)
        if (MemoryPolicy.likelyCredential(title, text)) throw MemoryException(MemoryFailure.Credential)
    }

    private fun encode(
        kind: MemoryKind, title: String, text: String, updatedAt: Long, recall: Boolean,
        id: String = UUID.randomUUID().toString(), expires: Long? = null,
    ): MemoryRecord {
        val record = MemoryRecord(id, kind.name, updatedAt, recall, expires, byteArrayOf())
        val json = JSONObject().put("title", title).put("text", text)
        return record.copy(payload = cipher.encrypt(record.aad(), json.toString().toByteArray()))
    }

    private fun decode(row: MemoryRecord): MemoryItem {
        val json = JSONObject(cipher.decrypt(row.aad(), row.payload).toString(Charsets.UTF_8))
        return MemoryItem(row.id, MemoryKind.valueOf(row.kind), json.getString("title"), json.getString("text"),
            row.updatedAt, row.recall, row.expiresAt)
    }

    private fun migrateLegacy() = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS memory_records (id TEXT NOT NULL, kind TEXT NOT NULL, updatedAt INTEGER NOT NULL, recall INTEGER NOT NULL, expiresAt INTEGER, payload BLOB NOT NULL, PRIMARY KEY(id))")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_records_kind_updatedAt ON memory_records (kind, updatedAt)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_records_recall_updatedAt ON memory_records (recall, updatedAt)")
            val now = System.currentTimeMillis()
            db.query("SELECT `key`, value FROM assistant_memories").use { cursor ->
                while (cursor.moveToNext()) {
                    val row = encode(MemoryKind.Authorized, cursor.getString(0), cursor.getString(1), now, false)
                    db.execSQL("INSERT INTO memory_records (id, kind, updatedAt, recall, expiresAt, payload) VALUES (?, ?, ?, ?, ?, ?)",
                        arrayOf(row.id, row.kind, row.updatedAt, 0, null, row.payload))
                }
            }
            db.execSQL("PRAGMA secure_delete = ON")
            db.execSQL("DROP TABLE assistant_memories")
        }
    }

    private companion object {
        const val PAGE_SIZE = 64
        const val SHORT_LIFETIME = 48 * 60 * 60 * 1000L
        fun shortTermId(turnId: String) = "short:$turnId"
        val createLegacyTable = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS assistant_memories (`key` TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY(`key`))")
            }
        }
    }
}

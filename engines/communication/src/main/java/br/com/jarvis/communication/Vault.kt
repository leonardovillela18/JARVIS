package br.com.jarvis.communication

import android.content.Context
import androidx.room.*
import br.com.jarvis.memory.MemoryCipher
import kotlinx.coroutines.*
import java.security.MessageDigest

@Entity
data class Secret(@PrimaryKey val id: String, val data: ByteArray, val expires: Long)
@Dao
interface Secrets {
    @Query("SELECT * FROM Secret WHERE expires > :now") suspend fun live(now: Long): List<Secret>
    @Query("DELETE FROM Secret WHERE expires <= :now") suspend fun prune(now: Long)
    @Query("DELETE FROM Secret WHERE id IN (SELECT id FROM Secret WHERE expires < 9223372036854775807 ORDER BY expires DESC LIMIT -1 OFFSET 200)") suspend fun trim()
    @Query("SELECT * FROM Secret WHERE expires = 9223372036854775807") suspend fun settings(): List<Secret>
    @Query("DELETE FROM Secret WHERE id=:id") suspend fun remove(id: String)
    @Query("DELETE FROM Secret WHERE expires < 9223372036854775807") suspend fun forget()
    @Query("DELETE FROM Secret") suspend fun clear()
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun save(row: Secret)
}
@Database(entities=[Secret::class], version=1, exportSchema=true)
abstract class CommunicationDb : RoomDatabase() { abstract fun secrets(): Secrets }

class Vault private constructor(context: Context) {
    private val dao = Room.databaseBuilder(context.applicationContext, CommunicationDb::class.java, "communication.db").build().secrets()
    private val cipher = MemoryCipher()
    private fun id(key: String) = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
    suspend fun all(history:Boolean=false) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.prune(now)
        (if(history)dao.live(now) else dao.settings()).associate { row ->
            val value = String(cipher.decrypt("personal:${row.id}", row.data))
            value.substringBefore('\u0000') to value.substringAfter('\u0000')
        }
    }
    suspend fun set(key: String, value: String?, expires: Long = Long.MAX_VALUE) = withContext(Dispatchers.IO) {
        val index = id(key)
        if (value == null) dao.remove(index)
        else dao.save(Secret(index, cipher.encrypt("personal:$index", "$key\u0000$value".toByteArray()), expires))
        if(expires!=Long.MAX_VALUE)dao.trim()
    }
    suspend fun forget() = dao.forget()
    suspend fun clear() = dao.clear()
    companion object {
        private var instance: Vault? = null
        @Synchronized fun get(context: Context) = instance ?: Vault(context).also { instance = it }
    }
}

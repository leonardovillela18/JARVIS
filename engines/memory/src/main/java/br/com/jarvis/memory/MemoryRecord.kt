package br.com.jarvis.memory

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "memory_records",
    indices = [Index(value = ["kind", "updatedAt"]), Index(value = ["recall", "updatedAt"])],
)
internal data class MemoryRecord(
    @PrimaryKey val id: String,
    val kind: String,
    val updatedAt: Long,
    val recall: Boolean,
    val expiresAt: Long?,
    val payload: ByteArray,
) {
    fun aad() = "$id|$kind|$updatedAt|$recall|$expiresAt"
}

@Dao
internal interface MemoryRecordDao {
    @Query("SELECT * FROM memory_records WHERE kind = :kind ORDER BY updatedAt DESC, id DESC LIMIT :count")
    fun observe(kind: String, count: Int): Flow<List<MemoryRecord>>

    @Query("SELECT * FROM memory_records WHERE kind = :kind ORDER BY updatedAt DESC, id DESC LIMIT :count OFFSET :offset")
    suspend fun page(kind: String, count: Int, offset: Int): List<MemoryRecord>

    @Query("SELECT * FROM memory_records WHERE recall = 1 AND kind = :kind AND (expiresAt IS NULL OR expiresAt > :now) ORDER BY updatedAt DESC, id DESC LIMIT :count")
    suspend fun candidates(kind: String, now: Long, count: Int): List<MemoryRecord>

    @Query("SELECT * FROM memory_records WHERE id = :id")
    suspend fun find(id: String): MemoryRecord?

    @Insert
    suspend fun insert(record: MemoryRecord)

    @Update
    suspend fun update(record: MemoryRecord): Int

    @Query("DELETE FROM memory_records WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM memory_records WHERE kind IN (:kinds)")
    suspend fun clear(kinds: List<String>)

    @Query("DELETE FROM memory_records WHERE expiresAt <= :now")
    suspend fun purgeExpired(now: Long)
}

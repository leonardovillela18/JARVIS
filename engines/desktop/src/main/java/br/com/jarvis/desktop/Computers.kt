package br.com.jarvis.desktop

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity
internal data class Computer(
    @PrimaryKey val address: String,
    val name: String,
    val pin: String,
    val alias: String,
)

@Dao
internal interface Computers {
    @Query("SELECT * FROM Computer ORDER BY name")
    suspend fun all(): List<Computer>

    @Insert
    suspend fun add(computer: Computer)

    @Query("DELETE FROM Computer WHERE address = :address")
    suspend fun delete(address: String)
}

@Database(entities = [Computer::class], version = 1)
internal abstract class ComputerDatabase : RoomDatabase() {
    abstract fun computers(): Computers
}

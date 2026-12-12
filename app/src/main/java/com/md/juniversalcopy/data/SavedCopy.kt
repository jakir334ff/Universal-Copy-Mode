package com.md.juniversalcopy.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "saved_copies")
data class SavedCopy(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    /** ocr | clipboard | share | manual | image */
    val source: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val favorite: Boolean = false
)

@Dao
interface SavedCopyDao {
    @Query("SELECT * FROM saved_copies ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SavedCopy>>

    @Query("SELECT * FROM saved_copies ORDER BY createdAt DESC LIMIT 1")
    suspend fun newest(): SavedCopy?

    @Query("SELECT COUNT(*) FROM saved_copies")
    fun observeCount(): Flow<Int>

    @Insert
    suspend fun insert(item: SavedCopy): Long

    @Update
    suspend fun update(item: SavedCopy)

    @Query("DELETE FROM saved_copies WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM saved_copies")
    suspend fun clearAll()
}

@Database(entities = [SavedCopy::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun savedCopyDao(): SavedCopyDao
}

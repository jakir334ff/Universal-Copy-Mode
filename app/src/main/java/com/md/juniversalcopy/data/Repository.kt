package com.md.juniversalcopy.data

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.flow.Flow

object Repository {
    @Volatile private var db: AppDatabase? = null

    fun database(context: Context): AppDatabase =
        db ?: synchronized(this) {
            db ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "juniversalcopy.db"
            )
                // Never silently wipe the collection on a schema change:
                // a future version must ship a real migration instead.
                .build()
                .also { db = it }
        }

    fun dao(context: Context): SavedCopyDao = database(context).savedCopyDao()

    fun observeAll(context: Context): Flow<List<SavedCopy>> = dao(context).observeAll()

    /**
     * Saves [rawText] permanently. Returns the saved item, or null when the
     * text is empty or an exact duplicate of the newest entry.
     */
    suspend fun save(context: Context, rawText: String, source: String): SavedCopy? {
        val text = rawText.trim()
        if (text.isEmpty()) return null
        val dao = dao(context)
        if (dao.newest()?.text == text) return null
        val item = SavedCopy(text = text, source = source)
        val id = dao.insert(item)
        return item.copy(id = id)
    }
}

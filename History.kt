package com.sh7bor.downloader

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity
data class Entry(@PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String, val name: String, val time: Long)

@Entity
data class Download(@PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String, val name: String, val mime: String, val state: Int = QUEUED,
    val done: Long = 0, val total: Long = -1, val speed: Long = 0,
    val validator: String? = null, val uri: String? = null)

@Dao
interface HistoryDao {
    @Insert suspend fun add(e: Entry)
    @Delete suspend fun remove(e: Entry)
    @Insert suspend fun insert(d: Download): Long
    @Delete suspend fun remove(d: Download)
    @Query("SELECT * FROM Download ORDER BY id DESC") fun downloads(): Flow<List<Download>>
    @Query("SELECT * FROM Download WHERE id = :id") suspend fun download(id: Long): Download?
    @Query("UPDATE Download SET state = :s, speed = 0 WHERE id = :id AND state != 2") suspend fun state(id: Long, s: Int)
    @Query("UPDATE Download SET state = 2, speed = 0 WHERE id = :id AND state != 3") suspend fun pause(id: Long)
    @Query("UPDATE Download SET state = 0 WHERE id = :id") suspend fun resume(id: Long)
    @Query("UPDATE Download SET state = 0, speed = 0 WHERE id = :id AND state = 1") suspend fun requeue(id: Long)
    @Query("UPDATE Download SET validator = :v, total = :t WHERE id = :id") suspend fun meta(id: Long, v: String?, t: Long)
    @Query("UPDATE Download SET done = :n, speed = :s, state = 1 WHERE id = :id AND state != 2") suspend fun progress(id: Long, n: Long, s: Long)
    @Query("UPDATE Download SET state = 3, speed = 0, uri = :u WHERE id = :id") suspend fun finished(id: Long, u: String)
    @Query("SELECT * FROM Entry ORDER BY time DESC") fun all(): Flow<List<Entry>>
    @Query("DELETE FROM Entry") suspend fun clear()
}

@Database(entities = [Entry::class, Download::class], version = 2, exportSchema = false)
abstract class HistoryDb : RoomDatabase() {
    abstract fun dao(): HistoryDao
    companion object {
        @Volatile private var db: HistoryDb? = null
        fun get(c: Context) = db ?: synchronized(this) {
            db ?: Room.databaseBuilder(c.applicationContext, HistoryDb::class.java, "history.db")
                .addMigrations(object : androidx.room.migration.Migration(1, 2) {
                    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) = db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `Download` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `url` TEXT NOT NULL, `name` TEXT NOT NULL, `mime` TEXT NOT NULL, `state` INTEGER NOT NULL, `done` INTEGER NOT NULL, `total` INTEGER NOT NULL, `speed` INTEGER NOT NULL, `validator` TEXT, `uri` TEXT)")
                })
                .build().also { db = it }
        }
    }
}

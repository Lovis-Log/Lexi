package io.github.lovislog.lexi

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "lookup_cache")
internal data class CachedLookup(
    @PrimaryKey val id: String,
    val version: Int,
    val resultJson: String,
)

@Entity(tableName = "lookup_history")
internal data class HistoryRow(
    @PrimaryKey val id: String,
    val text: String,
    val context: String,
    val viewedAt: Long,
) {
    val input: LookupInput get() = LookupInput(text, context)
}

internal data class HistoryLookupRow(
    @Embedded val entry: HistoryRow,
    val cachedResult: String?,
    val savedResult: String?,
)

internal data class HistoryEntry(val row: HistoryRow, val meaning: String)

@Entity(tableName = "flashcards")
internal data class CardRow(
    @PrimaryKey val id: String,
    val resultJson: String,
    val savedAt: Long,
    val dueAt: Long,
    val lastReviewAt: Long?,
    val stability: Double,
    val difficulty: Double,
    val reviews: Int,
    val lapses: Int,
    val phase: String,
    val archived: Boolean,
    val firstReviewAt: Long?,
    val lastCompletedAt: Long?,
    val note: String?,
)

@Dao
internal interface LexiDao {
    @Query("SELECT * FROM lookup_cache WHERE id = :id AND version = :version")
    suspend fun cached(id: String, version: Int): CachedLookup?

    @Query("SELECT * FROM lookup_cache WHERE id = :id")
    suspend fun cachedAnyVersion(id: String): CachedLookup?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun cache(lookup: CachedLookup)

    @Query("""
        SELECT history.*, cache.resultJson AS cachedResult, cards.resultJson AS savedResult
        FROM lookup_history AS history
        LEFT JOIN lookup_cache AS cache ON cache.id = history.id
        LEFT JOIN flashcards AS cards ON cards.id = history.id
        ORDER BY history.viewedAt DESC, history.id
        LIMIT 500
    """)
    fun observeHistory(): Flow<List<HistoryLookupRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordHistory(row: HistoryRow)

    @Query("DELETE FROM lookup_history WHERE id IN (:ids)")
    suspend fun deleteHistory(ids: List<String>)

    @Query("DELETE FROM lookup_history")
    suspend fun clearHistory()

    @Query("SELECT resultJson FROM flashcards WHERE lastReviewAt >= :start AND lastReviewAt < :end")
    suspend fun reviewedResults(start: Long, end: Long): List<String>

    @Query("SELECT * FROM flashcards ORDER BY savedAt DESC, id")
    fun observeCards(): Flow<List<CardRow>>

    @Query("SELECT * FROM flashcards ORDER BY savedAt DESC, id")
    suspend fun allCards(): List<CardRow>

    @Query("SELECT * FROM flashcards WHERE id = :id")
    suspend fun card(id: String): CardRow?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(card: CardRow): Long

    @Update
    suspend fun update(card: CardRow)

    @Query("UPDATE flashcards SET note = :note WHERE id = :id")
    suspend fun updateNote(id: String, note: String?): Int

    @Query("SELECT * FROM flashcards WHERE id IN (:ids)")
    suspend fun cardsByIds(ids: List<String>): List<CardRow>

    @Query("UPDATE flashcards SET archived = :archived WHERE id IN (:ids) AND archived != :archived")
    suspend fun setArchived(ids: List<String>, archived: Boolean): Int

    @Query("DELETE FROM flashcards WHERE id IN (:ids)")
    suspend fun deleteCards(ids: List<String>): Int
}

internal val LexiMigration1To2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE flashcards ADD COLUMN firstReviewAt INTEGER")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS lookup_history " +
                "(id TEXT NOT NULL, text TEXT NOT NULL, context TEXT NOT NULL, " +
                "viewedAt INTEGER NOT NULL, PRIMARY KEY(id))",
        )
    }
}

internal val LexiMigration2To3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE flashcards ADD COLUMN lastCompletedAt INTEGER")
        db.execSQL("UPDATE flashcards SET lastCompletedAt = lastReviewAt WHERE phase = 'REVIEW'")
    }
}

internal val LexiMigration3To4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE flashcards ADD COLUMN note TEXT")
    }
}

@Database(entities = [CachedLookup::class, CardRow::class, HistoryRow::class], version = 4)
internal abstract class LexiDatabase : RoomDatabase() {
    abstract fun lexiDao(): LexiDao
}

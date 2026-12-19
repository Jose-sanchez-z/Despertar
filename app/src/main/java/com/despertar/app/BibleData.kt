package com.despertar.app

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable @Entity
data class Translation(@PrimaryKey val id: String, val name: String, val language: String,
    val license: String, val source: String, val version: Int)

@Entity(indices = [Index(value = ["translationId","bookId","chapter","verse"], unique = true)])
data class BibleVerse(@PrimaryKey val id: Int, val translationId: String, val bookId: Int,
    val chapter: Int, val verse: Int, val text: String)

@Fts4 @Entity
data class BibleFts(@PrimaryKey @ColumnInfo(name = "rowid") val id: Int, val terms: String)

@Serializable @Entity(primaryKeys = ["translationId","bookId","chapter","cycle"])
data class ReadingProgress(val translationId: String, val bookId: Int, val chapter: Int,
    val readAt: Long, val cycle: Int) {
    val key get() = bookId*1000 + chapter
}

@Serializable @Entity
data class ReadingSession(@PrimaryKey val id: String, val date: String, val chapterKey: Int,
    val minutes: Int?, val cycle: Int, val readAt: Long)

@Serializable @Entity
data class Highlight(@PrimaryKey val id: String, val bookId: Int, val chapter: Int,
    val verseStart: Int, val verseEnd: Int, val color: Int)

@Serializable @Entity
data class Note(@PrimaryKey val id: String, val bookId: Int, val chapter: Int,
    val verseStart: Int, val verseEnd: Int, val text: String, val createdAt: Long, val updatedAt: Long)

@Serializable @Entity
data class Bookmark(@PrimaryKey val id: String, val bookId: Int, val chapter: Int,
    val verseStart: Int, val verseEnd: Int)

@Serializable @Entity
data class ReadingPlan(@PrimaryKey val id: String, val name: String, val weekdays: List<Int>,
    val reminder: Int?, val active: Boolean)

@Serializable @Entity(primaryKeys = ["planId","date"])
data class PlanDay(val planId: String, val date: String, val passages: List<Int>)

@Serializable @Entity(primaryKeys = ["planId","chapterKey"])
data class PlanProgress(val planId: String, val chapterKey: Int, val readAt: Long)

class Numbers {
    @TypeConverter fun encode(keys: List<Int>) = codec.encodeToString(keys)
    @TypeConverter fun decode(raw: String) = codec.decodeFromString<List<Int>>(raw)
}

@Dao interface Scripture {
    @Upsert suspend fun edition(row: Translation)
    @Query("SELECT * FROM Translation WHERE id=:id") suspend fun manifest(id: String): Translation?
    @Query("SELECT COALESCE(MAX(id),0) FROM BibleVerse") suspend fun maxId(): Int
    @Insert suspend fun insertVerses(rows: List<BibleVerse>)
    @Insert suspend fun indexVerses(rows: List<BibleFts>)
    @Query("DELETE FROM BibleFts WHERE rowid IN (SELECT id FROM BibleVerse WHERE translationId=:tr)") suspend fun clearIndex(tr: String)
    @Query("DELETE FROM BibleVerse WHERE translationId=:tr") suspend fun clearEdition(tr: String)
    @Query("""SELECT * FROM BibleVerse WHERE translationId=:tr AND bookId=:book
        AND chapter=:chapter AND verse BETWEEN :lo AND :hi ORDER BY verse""")
    suspend fun verses(tr: String, book: Int, chapter: Int, lo: Int, hi: Int): List<BibleVerse>
    @Query("""SELECT v.* FROM BibleFts JOIN BibleVerse v ON v.id=BibleFts.rowid
        WHERE BibleFts MATCH :query AND v.translationId=:tr AND v.bookId BETWEEN :lo AND :hi
        ORDER BY v.bookId, v.chapter, v.verse LIMIT :limit""")
    suspend fun search(tr: String, query: String, lo: Int, hi: Int, limit: Int): List<BibleVerse>
    @Query("""UPDATE Quote SET text='', search=:search,translationId=:tr,bookId=:book,chapter=:ch,
        verseStart=:v,verseEnd=:v WHERE id=:id AND source='BUILTIN' AND bookId IS NULL""")
    suspend fun link(id: String, search: String, tr: String, book: Int, ch: Int, v: Int)
    @Query("SELECT EXISTS(SELECT 1 FROM Quote WHERE kind='VERSE' AND bookId IS NULL)")
    suspend fun hasLegacyVerses(): Boolean
    @Query("SELECT * FROM Quote WHERE kind='VERSE' AND source='USER' AND bookId IS NULL")
    suspend fun legacyUserVerses(): List<Quote>
    @Query("UPDATE Reflection SET snapshot=(SELECT reference FROM Quote WHERE Quote.id=Reflection.quoteId) WHERE quoteId IN (SELECT id FROM Quote WHERE bookId IS NOT NULL)")
    suspend fun redact()
    @Query("SELECT * FROM ReadingProgress") fun progress(): Flow<List<ReadingProgress>>
    @Query("SELECT * FROM ReadingSession ORDER BY readAt DESC") fun sessions(): Flow<List<ReadingSession>>
    @Query("SELECT * FROM Highlight") fun highlights(): Flow<List<Highlight>>
    @Query("SELECT * FROM Note ORDER BY updatedAt DESC") fun notes(): Flow<List<Note>>
    @Query("SELECT * FROM Bookmark") fun bookmarks(): Flow<List<Bookmark>>
    @Query("SELECT * FROM ReadingPlan") fun plans(): Flow<List<ReadingPlan>>
    @Query("SELECT * FROM PlanDay ORDER BY date") fun days(): Flow<List<PlanDay>>
    @Query("SELECT * FROM PlanProgress") fun completed(): Flow<List<PlanProgress>>
    @Query("DELETE FROM ReadingProgress WHERE translationId=:tr AND cycle=:cycle AND bookId=:book AND chapter=:chapter")
    suspend fun unmark(tr: String, cycle: Int, book: Int, chapter: Int)
    @Query("DELETE FROM Highlight WHERE id=:id") suspend fun unpaint(id: String)
    @Query("DELETE FROM Bookmark WHERE id=:id") suspend fun unpin(id: String)
    @Query("DELETE FROM Note WHERE id=:id") suspend fun deleteNote(id: String)
    @Query("UPDATE ReadingPlan SET active=0") suspend fun deactivate()
    @Query("DELETE FROM PlanDay WHERE planId=:id") suspend fun clearDays(id: String)
    @Upsert suspend fun put(value: ReadingProgress)
    @Upsert suspend fun put(value: ReadingSession)
    @Upsert suspend fun put(value: Highlight)
    @Upsert suspend fun put(value: Bookmark)
    @Upsert suspend fun put(value: Note)
    @Upsert suspend fun put(value: ReadingPlan)
    @Upsert suspend fun put(value: PlanDay)
    @Upsert suspend fun put(value: PlanProgress)
    @Query("DELETE FROM ReadingProgress") suspend fun clearReadingProgress()
    @Query("SELECT * FROM ReadingProgress") suspend fun allReadingProgress(): List<ReadingProgress>
    @Query("DELETE FROM ReadingSession") suspend fun clearReadingSession()
    @Query("SELECT * FROM ReadingSession") suspend fun allReadingSession(): List<ReadingSession>
    @Query("DELETE FROM Highlight") suspend fun clearHighlight()
    @Query("SELECT * FROM Highlight") suspend fun allHighlight(): List<Highlight>
    @Query("DELETE FROM Note") suspend fun clearNote()
    @Query("SELECT * FROM Note") suspend fun allNote(): List<Note>
    @Query("DELETE FROM Bookmark") suspend fun clearBookmark()
    @Query("SELECT * FROM Bookmark") suspend fun allBookmark(): List<Bookmark>
    @Query("DELETE FROM ReadingPlan") suspend fun clearReadingPlan()
    @Query("SELECT * FROM ReadingPlan") suspend fun allReadingPlan(): List<ReadingPlan>
    @Query("DELETE FROM PlanDay") suspend fun clearPlanDay()
    @Query("SELECT * FROM PlanDay") suspend fun allPlanDay(): List<PlanDay>
    @Query("DELETE FROM PlanProgress") suspend fun clearPlanProgress()
    @Query("SELECT * FROM PlanProgress") suspend fun allPlanProgress(): List<PlanProgress>
}

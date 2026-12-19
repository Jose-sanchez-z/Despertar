package com.despertar.app

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

class Categories {
    @TypeConverter fun encode(list: List<Category>) = list.joinToString(",") { it.name }
    @TypeConverter fun decode(raw: String) = raw.split(",").map { Category.valueOf(it) }
}

@Dao
interface Library {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seed(rows: List<Quote>)
    @Upsert suspend fun save(q: Quote)
    @Upsert suspend fun save(r: Reflection)
    @Upsert suspend fun save(card: MemorizeCard)
    @Query("SELECT * FROM Quote WHERE id=:id") fun watch(id: String): Flow<Quote?>
    @Query("SELECT * FROM Quote WHERE id=:id") suspend fun find(id: String): Quote?
    @Query("UPDATE Quote SET favorite=NOT favorite WHERE id=:id") suspend fun star(id: String)
    @Query("UPDATE Quote SET favorite=1 WHERE id=:id") suspend fun like(id: String)
    @Query("UPDATE Quote SET hidden=:hide WHERE id=:id AND source!='USER'") suspend fun hide(id: String, hide: Boolean)
    @Query("DELETE FROM Quote WHERE id=:id AND source='USER'") suspend fun delete(id: String)
    @Query("UPDATE Reflection SET quoteId=NULL WHERE quoteId=:id") suspend fun detach(id: String)
    @Query("SELECT id FROM Quote WHERE lastShownAt IS NOT NULL ORDER BY lastShownAt DESC LIMIT 12")
    suspend fun recent(): List<String>
    @Query("UPDATE Quote SET lastShownAt=:now, shownCount=shownCount+1 WHERE id=:id")
    suspend fun mark(id: String, now: Long)

    @Query("""SELECT * FROM Quote WHERE hidden=:hidden AND (:fav=0 OR favorite=1)
        AND (:kind='' OR kind=:kind) AND (:cat='' OR instr(categories,:cat)>0)
        AND (instr(search,:term)>0 OR (bookId IS NOT NULL AND EXISTS
            (SELECT 1 FROM BibleVerse v JOIN BibleFts f ON f.rowid=v.id WHERE v.translationId=Quote.translationId
            AND v.bookId=Quote.bookId AND v.chapter=Quote.chapter AND v.verse BETWEEN Quote.verseStart AND Quote.verseEnd
            AND instr(f.terms,:term)>0))) AND (:prefix='' OR
            (substr(search,-length(reference),length(:prefix))=:prefix AND
            CAST(substr(reference,instr(reference,':')+1) AS INTEGER) BETWEEN :lo AND :hi))
        ORDER BY CASE WHEN :prefix!='' THEN CAST(substr(reference,instr(reference,':')+1) AS INTEGER) END,
        source DESC, rowid LIMIT :cap""")
    fun browse(term: String, prefix: String, lo: Int, hi: Int, cat: String, kind: String,
               fav: Boolean, hidden: Boolean, cap: Int): Flow<List<Quote>>

    @Query("""SELECT * FROM Quote WHERE hidden=0 AND (:kind='' OR kind=:kind)
        AND (:fav=0 OR favorite=1) AND (:cat='' OR instr(categories,:cat)>0)
        ORDER BY random() LIMIT 16""")
    suspend fun sample(cat: String, kind: String, fav: Boolean): List<Quote>

    @Query("SELECT * FROM Reflection ORDER BY createdAt DESC") fun journal(): Flow<List<Reflection>>
    @Query("SELECT * FROM MemorizeCard ORDER BY nextReviewAt") fun cards(): Flow<List<MemorizeCard>>
    @Query("DELETE FROM MemorizeCard WHERE quoteId=:id") suspend fun removeCard(id: String)
    @Query("UPDATE Quote SET memorize=:active WHERE id=:id") suspend fun learn(id: String, active: Boolean)
    @Query("SELECT * FROM Quote WHERE source!='BUILTIN' OR favorite OR hidden OR memorize OR shownCount>0")
    suspend fun changes(): List<Quote>
    @Query("SELECT * FROM Reflection") suspend fun notes(): List<Reflection>
    @Query("SELECT * FROM MemorizeCard") suspend fun deck(): List<MemorizeCard>
    @Query("DELETE FROM Reflection") suspend fun clearNotes()
    @Query("DELETE FROM MemorizeCard") suspend fun clearCards()
    @Query("DELETE FROM Quote WHERE source!='BUILTIN'") suspend fun clearCustom()
    @Query("UPDATE Quote SET favorite=0, hidden=0, memorize=0, shownCount=0, lastShownAt=NULL WHERE source='BUILTIN'")
    suspend fun reset()
}

@Database(entities = [Quote::class, Reflection::class, MemorizeCard::class, BibleFts::class,
    Translation::class, BibleVerse::class, ReadingProgress::class, ReadingSession::class, Highlight::class, Note::class, Bookmark::class, ReadingPlan::class, PlanDay::class, PlanProgress::class], version = 3, exportSchema = true)
@TypeConverters(Categories::class, Numbers::class)
abstract class LibraryDb : RoomDatabase() {
    abstract fun scripture(): Scripture
    abstract fun library(): Library
}

val migration1To2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS MemorizeCard (quoteId TEXT NOT NULL PRIMARY KEY, box INTEGER NOT NULL, nextReviewAt INTEGER NOT NULL)")
    }
}

val migration2To3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Quote ADD COLUMN translationId TEXT")
        db.execSQL("ALTER TABLE Quote ADD COLUMN bookId INTEGER")
        db.execSQL("ALTER TABLE Quote ADD COLUMN chapter INTEGER")
        db.execSQL("ALTER TABLE Quote ADD COLUMN verseStart INTEGER")
        db.execSQL("ALTER TABLE Quote ADD COLUMN verseEnd INTEGER")
        db.execSQL("CREATE TABLE Translation (id TEXT NOT NULL, name TEXT NOT NULL, language TEXT NOT NULL, license TEXT NOT NULL, source TEXT NOT NULL, version INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE BibleVerse (id INTEGER NOT NULL, translationId TEXT NOT NULL, bookId INTEGER NOT NULL, chapter INTEGER NOT NULL, verse INTEGER NOT NULL, text TEXT NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE ReadingProgress (translationId TEXT NOT NULL, bookId INTEGER NOT NULL, chapter INTEGER NOT NULL, readAt INTEGER NOT NULL, cycle INTEGER NOT NULL, PRIMARY KEY(translationId,bookId,chapter,cycle))")
        db.execSQL("CREATE TABLE ReadingSession (id TEXT NOT NULL, date TEXT NOT NULL, chapterKey INTEGER NOT NULL, minutes INTEGER, cycle INTEGER NOT NULL, readAt INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE Highlight (id TEXT NOT NULL, bookId INTEGER NOT NULL, chapter INTEGER NOT NULL, verseStart INTEGER NOT NULL, verseEnd INTEGER NOT NULL, color INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE Note (id TEXT NOT NULL, bookId INTEGER NOT NULL, chapter INTEGER NOT NULL, verseStart INTEGER NOT NULL, verseEnd INTEGER NOT NULL, text TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE Bookmark (id TEXT NOT NULL, bookId INTEGER NOT NULL, chapter INTEGER NOT NULL, verseStart INTEGER NOT NULL, verseEnd INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE ReadingPlan (id TEXT NOT NULL, name TEXT NOT NULL, weekdays TEXT NOT NULL, reminder INTEGER, active INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE PlanDay (planId TEXT NOT NULL, date TEXT NOT NULL, passages TEXT NOT NULL, PRIMARY KEY(planId,date))")
        db.execSQL("CREATE TABLE PlanProgress (planId TEXT NOT NULL, chapterKey INTEGER NOT NULL, readAt INTEGER NOT NULL, PRIMARY KEY(planId,chapterKey))")
        db.execSQL("CREATE UNIQUE INDEX index_BibleVerse_translationId_bookId_chapter_verse ON BibleVerse(translationId,bookId,chapter,verse)")
        db.execSQL("CREATE VIRTUAL TABLE BibleFts USING FTS4(terms TEXT NOT NULL)")
    }
}

package com.despertar.app

import java.io.File
import java.sql.DriverManager
import java.time.*
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

class BibleTest {
    private val start = LocalDate.of(2025,3,3)
    private val plan = ReadingPlan(uuid(),"Prueba",listOf(1,3,5),480,true)
    private fun asset(name: String) = File("src/main/assets/$name").readText()
    @Before fun load() { Canon.load(asset("canon.json")) }

    @Test fun aliasesAndLimits() {
        assertEquals(Passage(46013,4,7),parseReference("1 Co. 13:4-7")?.passage())
        assertEquals(Passage(43003,16,18),parseReference("Juan 3:16-18")?.passage())
        assertEquals(parseReference("Génesis 1"),parseReference("GENESIS 1"))
        assertEquals(Passage(19023,1,6),parseReference("Sal 23")?.passage())
        assertNull(parseReference("Libro 1:1"))
        assertNull(parseReference("Juan 22"))
        assertNull(parseReference("Salmos 23:7"))
    }

    @Test fun chapterEdges() {
        assertEquals(2001,Canon.move(1050,1))
        assertEquals(1050,Canon.move(2001,-1))
        assertNull(Canon.move(1001,-1))
        assertNull(Canon.move(66022,1))
    }

    @Test fun plansAreBalancedAndOrdered() {
        for (preset in Preset.entries) {
            val all = Canon.keys.filter { it/1000 in preset.books }
            val rows = distribute(plan,all,preset.days,start)
            assertEquals(preset.days,rows.size)
            assertEquals(all,rows.flatMap { it.passages })
            assertTrue(rows.all { it.passages.isNotEmpty() && LocalDate.parse(it.date).dayOfWeek.value in plan.weekdays })
            assertEquals("2025-03-05",rows[1].date)
            val ideal = all.sumOf { Canon.count(it) }.toDouble()/rows.size
            val largest = all.maxOf { Canon.count(it) }
            assertTrue(rows.all { abs(it.passages.sumOf { k -> Canon.count(k) } - ideal) <= largest })
        }
    }

    @Test fun adjustmentDoesNotLoseOrRepeat() {
        val keys = Canon.keys.take(40)
        val original = distribute(plan,keys,10,start)
        val read = setOf(keys[0],keys[3],keys[20])
        val changed = adjust(plan,original,read,start.plusDays(5))
        assertEquals(keys.filterNot { it in read },changed.flatMap { it.passages })
        assertEquals("2025-03-10",changed.first().date)
        assertTrue(adjust(plan,original,keys.toSet(),start).isEmpty())
        val state = Schedule(plan,original,original.first().passages.toSet())
        assertTrue(state.pending(start.toString()).isEmpty())
        assertTrue(state.pending(original[1].date).isNotEmpty())
    }

    @Test fun weightedAndDistinct() {
        val keys = listOf(1001,1002)
        assertEquals(31f/56,coverage(listOf(1001,1001),keys),.00001f)
        val book = Canon.books.first().keys
        assertTrue(completed(book.toSet(),book))
        assertFalse(completed(book.toSet()))
        assertTrue(completed(Canon.keys.toSet()))
        assertFalse(completed(Canon.keys.dropLast(1).toSet()))
    }

    @Test fun midnightAndZones() {
        val times = listOf("2025-03-02T23:30:00Z","2025-03-03T00:30:00Z").map { Instant.parse(it).toEpochMilli() }
        assertEquals(Streak(2,2),streak(times,start,ZoneOffset.UTC))
        assertEquals(Streak(1,1),streak(times,start,ZoneId.of("Europe/Madrid")))
        assertEquals(Streak(2,2),streak(times,start.plusDays(1),ZoneOffset.UTC))
        assertEquals(Streak(0,2),streak(times,start.plusDays(2),ZoneOffset.UTC))
    }

    @Test fun actualFts4() {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { it.execute("CREATE VIRTUAL TABLE BibleFts USING fts4(terms)") }
            db.prepareStatement("INSERT INTO BibleFts(terms) VALUES(?)").use {
                it.setString(1,fold("Jesús habló a la multitud")); it.executeUpdate()
            }
            db.prepareStatement("SELECT count(*) FROM BibleFts WHERE BibleFts MATCH ?").use { stmt ->
                for (q in listOf("JESUS hablo","jesús habló","Jes HAB")) {
                    stmt.setString(1,ftsQuery(q))
                    stmt.executeQuery().use { result -> assertTrue(result.next()); assertEquals(1,result.getInt(1)) }
                }
            }
        }
    }

    @Test fun importStructure() {
        val rows = codec.decodeFromString<List<VerseInput>>(asset("rv1909.json"))
        assertEquals(66,rows.distinctBy { it.book }.size)
        assertEquals(1189,rows.distinctBy { it.book to it.chapter }.size)
        assertEquals(31084,rows.size)
        val validator = VerseValidator()
        rows.forEach { validator.accept(it) }
        validator.finish()
        assertThrows(IllegalArgumentException::class.java) { VerseValidator().accept(rows[1]) }
        assertThrows(IllegalArgumentException::class.java) { VerseValidator().finish() }
        assertThrows(IllegalArgumentException::class.java) { VerseValidator().accept(rows[0].copy(text = "")) }
    }

    @Test fun personalBackupRoundTrip() {
        val days = distribute(plan,Canon.keys.take(5),2,start)
        val personal = PersonalBackup(plans = listOf(plan),days = days,
            highlights = listOf(Highlight(uuid(),43,3,16,18,1)))
        val q = Passage(43003,16,18).quote(true)
        val data = Backup(2,listOf(q),emptyList(),emptyList(),Settings(),emptyMap(),personal)
        val raw = codec.encodeToString(data)
        assertEquals(data,decodeBackup(raw))
        assertTrue(decodeBackup(raw).quotes.single().text.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { personal.copy(days = days + days).validate(1) }
        assertThrows(IllegalArgumentException::class.java) { personal.copy(chapter = 10000).validate(1) }
    }
}

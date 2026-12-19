package com.despertar.app

import java.time.*
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @org.junit.Before fun loadBooks() { Canon.load(java.io.File("src/main/assets/canon.json").readText()) }
    private val monday = ZonedDateTime.parse("2025-03-03T07:00:00Z")
    private val a = Quote(text = "Uno")
    private val b = Quote(text = "Dos")
    private val backup = Backup(1, listOf(a), listOf(Reflection(quoteId = a.id, text = "Hoy")),
        emptyList(), Settings(), emptyMap())

    @Test fun filtersAndRecency() {
        val other = Quote(text = "Otro", categories = listOf(Category.FE))
        val pool = listOf(other, a, b, b.copy(id = uuid(), hidden = true))
        assertEquals(b, choose(pool, listOf(a.id), setOf(Category.IMPACTO), Kind.QUOTE))
        assertNull(choose(pool, emptyList(), emptySet(), Kind.VERSE))
        assertNull(choose(pool, emptyList(), emptySet(), null, true))
        assertEquals(a, choose(listOf(a, b), listOf(b.id, a.id), emptySet(), null))
    }

    @Test fun weekdaysAndPastTime() {
        val rule = Rule(days = setOf(1))
        assertEquals(monday.plusHours(1), nextAlarm(rule, monday, 0, 0))
        assertEquals(monday.plusWeeks(1).plusHours(1), nextAlarm(rule, monday.plusHours(1), 0, 0))
        assertNull(nextAlarm(rule.copy(enabled = false), monday, 0, 0))
    }

    @Test fun quietAndWindow() {
        assertNull(nextAlarm(Rule(), monday, 1320, 540))
        val slot = nextAlarm(Rule(start = 420, end = 540), monday, 1320, 540)
        assertEquals(monday.plusHours(2), slot)
        assertTrue(silent(1320, 1320, 420))
        assertFalse(silent(420, 1320, 420))
    }

    @Test fun crossMidnight() {
        val rule = Rule(days = setOf(1), start = 1439, end = 1)
        val midnight = monday.withHour(0).plusDays(1)
        assertEquals(midnight.plusMinutes(1), nextAlarm(rule, midnight, 0, 0))
        assertEquals(midnight.plusMinutes(1), nextAlarm(rule, midnight.minusMinutes(3), 1439, 1))
    }

    @Test fun daylightSavingGap() {
        val before = ZonedDateTime.parse("2025-03-30T01:00:00+01:00[Europe/Madrid]")
        assertEquals(before.toLocalDate().plusDays(1), nextAlarm(Rule(start = 150, end = 150), before, 0, 0)?.toLocalDate())
    }

    @Test fun leitner() {
        var card = MemorizeCard(a.id)
        for (days in listOf(2, 4, 8, 16, 16)) {
            card = review(card, true, 100)
            assertEquals(100 + days * 86400000L, card.nextReviewAt)
        }
        assertEquals(MemorizeCard(a.id, 1, 86400000L), review(card, false, 0))
    }

    @Test fun leapDay() {
        val day = LocalDate.parse("2024-02-29")
        assertEquals(2L, daysBetween(day.minusDays(1), day.plusDays(1)))
        assertEquals(100, yearPercent(LocalDate.parse("2024-12-31")))
        assertEquals(16, yearPercent(day))
        assertTrue(memento(Settings(goal = "Viaje", deadline = day.toString()), day)!!.contains("hoy"))
    }

    @Test fun references() {
        assertEquals(Reference("1 corintios", 13, 4, 7), parseReference("1 Corintios 13:4-7"))
        assertEquals(Reference("salmos", 23, null, null), parseReference("Salmos 23"))
        assertEquals(Reference("juan", 3, 16, 16), parseReference("Juan 3:16"))
        assertNull(parseReference("Juan 3:16-1"))
        assertNull(parseReference("Salmos 0"))
    }

    @Test fun roundTrip() {
        assertEquals(backup, decodeBackup(codec.encodeToString(backup)))
    }

    @Test fun invalidBackup() {
        for (bad in listOf(backup.copy(version = 3), backup.copy(quotes = listOf(a, a)),
            backup.copy(settings = Settings(quietTo = 1440)), backup.copy(cards = listOf(MemorizeCard(a.id, 8))),
            backup.copy(settings = Settings(birth = "2021-02-29")))) {
            assertThrows(IllegalArgumentException::class.java) { decodeBackup(codec.encodeToString(bad)) }
        }
        assertThrows(IllegalArgumentException::class.java) { decodeBackup("{}") }
    }

    @Test fun verseImport() {
        val pack = Bible(1, listOf(Verse("Juan 3:16", "Ejemplo")))
        assertEquals(Kind.VERSE, decodeVerses(codec.encodeToString(pack)).single().kind)
        assertThrows(IllegalArgumentException::class.java) {
            decodeVerses(codec.encodeToString(pack.copy(verses = pack.verses + pack.verses)))
        }
    }

    @Test fun binaryFit() {
        assertEquals(23, fit(6, 70) { it * 10 <= 239 })
        assertEquals(6, fit(6, 70) { false })
        assertEquals(70, fit(6, 70) { true })
    }
}

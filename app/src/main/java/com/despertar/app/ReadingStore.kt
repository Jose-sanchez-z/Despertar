package com.despertar.app

import androidx.room.withTransaction
import com.despertar.app.AppContainer as App
import java.time.LocalDate
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

val scripture get() = App.scripture
fun scheduleFlow() = combine(scripture.plans(), scripture.days(), scripture.completed()) { plans, days, done ->
    scheduleFor(plans,days,done)
}
suspend fun activeSchedule() = scheduleFor(scripture.allReadingPlan(), scripture.allPlanDay(), scripture.allPlanProgress())

fun saveOptions(change: (ReaderOptions) -> ReaderOptions) {
    App.scope.launch {
        App.update { it.copy(reader = change(it.reader)) }
        updateBibleWidgets()
    }
}

suspend fun savePlan(plan: ReadingPlan, rows: List<PlanDay>) {
    App.db.withTransaction {
        scripture.deactivate()
        scripture.put(plan.copy(active = true))
        scripture.clearDays(plan.id)
        rows.forEach { scripture.put(it) }
    }
    reschedule()
    updateBibleWidgets()
}

suspend fun recordReading(key: Int, cycle: Int, minutes: Int): String {
    val message = App.db.withTransaction {
        val now = System.currentTimeMillis()
        val read = scripture.allReadingProgress().filter { it.cycle == cycle && it.translationId == RV }
            .map { it.key }.toMutableSet()
        val fresh = read.add(key)
        scripture.put(ReadingProgress(RV, key/1000, key%1000, now, cycle))
        scripture.put(ReadingSession(uuid(), LocalDate.now().toString(), key, minutes, cycle, now))
        activeSchedule()?.let { if (key in it.remaining) scripture.put(PlanProgress(it.plan.id, key, now)) }
        val book = Canon.books[key/1000-1]
        when {
            !fresh -> "Relectura guardada"
            completed(read) -> "¡Has completado toda la Biblia! · Ciclo $cycle"
            completed(read, book.keys) -> "Has terminado ${book.name} · ¡Felicidades!"
            else -> "Capítulo leído"
        }
    }
    App.scope.launch { updateBibleWidgets() }
    return message
}

suspend fun paint(p: Passage, color: Int?) {
    App.db.withTransaction {
        // Split overlapping bands to preserve the portions outside the selection.
        for (old in scripture.allHighlight()) {
            if (old.bookId*1000+old.chapter != p.key || old.verseEnd < p.start || old.verseStart > p.end) continue
            scripture.unpaint(old.id)
            if (old.verseStart < p.start) scripture.put(old.copy(id = uuid(), verseEnd = p.start-1))
            if (old.verseEnd > p.end) scripture.put(old.copy(id = uuid(), verseStart = p.end+1))
        }
        if (color != null) scripture.put(Highlight(uuid(), p.key/1000, p.key%1000, p.start, p.end, color))
    }
}

suspend fun dailyVerse(source: Int): Quote? = when (source) {
    1 -> scripture.allHighlight().randomOrNull()?.let {
        Passage(it.bookId*1000+it.chapter, it.verseStart, it.verseEnd).saveReading(it.verseStart != it.verseEnd)
    }
    2 -> App.pick(kind = Kind.VERSE, favorites = true)
    else -> App.pick(kind = if (source == 3) Kind.VERSE else null)
}

package com.despertar.app

import com.despertar.app.AppContainer as App
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable data class PersonalBackup(
    val progress: List<ReadingProgress> = emptyList(),
    val sessions: List<ReadingSession> = emptyList(),
    val highlights: List<Highlight> = emptyList(),
    val notes: List<Note> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val plans: List<ReadingPlan> = emptyList(),
    val days: List<PlanDay> = emptyList(),
    val done: List<PlanProgress> = emptyList(),
    val chapter: Int = 1001, val position: Int = 0, val offset: Int = 0
) {
    fun validate(cycle: Int) {
        fun date(raw: String) = runCatching { LocalDate.parse(raw).year in 1..9999 }.getOrDefault(false)
        fun range(b: Int,c: Int,a: Int,z: Int) = b in 1..66 && c in 1..999 && Passage(b*1000+c,a,z).valid()
        fun ids(list: List<String>) = list.distinct().size == list.size && list.all { validId(it) }
        val valid = Canon.keys.toSet()
        require(chapter in valid && position in 0 until Canon.count(chapter) && offset in 0..1000000)
        require(progress.distinctBy { it.cycle to it.key }.size == progress.size)
        require(progress.all { it.translationId == RV && it.bookId in 1..66 && it.chapter in 1..999 &&
            it.key in valid && it.readAt >= 0 && it.cycle in 1..cycle })
        require(ids(sessions.map { it.id }) && sessions.all { it.chapterKey in valid && it.cycle in 1..cycle &&
            date(it.date) && it.readAt >= 0 && (it.minutes ?: 0) >= 0 })
        require(ids(highlights.map { it.id }) && highlights.all {
            range(it.bookId,it.chapter,it.verseStart,it.verseEnd) && it.color in 0..5 })
        require(ids(notes.map { it.id }) && notes.all { range(it.bookId,it.chapter,it.verseStart,it.verseEnd) &&
            it.text.isNotBlank() && it.text.length <= 12000 && it.createdAt >= 0 && it.updatedAt >= it.createdAt })
        require(ids(bookmarks.map { it.id }) && bookmarks.all { range(it.bookId,it.chapter,it.verseStart,it.verseEnd) })
        require(ids(plans.map { it.id }) && plans.count { it.active } <= 1)
        val byId = plans.associateBy { it.id }
        require(plans.all { it.name.isNotBlank() && it.name.length <= 120 && (it.reminder ?: 0) in 0..1439 &&
            it.weekdays.isNotEmpty() && it.weekdays.distinct() == it.weekdays && it.weekdays.all { n -> n in 1..7 } })
        require(days.distinctBy { it.planId to it.date }.size == days.size)
        require(days.all { it.planId in byId && date(it.date) &&
            LocalDate.parse(it.date).dayOfWeek.value in byId.getValue(it.planId).weekdays && it.passages.isNotEmpty() })
        for (rows in days.groupBy { it.planId }.values) {
            val keys = rows.sortedBy { it.date }.flatMap { it.passages }
            require(keys.all { it in valid } && keys == keys.distinct().sorted())
        }
        require(done.distinctBy { it.planId to it.chapterKey }.size == done.size)
        require(done.all { it.planId in byId && it.chapterKey in valid && it.readAt >= 0 })
    }
}

suspend fun personalBackup() = with(scripture) {
    PersonalBackup(allReadingProgress(),allReadingSession(),allHighlight(),allNote(),allBookmark(),
        allReadingPlan(),allPlanDay(),allPlanProgress(),lastKey(),App.prefs.getInt("position",0),
        App.prefs.getInt("offset",0))
}

suspend fun restorePersonal(b: PersonalBackup) = with(scripture) {
    clearReadingProgress(); clearReadingSession(); clearHighlight(); clearNote(); clearBookmark()
    clearPlanProgress(); clearPlanDay(); clearReadingPlan()
    b.progress.forEach { put(it) }
    b.sessions.forEach { put(it) }
    b.highlights.forEach { put(it) }
    b.notes.forEach { put(it) }
    b.bookmarks.forEach { put(it) }
    b.plans.forEach { put(it) }
    b.days.forEach { put(it) }
    b.done.forEach { put(it) }
}

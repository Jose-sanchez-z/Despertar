package com.despertar.app

import androidx.room.withTransaction
import com.despertar.app.AppContainer as App
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable data class JournalFile(val version: Int, val notes: List<Reflection>)
@Serializable data class Backup(val version: Int, val quotes: List<Quote>, val notes: List<Reflection>,
    val cards: List<MemorizeCard>, val settings: Settings, val widgets: Map<Int, Design>,
    val personal: PersonalBackup = PersonalBackup())

fun validId(id: String) = runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)
fun Settings.valid(): Boolean = runCatching {
    with(reader) {
        require(size in 14..28 && spacing in 12..22 && margin in 6..40 && alignment in 0..2 &&
            theme in 0..3 && (brightness == -1 || brightness in 5..100) &&
            seconds in 10..300 && daily in 0..3 && cycle in 1..1000000)
    }
    require(purpose.length <= 500 && goal.length <= 120 && design.valid())
    require(birth.isEmpty() || !LocalDate.parse(birth).isAfter(LocalDate.now()))
    require(if (goal.isBlank()) deadline.isEmpty() else LocalDate.parse(deadline).year in 1..9999)
    require(quietFrom in 0..1439 && quietTo in 0..1439 && maximum in 1..30)
    require(rules.size <= 50 && rules.distinctBy { it.id }.size == rules.size)
    rules.all { validId(it.id) && it.start in 0..1439 && it.end in 0..1439 &&
        it.days.isNotEmpty() && it.days.all { n -> n in 1..7 } }
}.getOrDefault(false)

fun decodeBackup(raw: String): Backup {
    val tree = codec.parseToJsonElement(raw)
    val b = codec.decodeFromJsonElement<Backup>(tree)
    // Missing fields with Kotlin defaults must not silently replace a user's settings.
    if (b.version == 2) require(tree == codec.encodeToJsonElement(b))
    else require(tree.jsonObject.keys.containsAll(listOf("version","quotes","notes","cards","settings","widgets")))
    b.personal.validate(b.settings.reader.cycle)
    require(b.version in 1..2 && b.settings.valid() && b.widgets.all { it.key > 0 && it.value.valid() })
    val byId = b.quotes.associateBy { it.id }
    require(byId.size == b.quotes.size)
    b.quotes.forEach { q ->
        if (q.translationId != null) {
            require(q.translationId == RV && q.kind == Kind.VERSE)
            val p = requireNotNull(parseReference(requireNotNull(q.reference))).passage()
            require(q.bookId == p.key/1000 && q.chapter == p.key%1000 && q.verseStart == p.start && q.verseEnd == p.end)
            require(q.source == Source.USER || q.text.isEmpty())
        } else require(q.bookId == null && q.chapter == null && q.verseStart == null && q.verseEnd == null)
        require(validId(q.id) && (q.text.isNotBlank() || q.translationId != null) && q.text.length <= 4000 && q.language == "es")
        require(q.author.orEmpty().length <= 120 && q.reference.orEmpty().length <= 120)
        require(q.categories.isNotEmpty() && q.categories.distinct() == q.categories)
        require(q.createdAt >= 0 && (q.lastShownAt ?: 0) >= 0 && q.shownCount in 0 until Int.MAX_VALUE)
        require(q.search == searchKey(q.text, q.author, q.reference))
        require(q.source != Source.USER || !q.hidden)
        require(!q.memorize || q.kind == Kind.VERSE)
    }
    require(b.notes.distinctBy { it.id }.size == b.notes.size)
    require(b.notes.all { validId(it.id) && it.text.isNotBlank() && it.text.length <= 20000 &&
        it.createdAt >= 0 && it.snapshot.length <= 4300 && (it.quoteId == null || validId(it.quoteId)) })
    require(b.cards.all { it.box in 1..5 && it.nextReviewAt >= 0 })
    require(b.cards.map { it.quoteId }.sorted() == b.quotes.filter { it.memorize }.map { it.id }.sorted())
    if (b.version == 1) {
        val migrated = b.quotes.map { q ->
            if (q.kind == Kind.VERSE && q.source == Source.BUILTIN) {
                val p = requireNotNull(parseReference(requireNotNull(q.reference))).passage()
                require(q.id == p.quote(false).id)
                q.copy(text = "", search = searchKey("", q.author,q.reference), translationId = RV,
                    bookId = p.key/1000, chapter = p.key%1000, verseStart = p.start, verseEnd = p.end)
            } else q
        }
        return b.copy(quotes = migrated)
    }
    return b
}

fun decodeVerses(raw: String): List<Quote> {
    val pack = codec.decodeFromString<Bible>(raw)
    require(pack.version == 1 && pack.verses.size in 1..40000)
    val refs = mutableSetOf<String>()
    return pack.verses.map { verse ->
        val ref = requireNotNull(parseReference(verse.reference))
        require(ref.from != null && ref.from == ref.to && verse.reference.length <= 120)
        require(refs.add(ref.prefix + ref.from) && verse.text.isNotBlank() && verse.text.length <= 4000)
        Quote(id = stableId("user-verse:${ref.prefix}${ref.from}"), reference = verse.reference.trim(),
            text = verse.text.trim(), kind = Kind.VERSE, categories = listOf(Category.FE))
    }
}

suspend fun exportBackup(): String {
    val settings = App.settings.first()
    val widgets = allWidgets().associateWith { widgetDesign(it, settings.design) }
    return codec.encodeToString(App.db.withTransaction {
        Backup(2, App.dao.changes(), App.dao.notes(), App.dao.deck(), settings, widgets, personalBackup())
    })
}

suspend fun verifyLinks(b: Backup) {
    val fixed = b.settings.rules.mapNotNull { it.fixed } + b.widgets.values.mapNotNull { it.fixed } +
        listOfNotNull(b.settings.design.fixed)
    val byId = b.quotes.associateBy { it.id }
    require(fixed.all { validId(it) && byId[it]?.kind == Kind.VERSE })
    val ids = b.quotes.mapTo(hashSetOf()) { it.id }
    for (q in b.quotes) {
        val exists = App.dao.find(q.id)
        if (q.source == Source.BUILTIN) {
            require(exists != null && exists.source == Source.BUILTIN && q.text == exists.text &&
                q.reference == exists.reference && q.author == exists.author &&
                q.kind == exists.kind && q.categories == exists.categories && q.translationId == exists.translationId)
        } else require(exists?.source != Source.BUILTIN)
    }
    b.notes.mapNotNull { it.quoteId }.distinct().filterNot { it in ids }.forEach {
        require(App.dao.find(it)?.source == Source.BUILTIN)
    }
}

suspend fun restore(b: Backup) {
    val previous = App.settings.first()
    try {
        App.db.withTransaction {
            verifyLinks(b)
            val dao = App.dao
            dao.clearCards(); dao.clearNotes(); dao.clearCustom(); dao.reset()
            b.quotes.forEach { dao.save(it.linked()) }
            b.notes.forEach { dao.save(it) }
            b.cards.forEach { dao.save(it) }
            restorePersonal(b.personal)
            App.scripture.redact()
            App.update { b.settings }
        }
    } catch (e: Exception) {
        App.update { previous }
        throw e
    }
    App.prefs.edit().remove("today").remove("day").putInt("chapter",b.personal.chapter)
        .putInt("position",b.personal.position).putInt("offset",b.personal.offset).apply()
    reschedule()
    allWidgets().forEach { id ->
        configure(id, b.widgets[id] ?: b.settings.design)
        renderWidget(id, true)
    }
}

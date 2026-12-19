package com.despertar.app

import android.util.JsonReader
import android.util.JsonToken
import androidx.room.withTransaction
import com.despertar.app.AppContainer as App
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.Reader

val importProgress = MutableStateFlow(0f)

private fun JsonReader.readVerse(): VerseInput {
    beginObject()
    val values = mutableMapOf<String, Int>()
    var text: String? = null
    while (hasNext()) {
        val name = nextName()
        if (name == "text") {
            require(peek() == JsonToken.STRING && text == null)
            text = nextString()
        } else {
            require(name in setOf("book","chapter","verse") && name !in values && peek() == JsonToken.NUMBER)
            values[name] = nextInt()
        }
    }
    endObject()
    return VerseInput(values.getValue("book"), values.getValue("chapter"), values.getValue("verse"), requireNotNull(text))
}

// One transaction makes interrupted installs retryable. Only one batch of strings lives in memory.
suspend fun importTranslation(manifest: Translation, input: Reader) {
    require(manifest.license == "Public Domain" && manifest.id.matches(Regex("[a-z0-9_-]+")) &&
        manifest.source.startsWith("https://") && manifest.version > 0)
    val validator = VerseValidator()
    val db = App.scripture
    val total = Canon.keys.sumOf { Canon.count(it) }
    App.db.withTransaction {
        val prev = db.manifest(manifest.id)
        if (prev == manifest) return@withTransaction
        if (prev != null) {
            require(manifest.version > prev.version)
            db.clearIndex(manifest.id)
            db.clearEdition(manifest.id)
        }
        var id = db.maxId()
        val upgrade = manifest.id == RV && db.hasLegacyVerses()
        JsonReader(input).use { json ->
            json.beginArray()
            while (json.hasNext()) {
                val batch = ArrayList<BibleVerse>(300)
                while (batch.size < 300 && json.hasNext()) {
                    val row = json.readVerse()
                    validator.accept(row)
                    batch.add(BibleVerse(++id, manifest.id, row.book, row.chapter, row.verse, row.text))
                }
                db.insertVerses(batch)
                db.indexVerses(batch.map { BibleFts(it.id, fold(it.text)) })
                if (manifest.id == RV) {
                    val links = batch.map { Passage(it.bookId*1000+it.chapter, it.verse, it.verse).quote(false) }
                    App.dao.seed(links)
                    if (upgrade) links.forEach { q ->
                        db.link(q.id, q.search, RV, q.bookId!!, q.chapter!!, q.verseStart!!)
                    }
                }
                importProgress.value = validator.total.toFloat()/total
            }
            json.endArray()
            require(json.peek() == JsonToken.END_DOCUMENT)
        }
        validator.finish()
        if (upgrade) {
            db.legacyUserVerses().forEach { App.dao.save(it.linked()) }
            db.redact()
        }
        db.edition(manifest)
    }
}

fun Passage.quote(personal: Boolean): Quote {
    require(valid())
    return Quote(id = stableId(if (personal) "mine:$label" else "rv:$label"), text = "",
        reference = label, kind = Kind.VERSE, categories = listOf(Category.FE),
        source = if (personal) Source.USER else Source.BUILTIN, translationId = RV,
        bookId = key/1000, chapter = key%1000, verseStart = start, verseEnd = end)
}

suspend fun Passage.saveReading(personal: Boolean = true): Quote {
    val q = quote(personal)
    App.dao.seed(listOf(q))
    return checkNotNull(App.dao.find(q.id)).resolved()
}

suspend fun Quote.resolved(): Quote {
    if (translationId == null || text.isNotEmpty()) return this
    val lines = App.scripture.verses(translationId, bookId!!, chapter!!, verseStart!!, verseEnd!!)
    return copy(text = lines.joinToString(" ") { it.text })
}

suspend fun Quote.linked(): Quote {
    if (kind != Kind.VERSE || source != Source.USER || text.isEmpty()) return this
    val p = reference?.let { parseReference(it)?.passage() } ?: return this
    val original = p.quote(false).resolved().text
    val stored = if (text == original) "" else text
    return copy(text = stored, search = searchKey(stored,author,reference),
        translationId = RV, bookId = p.key/1000, chapter = p.key%1000,
        verseStart = p.start, verseEnd = p.end)
}

suspend fun Quote.withEdits(body: String, ref: String?, by: String?, type: Kind, cats: List<Category>): Quote {
    val unchanged = translationId != null && text == body && App.dao.find(id)?.text == ""
    val target = if (type == Kind.VERSE && unchanged && ref != reference)
        ref?.let { parseReference(it)?.passage() } else null
    val value = target?.quote(false)?.resolved()?.text ?: body
    return copy(text = value, author = by, reference = ref, kind = type, categories = cats,
        memorize = memorize && type == Kind.VERSE, search = searchKey(value, by, ref),
        translationId = null, bookId = null, chapter = null, verseStart = null, verseEnd = null).linked()
}

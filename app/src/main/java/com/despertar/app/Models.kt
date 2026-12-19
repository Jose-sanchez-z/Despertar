package com.despertar.app

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.Normalizer
import java.util.UUID
import kotlin.random.Random

enum class Kind(val title: String) { VERSE("Versículo"), QUOTE("Frase"), QUESTION("Pregunta") }
enum class Category(val title: String) {
    FE("Fe"), DISCIPLINA("Disciplina"), ESTOICISMO("Estoicismo"), IMPACTO("Impacto"),
    PROPOSITO("Propósito"), GRATITUD("Gratitud"), SABIDURIA("Sabiduría")
}
enum class Source { BUILTIN, USER, ONLINE }
enum class Feed(val title: String) { RANDOM("Aleatoria"), FAVORITES("Favoritos"), PURPOSE("Mi propósito") }

val codec = Json { encodeDefaults = true }
fun stableId(value: String) = UUID.nameUUIDFromBytes(value.toByteArray()).toString()
fun uuid() = UUID.randomUUID().toString()
private val marks = Regex("\\p{M}+")
fun fold(s: String) = marks.replace(Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD), "")
fun searchKey(text: String, author: String?, reference: String?) =
    fold("$text ${author.orEmpty()} ${reference.orEmpty()}")

@Serializable @Entity
data class Quote(
    @PrimaryKey val id: String = uuid(),
    val text: String,
    val author: String? = null,
    val reference: String? = null,
    val kind: Kind = Kind.QUOTE,
    val categories: List<Category> = listOf(Category.IMPACTO),
    val language: String = "es",
    val source: Source = Source.USER,
    val favorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val lastShownAt: Long? = null,
    val shownCount: Int = 0,
    val memorize: Boolean = false,
    val hidden: Boolean = false,
    val search: String = searchKey(text, author, reference),
    val translationId: String? = null, val bookId: Int? = null, val chapter: Int? = null,
    val verseStart: Int? = null, val verseEnd: Int? = null
) {
    val credit get() = listOfNotNull(reference, author).joinToString(" · ")
}
@Serializable @Entity
data class Reflection(@PrimaryKey val id: String = uuid(), val quoteId: String? = null,
    val text: String, val createdAt: Long = System.currentTimeMillis(), val snapshot: String = "")

@Serializable @Entity
data class MemorizeCard(@PrimaryKey val quoteId: String, val box: Int = 1, val nextReviewAt: Long = 0)

@Serializable
data class Design(val template: String = "Medianoche", val accent: String = "",
    val background: String = "172031", val category: Category? = null, val feed: Feed = Feed.RANDOM,
    val hours: Int = 6, val system: Boolean = false, val fixed: String? = null)

@Serializable
data class Settings(val light: Boolean = false, val design: Design = Design(),
    val purpose: String = "", val birth: String = "", val goal: String = "", val deadline: String = "",
    val guided: Boolean = false, val rules: List<Rule> = emptyList(), val quietFrom: Int = 1320,
    val quietTo: Int = 420, val maximum: Int = 5, val reader: ReaderOptions = ReaderOptions())

@Serializable
data class Rule(val id: String = uuid(), val start: Int = 480, val end: Int = 480,
    val days: Set<Int> = (1..7).toSet(), val categories: Set<Category> = emptySet(),
    val kind: Kind? = null, val enabled: Boolean = true, val fixed: String? = null)

data class Reference(val book: String, val chapter: Int, val from: Int?, val to: Int?) {
    val prefix get() = "$book $chapter:"
}
private val pattern = Regex("""^((?:[123] *)?[a-z. ]+?) *(\d{1,3})(?::(\d{1,3})(?:\s*[-–]\s*(\d{1,3}))?)?$""")
fun parseReference(input: String): Reference? {
    val (book, c, f, t) = pattern.matchEntire(fold(input.trim()).replace(Regex("\\s+"), " "))
        ?.destructured ?: return null
    val first = f.toIntOrNull()
    val last = t.toIntOrNull() ?: first
    if (c.toInt() < 1 || (first != null && (first < 1 || last!! < first))) return null
    val entry = Canon.lookup(book) ?: return null
    if (c.toInt() > entry.chapters || (last ?: 1) > entry.counts[c.toInt()-1]) return null
    return Reference(fold(entry.name), c.toInt(), first, last)
}

fun choose(pool: List<Quote>, recent: List<String>, cats: Set<Category>, kind: Kind?,
           favorites: Boolean = false, random: Random = Random.Default): Quote? {
    val valid = pool.filter { q -> !q.hidden && (!favorites || q.favorite) &&
        (kind == null || q.kind == kind) && (cats.isEmpty() || q.categories.any { it in cats }) }
    val fresh = valid.filter { it.id !in recent }
    return fresh.randomOrNull(random) ?: valid.maxByOrNull { recent.indexOf(it.id) }
}

package com.despertar.app

import kotlinx.serialization.Serializable

const val RV = "rv1909"

@Serializable data class Book(val id: Int, val order: Int, val name: String, val aliases: List<String>,
    val testament: String, val counts: List<Int>) {
    val chapters get() = counts.size
    val keys get() = (1..chapters).map { id * 1000 + it }
}

object Canon {
    lateinit var books: List<Book>
        private set
    lateinit var keys: List<Int>
        private set
    private lateinit var names: Map<String, Book>
    fun load(raw: String) {
        books = codec.decodeFromString<List<Book>>(raw)
        require(books.map { it.id } == (1..66).toList() && books.all {
            it.order == it.id && it.counts.all { n -> n > 0 } && it.testament == (if (it.id <= 39) "AT" else "NT")
        })
        keys = books.flatMap { it.keys }
        require(keys.size == 1189 && keys.sumOf { count(it) } in 31002..31202)
        names = books.flatMap { b -> (b.aliases + b.name).map { normalize(it) to b } }.toMap()
    }
    private fun normalize(s: String) = fold(s).replace(" ", "").replace(".", "")
    fun lookup(name: String) = names[normalize(name)]
    fun count(key: Int) = books[key/1000-1].counts[key%1000-1]
    fun label(key: Int) = books[key/1000-1].name + " " + key%1000
    fun move(key: Int, delta: Int): Int? = keys.getOrNull(keys.indexOf(key) + delta)
}

fun Reference.passage(): Passage {
    val key = requireNotNull(Canon.lookup(book)).id*1000 + chapter
    return Passage(key, from ?: 1, to ?: Canon.count(key))
}

@Serializable data class Passage(val key: Int, val start: Int, val end: Int) {
    val label get() = Canon.label(key) + ":$start" + if (start == end) "" else "-$end"
    fun valid() = key in Canon.keys && start in 1..end && end <= Canon.count(key)
}

@Serializable data class VerseInput(val book: Int, val chapter: Int, val verse: Int, val text: String)
class VerseValidator {
    private var index = 0
    private var expected = 1
    var total = 0
        private set
    fun accept(row: VerseInput) {
        val key = Canon.keys.getOrNull(index) ?: error("Versículos adicionales")
        require(row.book == key/1000 && row.chapter == key%1000 && row.verse == expected &&
            row.text.isNotBlank() && row.text.length <= 4000) { "Referencia inválida en fila ${total+1}" }
        total++
        if (expected == Canon.count(key)) { index++; expected = 1 } else expected++
    }
    fun finish() = require(index == 1189 && expected == 1 && total in 31002..31202)
}

private val word = Regex("[a-z0-9]+")
fun tokens(input: String) = word.findAll(fold(input)).map { it.value }.take(12).toList()
fun ftsQuery(input: String) = tokens(input).joinToString(" ") { "$it*" }

@Serializable data class ReaderOptions(
    val size: Int = 20, val spacing: Int = 15, val margin: Int = 18,
    val alignment: Int = 0, val theme: Int = 2, val continuous: Boolean = false,
    val awake: Boolean = false, val brightness: Int = -1, val auto: Boolean = false,
    val seconds: Int = 30, val daily: Int = 0, val cycle: Int = 1
)

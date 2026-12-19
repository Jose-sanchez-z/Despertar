package com.despertar.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.dp
import com.despertar.app.AppContainer as App
import kotlinx.coroutines.*

typealias OpenChapter = (Int, Int) -> Unit
val palette = listOf(0xFFFFCB44, 0xFF70CD8B, 0xFF69BAFF, 0xFFE48DFF, 0xFFFF8272, 0xFF42D5CB).map { Color(it) }
fun lastKey() = App.prefs.getInt("chapter", 1001).takeIf { it in Canon.keys } ?: 1001

@Composable fun BibleHub(s: Settings, initial: String, firstKey: Int) {
    var page by rememberSaveable { mutableStateOf(initial) }
    var parent by rememberSaveable { mutableStateOf("Biblia") }
    var chapter by rememberSaveable { mutableIntStateOf(firstKey.takeIf { it in Canon.keys } ?: lastKey()) }
    var verse by rememberSaveable { mutableIntStateOf(if (firstKey > 0) 1 else 0) }
    val open: OpenChapter = { k, v ->
        if (page != "Leer") parent = page
        chapter = k; verse = v; page = "Leer"
    }
    fun back() { page = if (page == "Leer") parent else "Biblia" }
    BackHandler(page != "Biblia") { back() }
    Column(Modifier.fillMaxSize()) {
        if (page != "Biblia" && page != "Leer") TextButton({ back() }) { Text("‹  Biblia   /   $page") }
        when (page) {
            "Leer" -> key(chapter) { ChapterReader(s, chapter, verse, open, { back() }, { page = "Libros" }) }
            "Libros" -> BookGrid(open)
            "Buscar" -> BibleSearch(open)
            "Anotaciones" -> Annotations(open)
            "Progreso" -> Statistics(s.reader.cycle, open)
            "Planes" -> Plans(open)
            else -> Page {
                Text("REINA-VALERA 1909", color = MaterialTheme.colorScheme.primary)
                Heading("Biblia personal")
                val last = lastKey()
                Card(Modifier.fillMaxWidth().clickable { open(last, 0) }) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Continuar leyendo")
                        Heading(Canon.label(last))
                        Text("Abrir capítulo  →")
                    }
                }
                ReferenceInput { open(it.key, it.start) }
                listOf("Libros", "Buscar", "Anotaciones", "Progreso", "Planes").forEach { name ->
                    FilledTonalButton({ page = name }, Modifier.fillMaxWidth()) {
                        Text(when (name) {
                            "Anotaciones" -> "Mis notas, subrayados y marcadores"
                            "Planes" -> "Planes de lectura"
                            else -> name
                        })
                    }
                }
                Text("Versículo del día · origen en Hoy")
                Strip {
                    listOf("Mezcla", "Subrayados", "Favoritos", "Biblia").forEachIndexed { i, name ->
                        FilterChip(s.reader.daily == i, { saveOptions { it.copy(daily = i) } }, { Text(name) })
                    }
                }
                Text("Si la selección está vacía se usará un versículo de la biblioteca.")
            }
        }
    }
}

@Composable fun ReferenceInput(label: String = "Ir", action: (Passage) -> Unit) {
    var term by rememberSaveable { mutableStateOf("") }
    val ref = remember(term) { parseReference(term)?.passage() }
    Field("Referencia · Jn 3:16 o 1 Co 13:4-7", term) { term = it }
    if (term.isNotBlank()) {
        if (ref == null) Text("Comprueba el libro, capítulo y versículos.")
        else TextButton({ action(ref); term = "" }) { Text("$label · ${ref.label}") }
    }
}

@Composable private fun BookGrid(open: OpenChapter) {
    var number by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(number > 0) { number = 0 }
    LazyVerticalGrid(GridCells.Adaptive(if (number == 0) 135.dp else 64.dp),
        contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (number == 0) {
            listOf("AT", "NT").forEach { t ->
                item(span = { GridItemSpan(maxLineSpan) }) { Heading(if (t == "AT") "Antiguo Testamento" else "Nuevo Testamento") }
                items(Canon.books.filter { it.testament == t }) { book ->
                    FilledTonalButton({ number = book.id }, contentPadding = PaddingValues(6.dp)) { Text(book.name) }
                }
            }
        } else {
            val book = Canon.books[number-1]
            item(span = { GridItemSpan(maxLineSpan) }) { TextButton({ number = 0 }) { Heading("‹  " + book.name) } }
            items(book.chapters) { index ->
                FilledTonalButton({ open(number*1000+index+1, 1) }, contentPadding = PaddingValues(4.dp)) { Text((index+1).toString()) }
            }
        }
    }
}

@Composable private fun FilterBook(book: Int, select: (Int) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Box {
        TextButton({ show = true }) { Text((Canon.books.getOrNull(book-1)?.name ?: "Todos los libros") + " ▾") }
        DropdownMenu(show, { show = false }, Modifier.heightIn(max = 340.dp)) {
            DropdownMenuItem({ Text("Todos") }, { select(0); show = false })
            Canon.books.forEach { b -> DropdownMenuItem({ Text(b.name) }, { select(b.id); show = false }) }
        }
    }
}

private fun matchText(text: String, words: List<String>, color: Color) = buildAnnotatedString {
    append(text)
    val folded = fold(text)
    words.forEach { token ->
        Regex("\\b" + Regex.escape(token)).findAll(folded).forEach {
            addStyle(SpanStyle(background = color.copy(alpha = .35f)), it.range.first, it.range.last+1)
        }
    }
}

@Composable private fun BibleSearch(open: OpenChapter) {
    var input by rememberSaveable { mutableStateOf("") }
    var book by rememberSaveable { mutableIntStateOf(0) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    var cap by remember(input, book, section) { mutableIntStateOf(80) }
    val ref = parseReference(input)?.passage()
    val hits by produceState(emptyList<BibleVerse>(), input, book, section, cap) {
        val query = ftsQuery(input)
        value = emptyList()
        if (query.isNotEmpty() && ref == null) {
            delay(200)
            value = scripture.search(RV, query, if (book > 0) book else if (section == 2) 40 else 1,
                if (book > 0) book else if (section == 1) 39 else 66, cap)
        }
    }
    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Field("Palabra o referencia", input) { input = it }
            Strip {
                listOf("Toda", "AT", "NT").forEachIndexed { i, label ->
                    FilterChip(section == i && book == 0, { section = i; book = 0 }, { Text(label) })
                }
                FilterBook(book) { book = it; section = 0 }
            }
            if (ref != null) Button({ open(ref.key, ref.start) }) { Text(ref.label) }
            else if (input.isNotBlank() && hits.isEmpty()) Text("Sin resultados")
        }
        hits.groupBy { it.bookId }.forEach { (id, rows) ->
            item { Heading(Canon.books[id-1].name) }
            items(rows, key = { it.id }) { v ->
                val accent = MaterialTheme.colorScheme.primary
                Text(remember(v, input, accent) { matchText("${v.chapter}:${v.verse}  ${v.text}", tokens(input), accent) },
                    Modifier.fillMaxWidth().clickable { open(v.bookId*1000+v.chapter, v.verse) }.padding(6.dp))
            }
        }
        if (hits.size == cap) item { Button({ cap += 80 }) { Text("Ver más") } }
    }
}

private data class Entry(val p: Passage, val title: String, val color: Int?, val extra: String = "")
@Composable private fun Annotations(open: OpenChapter) {
    val notes by remember { scripture.notes() }.collectAsState(emptyList())
    val marks by remember { scripture.highlights() }.collectAsState(emptyList())
    val pins by remember { scripture.bookmarks() }.collectAsState(emptyList())
    var book by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableIntStateOf(-1) }
    var term by rememberSaveable { mutableStateOf("") }
    val rows by produceState(emptyList<Entry>(), notes, marks, pins, book, filter, term) {
        val all = notes.map { Entry(Passage(it.bookId*1000+it.chapter,it.verseStart,it.verseEnd),it.text,null) } +
            marks.map { Entry(Passage(it.bookId*1000+it.chapter,it.verseStart,it.verseEnd),"Subrayado",it.color) } +
            pins.map { Entry(Passage(it.bookId*1000+it.chapter,it.verseStart,it.verseEnd),"Marcador",null) }
        value = all.filter { (book == 0 || it.p.key/1000 == book) && (filter == -1 || filter == it.color) }
            .map { it.copy(extra = it.p.quote(false).resolved().text) }
            .filter { fold(it.title + " " + it.p.label + " " + it.extra).contains(fold(term)) }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Heading("Mis notas y subrayados")
            Field("Buscar en notas y texto", term) { term = it }
            FilterBook(book) { book = it }
            ColorStrip { filter = it ?: -1 }
            Text(if (filter == -1) "Todos los colores" else colorNames[filter])
        }
        items(rows) { e ->
            Card(Modifier.fillMaxWidth().clickable { open(e.p.key, e.p.start) }) {
                Column(Modifier.padding(14.dp)) {
                    Text(e.p.label, color = MaterialTheme.colorScheme.primary)
                    Text(e.title, Modifier.background(e.color?.let { palette[it].copy(alpha = .36f) } ?: Color.Transparent))
                    Text(e.extra, fontFamily = readingFont, maxLines = 4)
                }
            }
        }
    }
}

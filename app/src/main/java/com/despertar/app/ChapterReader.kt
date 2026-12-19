package com.despertar.app

import android.app.Activity
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.view.WindowManager
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.despertar.app.AppContainer as App
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.abs

val colorNames = listOf("Miel", "Verde", "Azul", "Lila", "Coral", "Turquesa")
@Composable fun ColorStrip(pick: (Int?) -> Unit) {
    Strip {
        palette.forEachIndexed { i, color ->
            Surface(onClick = { pick(i) }, modifier = Modifier.size(42.dp).semantics { contentDescription = colorNames[i] },
                shape = MaterialTheme.shapes.large, color = color) {}
        }
        TextButton({ pick(null) }) { Text("Quitar") }
    }
}

private val paper = listOf(Color.White, Color(0xFFF4E7CC), Color(0xFF171B21), Color.Black)
private val ink = listOf(Color(0xFF21242A), Color(0xFF392A1B), Color(0xFFE4E3DE), Color(0xFFE6E6E6))
private val alignments = listOf(TextAlign.Start, TextAlign.Justify, TextAlign.Center)

@Composable private fun Comfort(o: ReaderOptions, close: () -> Unit) {
    var draft by remember { mutableStateOf(o) }
    Dialog(close) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)) {
                Heading("Lectura")
                Strip { listOf("Claro","Sepia","Oscuro","AMOLED").forEachIndexed { i, name ->
                    FilterChip(draft.theme == i, { draft = draft.copy(theme = i) }, { Text(name) })
                } }
                Text("En el principio…", Modifier.fillMaxWidth().background(paper[draft.theme]).padding(draft.margin.dp),
                    fontFamily = readingFont, fontSize = draft.size.sp, lineHeight = (draft.size*draft.spacing/10f).sp,
                    color = ink[draft.theme], textAlign = alignments[draft.alignment])
                Text("Tamaño · ${draft.size} sp")
                Slider(draft.size.toFloat(), { draft = draft.copy(size = it.toInt()) }, valueRange = 14f..28f)
                Text("Interlineado · ${draft.spacing/10f}")
                Slider(draft.spacing.toFloat(), { draft = draft.copy(spacing = it.toInt()) }, valueRange = 12f..22f)
                Text("Márgenes · ${draft.margin} dp")
                Slider(draft.margin.toFloat(), { draft = draft.copy(margin = it.toInt()) }, valueRange = 6f..40f)
                Strip { listOf("Izquierda","Justificar","Centro").forEachIndexed { i, name ->
                    FilterChip(draft.alignment == i, { draft = draft.copy(alignment = i) }, { Text(name) })
                } }
                Toggle("Párrafo continuo", draft.continuous) { draft = draft.copy(continuous = it) }
                Toggle("Mantener encendida", draft.awake) { draft = draft.copy(awake = it) }
                Toggle("Brillo de lectura", draft.brightness >= 0) { draft = draft.copy(brightness = if (it) 50 else -1) }
                if (draft.brightness >= 0) Slider(draft.brightness.toFloat(),
                    { draft = draft.copy(brightness = it.toInt()) }, valueRange = 5f..100f)
                Toggle("Marcar al llegar al final", draft.auto) { draft = draft.copy(auto = it) }
                if (draft.auto) {
                    Text("Permanencia mínima · ${draft.seconds} s")
                    Slider(draft.seconds.toFloat(), { draft = draft.copy(seconds = it.toInt()) }, valueRange = 10f..300f)
                }
                Button({ saveOptions { draft.copy(cycle = it.cycle, daily = it.daily) }; close() }) { Text("Aplicar") }
            }
        }
    }
}

@Composable private fun ReadingWindow(o: ReaderOptions) {
    val window = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(o.awake, o.brightness) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val wasOn = (window.attributes.flags and flag) != 0
        val old = window.attributes.screenBrightness
        if (o.awake) window.addFlags(flag)
        if (o.brightness >= 0) window.attributes = window.attributes.apply { screenBrightness = o.brightness/100f }
        onDispose {
            if (!wasOn) window.clearFlags(flag)
            window.attributes = window.attributes.apply { screenBrightness = old }
        }
    }
}

@Composable fun ChapterReader(s: Settings, k: Int, target: Int, open: OpenChapter, back: () -> Unit, books: () -> Unit) {
    val o = s.reader
    ReadingWindow(o)
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lines by produceState(emptyList<BibleVerse>(), k) { value = scripture.verses(RV,k/1000,k%1000,1,999) }
    val marks by remember(k) { scripture.highlights().map { rows -> rows.filter { it.bookId*1000+it.chapter == k } }
        .distinctUntilChanged() }.collectAsState(emptyList())
    val notes by remember(k) { scripture.notes().map { rows -> rows.filter { it.bookId*1000+it.chapter == k } }
        .distinctUntilChanged() }.collectAsState(emptyList())
    val pins by remember(k) { scripture.bookmarks().map { rows -> rows.filter { it.bookId*1000+it.chapter == k } }
        .distinctUntilChanged() }.collectAsState(emptyList())
    val read by remember(o.cycle) { scripture.progress().map { rows ->
        rows.any { it.key == k && it.cycle == o.cycle && it.translationId == RV }
    } }.collectAsState(false)
    var selection by remember { mutableStateOf<Passage?>(null) }
    var settings by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var recorded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val groupSize = if (o.continuous) 6 else 1
    val groups = remember(lines, groupSize) { lines.chunked(groupSize) }
    var restored by rememberSaveable(k) { mutableStateOf(false) }
    LaunchedEffect(lines, groupSize) {
        if (lines.isEmpty()) return@LaunchedEffect
        val jump = target > 0 && !restored
        val index = if (jump) target-1 else App.prefs.getInt("position", 0)
        val offset = if (jump) 0 else App.prefs.getInt("offset", 0)
        list.scrollToItem(index.coerceIn(0, lines.lastIndex)/groupSize, offset)
        restored = true
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (row, pixels) ->
            App.prefs.edit().putInt("chapter", k).putInt("position", minOf(row*groupSize,lines.lastIndex))
                .putInt("offset", pixels).apply()
        }
    }
    DisposableEffect(k) { onDispose { App.scope.launch { updateBibleWidgets() } } }
    fun mark() {
        recorded = true
        saving = true
        App.scope.launch {
            val message = recordReading(k,o.cycle,seconds/60)
            withContext(Dispatchers.Main) { saving = false; ctx.toast(message) }
        }
    }
    LaunchedEffect(lines, o.auto, o.seconds, o.cycle) {
        if (lines.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(1000)
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || settings) continue
            seconds++
            if (o.auto && !recorded && seconds >= o.seconds && !list.canScrollForward &&
                list.layoutInfo.totalItemsCount > 0) mark()
        }
    }
    fun move(delta: Int) { Canon.move(k, delta)?.let { open(it, 1) } }
    if (settings) Comfort(o) { settings = false }
    Column(Modifier.fillMaxSize()) {
        Strip {
            TextButton(back) { Text("‹ Volver") }
            FilledTonalButton(books) { Text(Canon.label(k) + " ▾") }
            TextButton({ settings = true }) { Text("Aa · Ajustes") }
        }
        selection?.let { p ->
            SelectionBar(p, lines, notes, pins, s) { selection = null }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().background(paper[o.theme]).pointerInput(k) {
            var distance = 0f
            detectHorizontalDragGestures(onDragStart = { distance = 0f }, onDragEnd = {
                if (abs(distance) > 70.dp.toPx()) move(if (distance < 0) 1 else -1)
            }) { _, dx -> distance += dx }
        }, state = list, contentPadding = PaddingValues(o.margin.dp)) {
            items(groups, key = { it.first().verse }) { rows ->
                val range = rows.first().verse..rows.last().verse
                val spans = marks.filter { it.verseStart <= range.last && it.verseEnd >= range.first }
                val labels = notes.filter { it.verseStart in range }.map { it.verseStart }
                val flags = pins.filter { it.verseStart in range }.map { it.verseStart }
                val selected = selection?.takeIf { it.start <= range.last && it.end >= range.first }
                val body = remember(rows, spans, labels, flags, selected, o) {
                    buildAnnotatedString {
                        for (v in rows) {
                            val n = v.verse
                            val color = spans.find { n in it.verseStart..it.verseEnd }?.color
                            val bg = if (selected != null && n in selected.start..selected.end) Color(0x605C93EE)
                                else if (color != null) palette[color].copy(alpha = .32f) else Color.Transparent
                            pushStringAnnotation("v", n.toString())
                            withStyle(SpanStyle(background = bg, textDecoration = if (color == null) null else TextDecoration.Underline)) {
                                withStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = (o.size*.65f).sp)) {
                                    append("$n "); if (n in labels) append("✎ "); if (n in flags) append("◆ ")
                                }
                                append(v.text)
                            }
                            pop()
                            append(" ")
                        }
                    }
                }
                VerseParagraph(body, o) { n ->
                    val old = selection
                    selection = if (old == null || old.start != old.end) Passage(k,n,n)
                        else Passage(k,minOf(old.start,n),maxOf(old.start,n))
                }
            }
            item {
                Button({ mark() }, enabled = !saving) { Text(if (read) "Registrar relectura" else "Marcar como leído") }
                if (read) TextButton({
                    recorded = true
                    App.scope.launch {
                        scripture.unmark(RV,o.cycle,k/1000,k%1000)
                        updateBibleWidgets()
                    }
                }) { Text("Desmarcar", color = ink[o.theme]) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ move(-1) }, enabled = k != Canon.keys.first()) { Text("‹ Anterior") }
            TextButton({ move(1) }, enabled = k != Canon.keys.last()) { Text("Siguiente ›") }
        }
    }
}

@Suppress("DEPRECATION")
@Composable private fun VerseParagraph(body: AnnotatedString, o: ReaderOptions, tap: (Int) -> Unit) {
    ClickableText(body, Modifier.fillMaxWidth().padding(vertical = if (o.continuous) 0.dp else 6.dp)
        .semantics {
            customActions = body.getStringAnnotations("v",0,body.length).map { part ->
                CustomAccessibilityAction("Seleccionar versículo ${part.item}") { tap(part.item.toInt()); true }
            }
        },
        style = TextStyle(color = ink[o.theme], fontSize = o.size.sp, fontFamily = readingFont,
            lineHeight = (o.size*o.spacing/10f).sp, textAlign = alignments[o.alignment])) { offset ->
        body.getStringAnnotations("v", offset, offset).firstOrNull()?.let { tap(it.item.toInt()) }
    }
}

@Composable private fun SelectionBar(p: Passage, rows: List<BibleVerse>, notes: List<Note>,
                                     pins: List<Bookmark>, s: Settings, close: () -> Unit) {
    val ctx = LocalContext.current
    val text = rows.filter { it.verse in p.start..p.end }.joinToString(" ") { it.text }
    val q = p.quote(true).copy(text = text)
    val note = notes.find { it.verseStart == p.start }
    val pin = pins.find { it.verseStart == p.start }
    var selectingWidget by remember(p) { mutableStateOf(false) }
    var writing by remember(p) { mutableStateOf(false) }
    var draft by remember(p, note) { mutableStateOf(note?.text.orEmpty()) }
    fun act(message: String, action: suspend () -> Unit) {
        App.scope.launch { action(); withContext(Dispatchers.Main) { ctx.toast(message) } }
        close()
    }
    if (selectingWidget) AlertDialog(onDismissRequest = { selectingWidget = false },
        title = { Text("Elige un widget") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val ids = remember { quoteWidgets() }
                ids.forEach { id ->
                    val design = widgetDesign(id,s.design)
                    TextButton({ act("Pasaje fijado") {
                        p.saveReading()
                        configure(id,design.copy(fixed = q.id))
                        renderWidget(id,false)
                    } }) { Text("${design.template} · #$id") }
                }
                TextButton({ act("Añade un widget Despertar desde el lanzador") {
                    p.saveReading()
                    App.update { it.copy(design = it.design.copy(fixed = q.id)) }
                } }) { Text("Usar en nuevos widgets") }
            }
        }, confirmButton = { TextButton({ selectingWidget = false }) { Text("Cancelar") } })
    if (writing) AlertDialog(onDismissRequest = { writing = false },
        title = { Text(note?.let { "Nota · ${it.verseStart}–${it.verseEnd}" } ?: p.label) },
        text = { Field("Tu nota", draft, 4) { draft = it.take(12000) } },
        confirmButton = { TextButton({
            act("Nota guardada") {
                val now = System.currentTimeMillis()
                scripture.put(note?.copy(text = draft, updatedAt = now) ?:
                    Note(uuid(), p.key/1000,p.key%1000,p.start,p.end,draft,now,now))
            }
        }, enabled = draft.isNotBlank()) { Text("Guardar") } },
        dismissButton = { if (note != null) TextButton({ act("Nota eliminada") { scripture.deleteNote(note.id) } }) { Text("Eliminar") } })
    Strip {
        TextButton(close) { Text("×  ${p.label}") }
        Text("Toca otro versículo para ampliar")
    }
    ColorStrip { color -> act(if (color == null) "Subrayado quitado" else "Subrayado guardado") { paint(p,color) } }
    Strip {
        TextButton({ writing = true }) { Text(if (note == null) "Nota" else "Ver nota") }
        TextButton({ act("Marcador actualizado") {
            if (pin != null) scripture.unpin(pin.id)
            else scripture.put(Bookmark(uuid(),p.key/1000,p.key%1000,p.start,p.end))
        } }) { Text(if (pin == null) "Marcador" else "Quitar marcador") }
        TextButton({ checkNotNull(ctx.getSystemService(ClipboardManager::class.java))
            .setPrimaryClip(ClipData.newPlainText(p.label, "$text\n${p.label}")) }) { Text("Copiar") }
        ImageActions(q, s.design)
        TextButton({ act("Añadido a tus frases") { p.saveReading() } }) { Text("Añadir a mis frases") }
        TextButton({ act("En Memorizar") { val saved = p.saveReading(); if (!saved.memorize) App.memorize(saved) } }) { Text("Memorizar") }
        TextButton({ selectingWidget = true }) { Text("Usar en un widget") }
        TextButton({
            TimePickerDialog(ctx, { _, h, m ->
                val time = 60*h + m
                act("Regla diaria guardada · ${clock(time)}") {
                    p.saveReading()
                    App.update { it.copy(rules = it.rules + Rule(start = time,end = time,fixed = q.id)) }
                    reschedule()
                }
            },8,0,true).show()
        }, enabled = s.rules.size < 50) { Text("Notificar a diario") }
    }
}

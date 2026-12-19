package com.despertar.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import com.despertar.app.AppContainer as App
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

fun dateText(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", Locale("es")))

@Composable fun Respond(id: String, confront: Boolean, done: () -> Unit) {
    var picked by rememberSaveable { mutableStateOf(id) }
    val scope = rememberCoroutineScope()
    var answer by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (confront && picked.isBlank()) picked = App.pick(kind = Kind.QUESTION)?.id.orEmpty()
    }
    val q = watchQuote(picked)
    Page {
        Text(if (confront) "FRENTE AL ESPEJO" else "TU REFLEXIÓN", letterSpacing = 2.sp, color = MaterialTheme.colorScheme.primary)
        if (confront && answer.isBlank()) ReferenceInput("Reflexionar") { passage ->
            scope.launch { picked = passage.saveReading().id }
        }
        Text(q?.text ?: "¿Qué necesitas reconocer hoy?", fontSize = 29.sp, lineHeight = 39.sp, fontFamily = readingFont)
        if (q != null) Text(q.credit)
        Field("Escribe con honestidad…", answer, 5) { answer = it.take(20000) }
        Button({
            busy = true
            scope.launch {
                App.dao.save(Reflection(quoteId = q?.id, text = answer.trim(),
                    snapshot = if (q == null) "¿Qué necesitas reconocer hoy?" else if (q.translationId != null) q.credit else (q.text + "\n" + q.credit).trim()))
                answer = ""
                busy = false
                done()
            }
        }, enabled = !busy && answer.isNotBlank()) { Text("Guardar en Diario") }
        if (confront) TextButton({ scope.launch { picked = App.pick(kind = Kind.QUESTION)?.id.orEmpty() } },
            enabled = answer.isBlank()) { Text("Otra pregunta") }
    }
}

@Composable fun Journal(open: (String, String) -> Unit) {
    val list by remember { App.dao.journal() }.collectAsState(emptyList())
    var search by rememberSaveable { mutableStateOf("") }
    val results = remember(list, search) { list.filter {
        fold(it.text + " " + it.snapshot + " " + dateText(it.createdAt)).contains(fold(search))
    } }
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Heading("Diario")
            Field("Buscar por fecha, texto o frase", search) { search = it }
            Export("Exportar diario", "Diario.json") { codec.encodeToString(JournalFile(1, list)) }
            if (results.isEmpty()) Text("No hay respuestas aquí todavía.")
        }
        items(results, key = { it.id }) { note ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(dateText(note.createdAt), color = MaterialTheme.colorScheme.primary)
                    Text(note.snapshot, fontFamily = readingFont, fontSize = 20.sp, lineHeight = 27.sp)
                    Text(note.text)
                    note.quoteId?.let { TextButton({ open(it, "Lectura") }) { Text("Ver lectura") } }
                }
            }
        }
    }
}

@Composable fun Study() {
    val cards by remember { App.dao.cards() }.collectAsState(emptyList())
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30000); now = System.currentTimeMillis() } }
    val card = cards.firstOrNull()
    val q = watchQuote(card?.quoteId.orEmpty())
    var reveal by remember(card) { mutableStateOf(false) }
    Page {
        Heading("Memorizar")
        ReferenceInput("Memorizar") { p ->
            App.scope.launch { val saved = p.saveReading(); if (!saved.memorize) App.memorize(saved) }
        }
        when {
            card == null -> Text("Pulsa Memorizar en un versículo de la Biblioteca para empezar.")
            card.nextReviewAt > now -> Text("Has terminado. Próximo repaso · " + dateText(card.nextReviewAt))
            q != null && q.id == card.quoteId -> {
                Text("Caja ${card.box} de 5 · ${cards.count { it.nextReviewAt <= now }} pendientes")
                Heading(q.reference ?: q.text.take(20) + "…")
                if (!reveal) Button({ reveal = true }) { Text("Revelar") }
                else {
                    Text(q.text, fontFamily = readingFont, fontSize = 24.sp, lineHeight = 32.sp)
                    Strip {
                        listOf(false, true).forEach { known ->
                            Button({ App.scope.launch { App.dao.save(review(card, known, System.currentTimeMillis())) } }) {
                                Text(if (known) "Lo sabía" else "Repasar")
                            }
                        }
                    }
                }
                TextButton({ App.scope.launch { App.memorize(q) } }) { Text("Quitar tarjeta") }
            }
        }
    }
}

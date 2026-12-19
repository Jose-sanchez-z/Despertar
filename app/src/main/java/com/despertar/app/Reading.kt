package com.despertar.app

import android.content.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.room.withTransaction
import com.despertar.app.AppContainer as App
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map

@Composable fun watchQuote(id: String): Quote? = remember(id) { App.dao.watch(id).map { it?.resolved() } }.collectAsState(null).value

@Composable fun Today(s: Settings, focus: String, set: (String) -> Unit, open: (String, String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var day by remember { mutableStateOf(LocalDate.now()) }
    var today by remember { mutableStateOf("") }
    LaunchedEffect(focus,s.reader.daily) {
        while (true) {
            day = LocalDate.now()
            if (focus.isBlank()) today = App.today()
            kotlinx.coroutines.delay(60000)
        }
    }
    val q = watchQuote(focus.ifBlank { today })
    Page {
        Text(day.format(DateTimeFormatter.ofPattern("EEEE · d 'de' MMMM", Locale("es"))).uppercase(),
            color = MaterialTheme.colorScheme.primary, letterSpacing = 1.6.sp)
        if (s.purpose.isNotBlank()) Text(s.purpose, style = MaterialTheme.typography.titleMedium)
        if (q != null && !q.hidden) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Text("“  " + q.categories.joinToString("  ·  ") { it.title.uppercase() },
                        color = MaterialTheme.colorScheme.primary, letterSpacing = 2.sp)
                    val size = if (q.text.length > 150) 23 else 31
                    Text(q.text, fontFamily = readingFont, fontSize = size.sp, lineHeight = (size * 1.34).sp)
                    if (q.credit.isNotBlank()) Text("—  " + q.credit)
                    Strip {
                        IconButton({ App.scope.launch { App.dao.star(q.id) } }) {
                            Icon(if (q.favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                                if (q.favorite) "Quitar favorito" else "Favorito", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton({
                            checkNotNull(context.getSystemService(ClipboardManager::class.java)).setPrimaryClip(
                                ClipData.newPlainText("Despertar", (q.text + "\n" + q.credit).trim()))
                        }) { Icon(Icons.Outlined.ContentCopy, "Copiar") }
                        ImageActions(q, s.design)
                    }
                }
            }
            Button({ open(q.id, "Responder") }, Modifier.fillMaxWidth()) { Text("Responder") }
            if (q.kind == Kind.VERSE) OutlinedButton({ App.scope.launch { App.memorize(q) } }) {
                Text(if (q.memorize) "Quitar de Memorizar" else "Memorizar")
            }
        } else Text("Selecciona otra lectura.")
        OutlinedButton({ scope.launch { today = App.today(true); set("") } }, Modifier.fillMaxWidth()) { Text("Otra frase") }
        memento(s)?.let { ElevatedCard(Modifier.fillMaxWidth()) { Text(it, Modifier.padding(20.dp)) } }
    }
}

@Composable fun LibraryPage(bible: Boolean, open: (String, String) -> Unit) {
    var term by rememberSaveable { mutableStateOf("") }
    var cat by rememberSaveable { mutableStateOf<Category?>(null) }
    var kind by rememberSaveable { mutableStateOf(if (bible) Kind.VERSE else null) }
    var fav by rememberSaveable { mutableStateOf(false) }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Quote?>(null) }
    var cap by remember(term, cat, kind, fav, hidden) { mutableIntStateOf(50) }
    val rows by remember(term, cat, kind, fav, hidden, cap) {
        val ref = parseReference(term)
        App.dao.browse(if (ref == null) fold(term.trim()) else "", ref?.prefix.orEmpty(),
            ref?.from ?: 1, ref?.to ?: 999, cat?.name.orEmpty(), kind?.name.orEmpty(), fav, hidden, cap).map { list -> list.map { it.resolved() } }
    }.collectAsState(emptyList())
    edit?.let { Editor(it) { edit = null } }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Heading(if (bible) "Reina-Valera 1909" else "Biblioteca")
            Field(if (bible) "Juan 3:16, Salmos 23 o palabra" else "Texto, autor o referencia", term) { term = it }
            if (!bible) {
                KindPicker(kind) { kind = it }
                CategoryPicker(listOfNotNull(cat)) { cat = if (cat == it) null else it }
                Strip {
                    FilterChip(fav, { fav = !fav }, { Text("Favoritos") })
                    FilterChip(hidden, { hidden = !hidden }, { Text("Ocultas") })
                    Button({ edit = Quote(text = "") }) { Text("+ Añadir") }
                }
            }
        }
        if (rows.isEmpty()) item { Text("Sin coincidencias") }
        items(rows, key = { it.id }) { q ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(q.text, Modifier.fillMaxWidth().clickable(enabled = !hidden) { open(q.id, "Lectura") },
                        fontFamily = readingFont, fontSize = 19.sp, lineHeight = 27.sp)
                    if (q.credit.isNotBlank()) Text(q.credit, color = MaterialTheme.colorScheme.primary)
                    Strip {
                        IconButton({ App.scope.launch { App.dao.star(q.id) } }) {
                            Icon(if (q.favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, "Alternar favorito")
                        }
                        if (q.kind == Kind.VERSE) TextButton({ App.scope.launch { App.memorize(q) } }) {
                            Text(if (q.memorize) "Quitar tarjeta" else "Memorizar")
                        }
                        if (q.source == Source.USER) TextButton({ edit = q }) { Text("Editar") }
                        else TextButton({ App.scope.launch { App.dao.hide(q.id, !hidden) } }) {
                            Text(if (hidden) "Mostrar" else "Ocultar")
                        }
                    }
                }
            }
        }
        if (rows.size == cap) item { Button({ cap += 50 }) { Text("Ver más") } }
    }
}

@Composable private fun Editor(q: Quote, close: () -> Unit) {
    var body by remember { mutableStateOf(q.text) }
    var author by remember { mutableStateOf(q.author.orEmpty()) }
    var ref by remember { mutableStateOf(q.reference.orEmpty()) }
    var kind by remember { mutableStateOf(q.kind) }
    var cats by remember { mutableStateOf(q.categories) }
    var deleting by remember { mutableStateOf(false) }
    Dialog(close) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Heading("Tu lectura")
                Field("Texto", body, 3) { body = it.take(4000) }
                Field("Autor", author) { author = it.take(120) }
                Field("Referencia", ref) { ref = it.take(120) }
                KindPicker(kind, false) { kind = it!! }
                CategoryPicker(cats) { cats = if (it in cats) cats - it else cats + it }
                Button({
                    App.scope.launch {
                        App.db.withTransaction {
                            if (kind != Kind.VERSE) App.dao.removeCard(q.id)
                            App.dao.save(q.withEdits(body.trim(), ref.ifBlank { null }, author.ifBlank { null }, kind, cats))
                        }
                    }
                    close()
                }, enabled = body.isNotBlank() && cats.isNotEmpty()) { Text("Guardar") }
                if (q.text.isNotEmpty()) TextButton({
                    if (!deleting) deleting = true else {
                        App.scope.launch { App.db.withTransaction {
                            App.dao.detach(q.id); App.dao.removeCard(q.id); App.dao.delete(q.id)
                        }
                            releaseFixed(q.id)
                        }
                        close()
                    }
                }) { Text(if (deleting) "Confirmar eliminación" else "Eliminar") }
                TextButton(close) { Text("Cancelar") }
            }
        }
    }
}

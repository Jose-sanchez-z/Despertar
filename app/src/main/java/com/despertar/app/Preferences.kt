package com.despertar.app

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.room.withTransaction
import com.despertar.app.AppContainer as App
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*

private const val LIMIT = 32 * 1024 * 1024

@Composable fun Export(label: String, file: String, data: suspend () -> String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = data().toByteArray()
                    require(bytes.size <= LIMIT)
                    checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                }
            }.onSuccess { ctx.toast("Archivo guardado") }.onFailure { ctx.toast("No se pudo exportar. Límite de 32 MiB.") }
        }
    }
    OutlinedButton({ launcher.launch(file) }) { Text(label) }
}

private fun Context.readJson(uri: Uri): String {
    require(uri.scheme == "content")
    return checkNotNull(contentResolver.openInputStream(uri)).use { stream ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            require(out.size() + n <= LIMIT)
            out.write(buf, 0, n)
        }
        out.toByteArray().decodeToString(throwOnInvalidSequence = true)
    }
}

@Composable private fun Import(verses: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var backup by remember { mutableStateOf<Backup?>(null) }
    var pack by remember { mutableStateOf<List<Quote>?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun clear() { backup = null; pack = null }
    val launcher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            runCatching {
                val raw = withContext(Dispatchers.IO) { ctx.readJson(uri) }
                if (verses) pack = withContext(Dispatchers.Default) { decodeVerses(raw) }
                else backup = withContext(Dispatchers.IO) { decodeBackup(raw).also { verifyLinks(it) } }
            }.onFailure { ctx.toast("JSON no válido, incompatible o mayor de 32 MiB.") }
            busy = false
        }
    }
    OutlinedButton({ launcher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, enabled = !busy) {
        Text(if (verses) "Importar versículos" else "Restaurar respaldo")
    }
    if (backup != null || pack != null) AlertDialog(onDismissRequest = { clear() },
        title = { Text(if (verses) "Añadir versículos" else "¿Reemplazar tus datos?") },
        text = { Text(if (verses) "Se añadirán hasta ${pack?.size} versículos propios sin sobrescribir los ya importados."
            else "Se sustituirán tus frases, diario, ajustes, marcas, ciclos, sesiones y planes. El respaldo incluye ${backup?.notes?.size} respuestas.") },
        confirmButton = { TextButton({
            val b = backup
            val rows = pack
            clear()
            busy = true
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        if (b != null) restore(b)
                        else App.db.withTransaction { checkNotNull(rows).chunked(300).forEach { App.dao.seed(it.map { row -> row.linked() }) } }
                    }
                }.onSuccess { ctx.toast("Importación completada") }.onFailure { ctx.toast("No se completó la importación") }
                busy = false
            }
        }) { Text(if (verses) "Añadir" else "Reemplazar") } },
        dismissButton = { TextButton({ clear() }) { Text("Cancelar") } })
}

@Composable fun Preferences(s: Settings, go: (String) -> Unit) {
    val ctx = LocalContext.current
    var purpose by remember(s.purpose) { mutableStateOf(s.purpose) }
    var birth by remember(s.birth) { mutableStateOf(s.birth) }
    var goal by remember(s.goal) { mutableStateOf(s.goal) }
    var deadline by remember(s.deadline) { mutableStateOf(s.deadline) }
    Page {
        Heading("Ajustes")
        Toggle("Tema claro", s.light) { light -> App.scope.launch { App.update { it.copy(light = light) } } }
        Field("Propósito principal", purpose, 2) { purpose = it.take(500) }
        Field("Nacimiento · AAAA-MM-DD", birth) { birth = it.take(10) }
        Field("Meta", goal) { goal = it.take(120) }
        Field("Fecha de la meta · AAAA-MM-DD", deadline) { deadline = it.take(10) }
        val change: (Settings) -> Settings = { it.copy(purpose = purpose.trim(), birth = birth,
            goal = goal.trim(), deadline = deadline) }
        val valid = change(s).valid()
        if (!valid) Text("Revisa las fechas. La meta necesita título y fecha. El nacimiento no puede ser futuro.")
        Button({
            App.scope.launch {
                App.update(change)
                withContext(Dispatchers.Main) { ctx.toast("Guardado") }
                allWidgets().forEach { renderWidget(it, false) }
            }
        }, enabled = valid) { Text("Guardar datos personales") }
        TextButton({ go("Widgets") }) { Text("Plantilla para imágenes y widgets") }
        TextButton({ go("Que no me falle en Xiaomi") }) { Text("Permisos y ayuda para Xiaomi") }
        Heading("Tus datos")
        Text("El JSON contiene datos personales sin cifrar. Guárdalo en un lugar privado. Límite de 32 MiB.")
        Export("Crear respaldo", "Despertar.json") { exportBackup() }
        Import(false)
        Import(true)
        Text("Reina-Valera 1909 · 66 libros · 31.084 textos. Digitalización distribuida por Scrollmapper (MIT). Algunas referencias carecen de texto en la fuente.")
    }
}

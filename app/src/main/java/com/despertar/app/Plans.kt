package com.despertar.app

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.despertar.app.AppContainer as App
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable fun Plans(open: OpenChapter) {
    val state by remember { scheduleFlow() }.collectAsState(null)
    val active = state
    val today = localDay()
    val ctx = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    if (creating || active == null) {
        CreatePlan(today, active != null) { creating = false }
        return
    }
    val plan = active.plan
    val pending = active.rows.filter { day -> day.passages.any { it !in active.done } }
    val overdue = pending.count { it.date < today.toString() }
    val ahead = active.rows.count { day -> day.date > today.toString() && day.passages.all { it in active.done } }
    val now = active.pending(today.toString())
    val reminder = plan.reminder
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Heading(plan.name)
            Text("${active.done.size} capítulos hechos · ${pending.size} días pendientes")
            Text("$overdue días de atraso · $ahead de adelanto")
            if (now.isNotEmpty()) {
                Text(now.joinToString(" · ") { Canon.label(it) })
                Button({ open(now.first(),1) }) { Text("Leer lo de hoy") }
            } else Text(when {
                pending.isEmpty() -> "¡Plan completado!"
                active.rows.any { it.date == today.toString() } -> "Lectura de hoy completa"
                else -> "Hoy no hay lectura programada"
            })
            Strip {
                OutlinedButton({ App.scope.launch { savePlan(plan,adjust(plan,active.rows,active.done,today)) } },
                    enabled = pending.isNotEmpty()) { Text("Reajustar") }
                TextButton({ creating = true }) { Text("Nuevo plan") }
            }
            Text("Reajustar reparte lo pendiente desde hoy entre las fechas restantes.")
            TextButton({ TimePickerDialog(ctx, { _, h, m ->
                App.scope.launch { changeReminder(plan,h*60+m) }
            }, (reminder ?: 480)/60, (reminder ?: 480)%60,true).show() }) {
                Text("Recordatorio · " + (reminder?.let { clock(it) } ?: "Elegir hora"))
            }
            if (reminder != null) {
                TextButton({ App.scope.launch { changeReminder(plan,null) } }) { Text("Desactivar") }
                if (!allowed() || !exact()) Text("Revisa los permisos en Más → Que no me falle en Xiaomi.")
                Text("Se respeta el horario de silencio de Notificaciones.")
            }
        }
        items(pending) { day ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(day.date)
                    day.passages.filterNot { it in active.done }.forEach { key ->
                        TextButton({ open(key,1) }) { Text(Canon.label(key)) }
                    }
                }
            }
        }
    }
}

private suspend fun changeReminder(plan: ReadingPlan, time: Int?) {
    scripture.put(plan.copy(reminder = time))
    reschedule()
}

@Composable private fun CreatePlan(today: LocalDate, existing: Boolean, close: () -> Unit) {
    var preset by remember { mutableStateOf(Preset.YEAR) }
    var length by remember { mutableStateOf("30") }
    var books by remember { mutableStateOf(setOf(43)) }
    var days by remember { mutableStateOf((1..7).toSet()) }
    var start by remember { mutableStateOf("") }
    var end by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val custom = preset == Preset.CUSTOM
    val count = if (custom) length.toIntOrNull() ?: 0 else preset.days
    val keys = when {
        !custom -> Canon.keys.filter { it/1000 in preset.books }
        start.isNotBlank() || end.isNotBlank() -> {
            val a = parseReference(start)?.passage()?.key ?: Int.MAX_VALUE
            val b = parseReference(end)?.passage()?.key ?: 0
            Canon.keys.filter { it in a..b }
        }
        else -> Canon.keys.filter { it/1000 in books }
    }
    val scope = rememberCoroutineScope()
    Page {
        Heading("Elegir plan")
        Preset.entries.forEach { opt ->
            FilterChip(opt == preset, { preset = opt }, { Text(opt.title + if (opt == Preset.CUSTOM) "" else " · ${opt.days} días") })
        }
        if (custom) {
            Text("Selecciona libros o indica un rango de capítulos que sustituya la selección.")
            Strip { Canon.books.forEach { b ->
                FilterChip(b.id in books, { books = if (b.id in books) books-b.id else books+b.id }, { Text(b.name) })
            } }
            Field("Desde · Génesis 1",start) { start = it }
            Field("Hasta · Éxodo 2",end) { end = it }
            Field("Días de lectura",length) { length = it.filter(Char::isDigit).take(4) }
            Strip { listOf("Lu","Ma","Mi","Ju","Vi","Sá","Do").forEachIndexed { i, name ->
                val day = i+1
                FilterChip(day in days, { days = if (day in days) days-day else days+day }, { Text(name) })
            } }
        }
        Text("${keys.size} capítulos · elige como máximo un día por capítulo")
        if (existing) Text("El plan actual quedará archivado y se desactivará su recordatorio.")
        Button({
            busy = true
            val plan = ReadingPlan(uuid(),preset.title,if (custom) days.sorted() else (1..7).toList(),null,true)
            scope.launch {
                savePlan(plan,distribute(plan,keys,count,today))
                busy = false
                close()
            }
        },enabled = !busy && count in 1..keys.size && (!custom || days.isNotEmpty())) { Text("Comenzar") }
        if (existing) TextButton(close) { Text("Cancelar") }
    }
}

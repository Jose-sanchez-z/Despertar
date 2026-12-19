package com.despertar.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.despertar.app.AppContainer as App
import kotlinx.coroutines.delay
import java.time.*
import java.time.temporal.TemporalAdjusters

@Composable fun localDay(): LocalDate {
    val today by produceState(LocalDate.now()) {
        while (true) { delay(30000); value = LocalDate.now() }
    }
    return today
}

@Composable private fun Meter(label: String, fraction: Float) {
    Text("$label   ·   %.1f %%".format(fraction*100))
    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
}

@Composable fun Statistics(cycle: Int, open: OpenChapter) {
    val progress by remember { scripture.progress() }.collectAsState(emptyList())
    val sessions by remember { scripture.sessions() }.collectAsState(emptyList())
    var selected by remember(cycle) { mutableIntStateOf(cycle) }
    var confirm by remember { mutableStateOf(false) }
    val keys = remember(progress,selected) { progress.filter { it.cycle == selected && it.translationId == RV }.map { it.key }.toSet() }
    val today = localDay()
    val run = remember(sessions,today) { streak(sessions.map { it.readAt },today) }
    val counts = remember(sessions) { sessions.groupingBy { LocalDate.parse(it.date) }.eachCount() }
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weeks = (11 downTo 0).map { week ->
        (0L..6L).sumOf { counts[monday.minusWeeks(week.toLong()).plusDays(it)] ?: 0 }
    }
    val accent = MaterialTheme.colorScheme.primary
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },title = { Text("¿Nuevo ciclo?") },
        text = { Text("Archivarás el avance actual. Se conservan tus sesiones, planes, marcas y notas.") },
        confirmButton = { TextButton({
            saveOptions { it.copy(cycle = it.cycle+1) }
            confirm = false
        }) { Text("Archivar y comenzar") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
    LazyColumn(contentPadding = PaddingValues(18.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Heading("Tu camino")
            Strip {
                (progress.map { it.cycle } + cycle).distinct().sortedDescending().forEach { n ->
                    FilterChip(n == selected, { selected = n }, { Text("Ciclo $n") })
                }
            }
            Text("${keys.size} de 1.189 capítulos distintos")
            Meter("Biblia",coverage(keys))
            Meter("Antiguo Testamento",coverage(keys,Canon.keys.filter { it < 40000 }))
            Meter("Nuevo Testamento",coverage(keys,Canon.keys.filter { it >= 40000 }))
            OutlinedButton({ confirm = true },enabled = selected == cycle && keys.isNotEmpty()) { Text("Empezar otro ciclo") }
            Heading("Historial")
            Text("${sessions.size} lecturas · Racha de ${run.current} días · Mejor ${run.best}")
            Text("Capítulos por semana · últimas 12")
            Canvas(Modifier.fillMaxWidth().height(88.dp).semantics { contentDescription = weeks.joinToString() }) {
                val width = size.width/12
                weeks.forEachIndexed { i, n ->
                    val h = size.height*n/weeks.max().coerceAtLeast(1)
                    drawRect(accent,Offset(i*width,size.height-h),Size(width*.75f,h))
                }
            }
            Text("Últimos 90 días · hoy abajo a la derecha")
            val heat = (89 downTo 0).map { counts[today.minusDays(it.toLong())] ?: 0 }
            Canvas(Modifier.fillMaxWidth().aspectRatio(2.5f).semantics {
                contentDescription = "${heat.count { it > 0 }} días de lectura en 90 días"
            }) {
                val side = size.width/15
                heat.forEachIndexed { i,n ->
                    drawRoundRect(accent.copy(alpha = if (n == 0) .1f else minOf(1f,.25f+n*.16f)),
                        Offset(i%15*side,i/15*side),Size(side*.84f,side*.84f),CornerRadius(4f))
                }
            }
            Heading("Por libro")
        }
        items(Canon.books) { b ->
            Column(Modifier.fillMaxWidth().clickable { open(b.keys.firstOrNull { it !in keys } ?: b.keys.first(),1) }) {
                Meter(b.name,coverage(keys,b.keys))
            }
        }
        item { Heading("Sesiones") }
        items(sessions, key = { it.id }) { row ->
            Text("${row.date} · ${Canon.label(row.chapterKey)} · ciclo ${row.cycle} · ${row.minutes ?: 0} min")
        }
    }
}

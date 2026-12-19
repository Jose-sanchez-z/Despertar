package com.despertar.app

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.despertar.app.AppContainer as App
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class ConfigureWidget : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setResult(RESULT_CANCELED)
        val key = AppWidgetManager.EXTRA_APPWIDGET_ID
        val id = intent.getIntExtra(key, -1)
        if (AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className != QuoteWidget::class.java.name) {
            finish(); return
        }
        lifecycleScope.launch {
            val s = App.settings.first()
            setContent {
                Theme(s.light) {
                    Surface(Modifier.safeDrawingPadding()) {
                        DesignEditor(s.copy(design = widgetDesign(id, s.design))) {
                            configure(id, it)
                            withContext(Dispatchers.IO) { renderWidget(id, true) }
                            setResult(RESULT_OK, Intent().putExtra(key, id))
                            finish()
                        }
                    }
                }
            }
        }
    }
}

@Composable fun DesignEditor(s: Settings, save: (suspend (Design) -> Unit)? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var d by remember { mutableStateOf(s.design) }
    var busy by remember { mutableStateOf(false) }
    val valid = d.valid()
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val sample by produceState<Quote?>(null, d.feed, d.category, d.fixed, s.purpose) {
        App.ready.await()
        value = if (d.fixed != null) App.dao.find(requireNotNull(d.fixed))?.resolved() else if (d.feed == Feed.PURPOSE) Quote(text = s.purpose.ifBlank { "Escribe tu propósito en Ajustes." })
        else App.dao.sample(d.category?.name.orEmpty(), "", d.feed == Feed.FAVORITES).firstOrNull()?.resolved()
            ?: Quote(text = "Sin lecturas para este filtro.")
    }
    Page {
        Heading(if (save == null) "Diseño por defecto" else "Tu widget")
        if (valid) sample?.let {
            val image = remember(it, d, dark) { QuoteCardRenderer.draw(it, d, 720, 480, dark).asImageBitmap() }
            Image(image, "Vista previa: ${it.text}", Modifier.fillMaxWidth().aspectRatio(1.5f))
        }
        Text("Plantilla · ${d.template}")
        Strip { templates.keys.forEach { FilterChip(it == d.template, { d = d.copy(template = it, system = false) }, { Text(it) }) } }
        Toggle("Usar minimalista según el sistema", d.system) { d = d.copy(system = it) }
        Field("Acento RGB · vacío o 6 dígitos hex", d.accent) { d = d.copy(accent = it.take(6)) }
        if (d.template == "Personalizada" || !Regex("[a-fA-F0-9]{6}").matches(d.background)) Field("Fondo RGB · 6 dígitos hex", d.background) { d = d.copy(background = it.take(6)) }
        if (!valid) Text("Usa colores como FFC277 o 152537.")
        if (d.fixed != null) TextButton({ d = d.copy(fixed = null) }) { Text("Quitar pasaje fijo") }
        Strip { Feed.entries.forEach { FilterChip(it == d.feed, { d = d.copy(feed = it,fixed = null) }, { Text(it.title) }) } }
        if (d.feed != Feed.PURPOSE) {
            Text("Categoría · ${d.category?.title ?: "Todas"}")
            CategoryPicker(listOfNotNull(d.category)) { d = d.copy(category = it.takeUnless { it == d.category }) }
        }
        Text("Cambiar cada ${d.hours} h")
        Slider(d.hours.toFloat(), { d = d.copy(hours = it.toInt()) }, valueRange = 1f..24f, steps = 22)
        Button({
            busy = true
            scope.launch {
                if (save != null) save(d) else {
                    App.update { it.copy(design = d) }
                    ctx.toast("Diseño guardado para imágenes, fondos y nuevos widgets")
                }
                busy = false
            }
        }, enabled = valid && !busy) { Text("Guardar diseño") }
        Text("Añade Despertar desde los widgets de tu pantalla de inicio. Toca el centro para leer o el borde para cambiar.")
    }
}

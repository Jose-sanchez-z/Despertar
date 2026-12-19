package com.despertar.app

import android.Manifest
import android.app.TimePickerDialog
import android.content.*
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.despertar.app.AppContainer as App
import kotlinx.coroutines.launch

private fun Context.trySettings(vararg options: Intent) {
    for (intent in options.toList() + Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) {
        try { startActivity(intent); return } catch (_: Exception) { }
    }
    toast("Abre Ajustes → Aplicaciones → Despertar")
}

@Composable private fun Permissions() {
    val ctx = LocalContext.current
    val pkg = Uri.parse("package:${ctx.packageName}")
    var precise by remember { mutableStateOf(exact()) }
    var enabled by remember { mutableStateOf(allowed()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val listener = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                enabled = allowed()
                if (precise != exact()) App.scope.launch { reschedule() }
                precise = exact()
            }
        }
        lifecycle.addObserver(listener)
        onDispose { lifecycle.removeObserver(listener) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        enabled = allowed()
        if (!enabled) ctx.toast("Puedes activarlas en Ajustes de la app")
    }
    Text(if (enabled) "Notificaciones permitidas" else "Necesitamos tu permiso para mostrar frases y sus acciones, incluso con la app cerrada.")
    if (!enabled && Build.VERSION.SDK_INT >= 33) Button({ permission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
        Text("Permitir notificaciones")
    }
    TextButton({ ctx.trySettings(Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(SystemSettings.EXTRA_APP_PACKAGE, ctx.packageName)) }) { Text("Ajustar canales y permisos") }
    Text(if (precise) "Alarmas exactas permitidas" else "Se usarán alarmas inexactas. Pueden llegar con retraso.")
    if (Build.VERSION.SDK_INT >= 31) OutlinedButton({
        ctx.trySettings(Intent(SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg))
    }) { Text("Permiso de alarmas exactas") }
}

@Composable fun Xiaomi() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Page {
        Heading("Tu Redmi, paso a paso")
        Permissions()
        Text("1 · Batería. Permite la actividad en segundo plano. En Batería de la app elige Sin restricciones. Puede aumentar el consumo.")
        Button({ ctx.trySettings(Intent(SystemSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${ctx.packageName}"))) }) { Text("Revisar batería") }
        Text("2 · En Seguridad o Aplicaciones → Permisos → Inicio automático en segundo plano, activa Despertar.")
        Button({
            fun panel(name: String) = Intent().setClassName("com.miui.securitycenter", name)
            ctx.trySettings(panel("com.miui.permcenter.autostart.AutoStartManagementActivity"),
                panel("com.miui.permcenter.permissions.PermissionsEditorActivity").putExtra("extra_pkgname", ctx.packageName))
        }) { Text("Inicio automático") }
        Text("3 · Abre Recientes, mantén pulsada la tarjeta de Despertar y elige el candado. Algunas versiones lo sitúan en Seguridad → Aumentar velocidad → Bloquear aplicaciones.")
        Text("4 · Prueba el canal y después programa una regla con la pantalla apagada. HyperOS puede limitar la entrega incluso con estos ajustes.")
        Button({ scope.launch { ctx.toast(if (testAlert()) "Notificación enviada" else "Revisa los permisos, canales y filtros") } }) {
            Text("Enviar notificación de prueba")
        }
    }
}

@Composable private fun TimeField(label: String, value: Int, change: (Int) -> Unit) {
    val ctx = LocalContext.current
    OutlinedButton({ TimePickerDialog(ctx, { _, h, m -> change(h*60+m) }, value/60, value%60, true).show() }) {
        Text("$label ${clock(value)}")
    }
}

private fun changeRules(change: (Settings) -> Settings) {
    App.scope.launch { App.update(change); reschedule() }
}

@Composable fun Alerts(s: Settings, go: (String) -> Unit) {
    var editing by remember { mutableStateOf<Rule?>(null) }
    val rule = editing
    if (rule != null) {
        RuleForm(rule, s, { editing = it }) { editing = null }
        return
    }
    Page {
        Heading("Alarmas de frases")
        Permissions()
        TextButton({ go("Que no me falle en Xiaomi") }) { Text("Guía Xiaomi y prueba") }
        Text("Silencio · horas iguales para desactivarlo")
        Strip {
            TimeField("Desde", s.quietFrom) { m -> changeRules { it.copy(quietFrom = m) } }
            TimeField("Hasta", s.quietTo) { m -> changeRules { it.copy(quietTo = m) } }
        }
        Strip {
            OutlinedButton({ changeRules { it.copy(maximum = (it.maximum-1).coerceAtLeast(1)) } }) { Text("−") }
            Text("Máximo diario · ${s.maximum}")
            OutlinedButton({ changeRules { it.copy(maximum = (it.maximum+1).coerceAtMost(30)) } }) { Text("+") }
        }
        Button({ editing = Rule() }, enabled = s.rules.size < 50) { Text("+ Nueva regla") }
        s.rules.forEach { r ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Toggle(clock(r.start) + if (r.start == r.end) "" else " – " + clock(r.end), r.enabled) { v ->
                        changeRules { it.copy(rules = it.rules.map { a -> if (a.id == r.id) a.copy(enabled = v) else a }) }
                    }
                    r.fixed?.let { Text(watchQuote(it)?.reference ?: "Pasaje fijo") }
                    Text(r.days.sorted().joinToString(" ") { days[it-1] } + " · " + (r.kind?.title ?: "Todo"))
                    if (r.enabled && nextAlarm(r, java.time.ZonedDateTime.now(), s.quietFrom, s.quietTo) == null)
                        Text("El silencio cubre todo el horario.")
                    Strip {
                        TextButton({ editing = r }) { Text("Editar") }
                        TextButton({ changeRules { it.copy(rules = it.rules.filterNot { a -> a.id == r.id }) } }) { Text("Eliminar") }
                    }
                }
            }
        }
    }
}
private val days = listOf("Lu", "Ma", "Mi", "Ju", "Vi", "Sá", "Do")

@Composable private fun RuleForm(r: Rule, s: Settings, set: (Rule) -> Unit, close: () -> Unit) {
    Page {
        Heading("Horario")
        Text("Elige horas iguales para una hora fija o distintas para una franja aleatoria. Puede cruzar medianoche.")
        Strip {
            TimeField("Desde", r.start) { set(r.copy(start = it, end = if (r.start == r.end) it else r.end)) }
            TimeField("Hasta", r.end) { set(r.copy(end = it)) }
        }
        Strip {
            days.forEachIndexed { index, name ->
                val i = index+1
                FilterChip(i in r.days, { set(r.copy(days = if (i in r.days) r.days-i else r.days+i)) }, { Text(name) })
            }
        }
        if (r.fixed != null) {
            Text(watchQuote(r.fixed)?.reference ?: "Pasaje fijo")
            TextButton({ set(r.copy(fixed = null)) }) { Text("Cambiar a lectura aleatoria") }
        } else {
        KindPicker(r.kind) { set(r.copy(kind = it)) }
        Text("Sin selección se incluyen todas las categorías")
        CategoryPicker(r.categories) { set(r.copy(categories = if (it in r.categories) r.categories-it else r.categories+it)) }
        }
        if (nextAlarm(r.copy(enabled = true), java.time.ZonedDateTime.now(), s.quietFrom, s.quietTo) == null)
            Text("Revisa los días y las horas de silencio.")
        Button({
            changeRules { it.copy(rules = it.rules.filterNot { a -> a.id == r.id } + r) }
            close()
        }, enabled = r.days.isNotEmpty()) { Text("Guardar regla") }
        TextButton(close) { Text("Cancelar") }
    }
}

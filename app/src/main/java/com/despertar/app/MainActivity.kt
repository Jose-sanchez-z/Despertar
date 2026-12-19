package com.despertar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.*
import kotlinx.coroutines.launch
import com.despertar.app.AppContainer as App

val readingFont = FontFamily(Font(R.font.playfairdisplay))
private val interfaceFont = FontFamily(Font(R.font.inter))

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        setContent {
            val settings by App.settings.collectAsState(null)
            val libraryReady by App.libraryReady.collectAsState()
            val failed by App.loadError.collectAsState()
            var ready by remember { mutableStateOf(App.ready.isCompleted && !failed) }
            LaunchedEffect(Unit) { runCatching { App.ready.await() }.onSuccess { ready = true } }
            Theme(settings?.light == true) {
                Surface(Modifier.fillMaxSize()) {
                    val s = settings
                    if (s != null && libraryReady && !failed) {
                        Root(s, intent.getStringExtra("quote").orEmpty(), intent.getBooleanExtra("reply", false), intent.getIntExtra("bible", -1),ready)
                    } else Box(contentAlignment = Alignment.Center) {
                        if (failed) Text("No se pudo abrir la biblioteca. Comprueba el espacio disponible y reinicia.")
                        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val progress by importProgress.collectAsState()
                            LinearProgressIndicator(progress = { progress })
                            Text("Biblia local · ${(progress*100).toInt()} %")
                            Text("Preparando tu biblioteca…", Modifier.padding(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable fun Theme(light: Boolean, content: @Composable () -> Unit) {
    val colors = if (light) lightColorScheme(primary = Color(0xff804718),
        background = Color(0xfffff9f1), surface = Color(0xfffff9f1),
        surfaceVariant = Color(0xffefe6d9), secondaryContainer = Color(0xffffdeb7),
        onSecondaryContainer = Color(0xff482607))
    else darkColorScheme(primary = Color(0xffffcc92), onPrimary = Color(0xff432708),
        background = Color(0xff10151c), surface = Color(0xff10151c),
        surfaceVariant = Color(0xff212a35), onSurfaceVariant = Color(0xffd3d9df),
        secondaryContainer = Color(0xff51371e), onSecondaryContainer = Color(0xffffdfba))
    val typography = remember {
        val base = Typography()
        Typography(
            bodyLarge = base.bodyLarge.copy(fontFamily = interfaceFont),
            bodyMedium = base.bodyMedium.copy(fontFamily = interfaceFont),
            bodySmall = base.bodySmall.copy(fontFamily = interfaceFont),
            labelLarge = base.labelLarge.copy(fontFamily = interfaceFont),
            labelMedium = base.labelMedium.copy(fontFamily = interfaceFont),
            labelSmall = base.labelSmall.copy(fontFamily = interfaceFont),
            titleLarge = base.titleLarge.copy(fontFamily = readingFont),
            titleMedium = base.titleMedium.copy(fontFamily = interfaceFont)
        )
    }
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}

@Composable fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

@Composable fun Heading(text: String) {
    Text(text, fontFamily = readingFont, fontSize = 30.sp, lineHeight = 38.sp)
}

@Composable fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable fun Field(name: String, value: String, lines: Int = 1, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(name) },
        minLines = lines, singleLine = lines == 1)
}

@Composable fun Toggle(name: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f))
        Switch(checked, change)
    }
}

@Composable fun CategoryPicker(selected: Collection<Category>, change: (Category) -> Unit) {
    Strip { Category.entries.forEach { FilterChip(it in selected, { change(it) }, { Text(it.title) }) } }
}

@Composable fun KindPicker(selected: Kind?, any: Boolean = true, change: (Kind?) -> Unit) {
    Strip {
        if (any) FilterChip(selected == null, { change(null) }, { Text("Todo") })
        Kind.entries.forEach { FilterChip(selected == it, { change(it) }, { Text(it.title) }) }
    }
}

@Composable private fun Root(s: Settings, initial: String, reply: Boolean, bibleTarget: Int, ready: Boolean) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "Hoy"
    val tabs = listOf("Hoy" to Icons.Outlined.WbSunny, "Biblioteca" to Icons.Outlined.LocalLibrary,
        "Biblia" to Icons.Outlined.Book, "Diario" to Icons.Outlined.Edit, "Más" to Icons.Outlined.GridView)
    var focus by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initial) }
    val go: (String) -> Unit = { name -> nav.navigate(name) { launchSingleTop = true } }
    val open: (String, String) -> Unit = { id, name -> focus = id; go(name) }
    val menu = listOf("Buscar versículo", "Confrontación", "Memorizar", "Widgets", "Notificaciones",
        "Ajustes", "Que no me falle en Xiaomi")
    var guide by remember { mutableStateOf(!s.guided) }
    if (guide) AlertDialog(onDismissRequest = {}, title = { Text("Recordatorios en Xiaomi") },
        text = { Text("HyperOS puede detener las alarmas en segundo plano. Revisa los permisos y el inicio automático en la guía.") },
        confirmButton = { TextButton({ guide = false; App.scope.launch { App.update { it.copy(guided = true) } }; go(menu.last()) }) { Text("Ver guía") } },
        dismissButton = { TextButton({ guide = false; App.scope.launch { App.update { it.copy(guided = true) } } }) { Text("Luego") } })
    Scaffold(bottomBar = {
        if (route != "Confrontación") NavigationBar {
            tabs.forEach { (name, image) ->
                NavigationBarItem(route == name, {
                    if (name == "Hoy") focus = ""
                    nav.navigate(name) { popUpTo("Hoy"); launchSingleTop = true }
                }, icon = { Icon(image, name) }, label = { Text(name, maxLines = 1) })
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).imePadding()) {
            if (!ready) {
                val fraction by importProgress.collectAsState()
                Text("Importando Biblia · ${(fraction*100).toInt()} %", Modifier.padding(horizontal = 16.dp))
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            }
            if (tabs.none { it.first == route }) TextButton({ nav.popBackStack() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Volver")
                Text("  $route")
            }
            NavHost(nav, startDestination = "Hoy") {
                composable("Hoy") {
                    if (!ready) Page {
                        Heading("Hoy")
                        Text("Tu Biblia se prepara en segundo plano. Ya puedes consultar tus frases, el diario o los ajustes.")
                        Button({ go("Biblioteca") }) { Text("Explorar biblioteca") }
                    } else Today(s, focus, { focus = it }, open)
                }
                composable("Lectura") { Today(s, focus, { focus = it }, open) }
                composable("Biblioteca") { LibraryPage(false, open) }
                composable("Buscar versículo") { if (ready) BibleHub(s,"Buscar",0) }
                composable("Biblia") { if (ready) BibleHub(s,"Biblia",0) }
                composable("Continuar") { if (ready) BibleHub(s,if (bibleTarget == -2) "Planes" else "Leer",bibleTarget) }
                composable("Más") {
                    Page {
                        Heading("Explorar")
                        menu.forEach { title ->
                            FilledTonalButton({ go(title) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(title) }
                        }
                    }
                }
                composable("Diario") { Journal(open) }
                composable("Responder") { Respond(focus, false) { go("Diario") } }
                composable("Confrontación") { Respond("", true) { go("Diario") } }
                composable("Memorizar") { Study() }
                composable("Widgets") { DesignEditor(s) }
                composable("Notificaciones") { Alerts(s, go) }
                composable("Que no me falle en Xiaomi") { Xiaomi() }
                composable("Ajustes") { Preferences(s, go) }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (nav.previousBackStackEntry == null) {
            if (reply && initial.isNotEmpty()) go("Responder")
            else if (bibleTarget != -1) go("Continuar")
        }
    }
}

package com.despertar.app

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.work.*
import com.despertar.app.AppContainer as App
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString

private const val NEXT = "com.despertar.app.NEXT"
private const val WIDGET = AppWidgetManager.EXTRA_APPWIDGET_ID
private val redraw = Mutex()
private val manager get() = AppWidgetManager.getInstance(App.app)
fun widgetDesign(id: Int, default: Design): Design =
    App.prefs.getString("design$id", null)?.let { codec.decodeFromString<Design>(it) } ?: default

fun configure(id: Int, d: Design) {
    App.prefs.edit().putString("design$id", codec.encodeToString(d)).apply()
    scheduleWidget(id, d.hours)
}

private fun scheduleWidget(id: Int, hours: Int) {
    val job = PeriodicWorkRequestBuilder<RefreshWidget>(hours.toLong(), TimeUnit.HOURS)
        .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
        .setInputData(workDataOf(WIDGET to id)).build()
    WorkManager.getInstance(App.app).enqueueUniquePeriodicWork("widget$id", ExistingPeriodicWorkPolicy.UPDATE, job)
}

class RefreshWidget(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        renderWidget(inputData.getInt(WIDGET, -1), true)
        return Result.success()
    }
}

open class QuoteWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == NEXT) {
            refresh(intArrayOf(intent.getIntExtra(WIDGET, -1)), true)
        } else super.onReceive(context, intent)
    }
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(ids, false)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        refresh(intArrayOf(id), false)
    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { id ->
            WorkManager.getInstance(context).cancelUniqueWork("widget$id")
            App.prefs.edit().remove("design$id").remove("reading$id").apply()
        }
    }
    private fun refresh(ids: IntArray, next: Boolean) {
        val pending = goAsync()
        App.scope.launch {
            try {
                ids.forEach { id ->
                    if (!next) scheduleWidget(id, widgetDesign(id, App.settings.first().design).hours)
                    renderWidget(id, next)
                }
            } finally { pending?.finish() }
        }
    }
}
class TimeWidget : QuoteWidget()
class ContinueWidget : QuoteWidget()
class PlanWidget : QuoteWidget()

fun quoteWidgets() = manager.getAppWidgetIds(ComponentName(App.app,QuoteWidget::class.java)).toList()
suspend fun updateBibleWidgets() {
    for (provider in listOf(ContinueWidget::class.java, PlanWidget::class.java)) {
        for (id in manager.getAppWidgetIds(ComponentName(App.app,provider))) renderWidget(id,false)
    }
}

fun allWidgets() = listOf(QuoteWidget::class.java, TimeWidget::class.java, ContinueWidget::class.java, PlanWidget::class.java).flatMap {
    manager.getAppWidgetIds(ComponentName(App.app, it)).toList()
}

suspend fun renderWidget(id: Int, next: Boolean) = redraw.withLock {
    val component = manager.getAppWidgetInfo(id)?.provider ?: return@withLock
    if (component.packageName != App.app.packageName) return@withLock
    val isTime = component.className == TimeWidget::class.java.name
    val readingWidget = component.className == ContinueWidget::class.java.name
    val planWidget = component.className == PlanWidget::class.java.name
    val special = readingWidget || planWidget
    if (special) App.ready.await()
    val s = App.settings.first()
    val d = if (isTime || special) s.design else widgetDesign(id, s.design)
    val old = App.prefs.getString("reading$id", "").orEmpty()
    var target = -1
    var ring: Float? = null
    val selected = when {
        readingWidget -> {
            target = 0
            val key = lastKey()
            val read = scripture.allReadingProgress().filter { it.cycle == s.reader.cycle && it.translationId == RV }.map { it.key }
            ring = coverage(read,Canon.books[key/1000-1].keys)
            Quote(text = Canon.label(key), reference = "Continuar leyendo")
        }
        planWidget -> {
            val today = java.time.LocalDate.now()
            val state = activeSchedule()
            val left = state?.pending(today.toString()).orEmpty()
            val run = streak(scripture.allReadingSession().map { it.readAt },today)
            target = left.firstOrNull() ?: -2
            val body = when {
                state == null -> "Elige tu plan"
                left.isEmpty() -> "Sin pendientes hoy"
                else -> left.take(6).joinToString(" · ") { Canon.label(it) } + if (left.size > 6) " y más" else ""
            }
            Quote(text = body, reference = "Hoy · Racha de ${run.current} días")
        }
        isTime -> Quote(text = memento(s) ?: "Añade tu fecha de nacimiento o meta en Ajustes.")
        d.fixed != null -> App.dao.find(d.fixed)?.resolved()
        d.feed == Feed.PURPOSE -> Quote(text = s.purpose.ifBlank { "Escribe tu propósito en Ajustes." })
        else -> {
            App.ready.await()
            val cached = if (next) null else App.dao.find(old)?.resolved()?.takeIf {
                !it.hidden && (d.feed != Feed.FAVORITES || it.favorite) &&
                    (d.category == null || d.category in it.categories)
            }
            cached ?: App.pick(setOfNotNull(d.category), favorites = d.feed == Feed.FAVORITES, avoid = old)
        }
    }
    val reading = if (!special && !isTime && (d.fixed != null || d.feed != Feed.PURPOSE)) selected?.id.orEmpty() else ""
    App.prefs.edit().putString("reading$id", reading).apply()
    val q = selected ?: Quote(text = "Sin lecturas para este filtro.")
    val opts = manager.getAppWidgetOptions(id)
    val res = App.app.resources
    val dm = res.displayMetrics
    val land = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val w = opts.getInt(if (land) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110)
    val h = opts.getInt(if (land) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
    val px = w.coerceAtLeast(1) * dm.density
    val py = h.coerceAtLeast(1) * dm.density
    val scale = minOf(1f, sqrt(dm.widthPixels * dm.heightPixels * .55f / (px * py)))
    val image = QuoteCardRenderer.draw(q, if (special && d.template == "Carbón") d.copy(template = "Medianoche") else d, (px*scale).toInt().coerceAtLeast(1),
        (py*scale).toInt().coerceAtLeast(1), App.app.dark())
    ring?.let { fraction ->
        val c = android.graphics.Canvas(image)
        val r = minOf(image.width,image.height)*.059f
        val x = image.width-r*1.5f
        val y = image.height*.096f
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = r*.25f
            color = 0x88555555.toInt()
        }
        c.drawCircle(x,y,r,paint)
        paint.color = 0xff34b897.toInt()
        c.drawArc(x-r,y-r,x+r,y+r,-90f,360f*fraction,false,paint)
    }
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    val open = PendingIntent.getActivity(App.app, id, Intent(App.app, MainActivity::class.java)
        .setAction("read.widget.$id").putExtra("quote", reading).putExtra("bible",target), flags)
    val rotate = PendingIntent.getBroadcast(App.app, id, Intent().setComponent(component)
        .setAction(NEXT).putExtra(WIDGET, id), flags)
    val views = RemoteViews(App.app.packageName, R.layout.widget).apply {
        setImageViewBitmap(R.id.card, image)
        setContentDescription(R.id.open, q.text + " " + q.credit)
        setOnClickPendingIntent(R.id.open, open)
        setOnClickPendingIntent(R.id.card, if (special) open else rotate)
        setOnClickPendingIntent(R.id.next, if (special) open else rotate)
        if (special) {
            setTextViewText(R.id.next,"→")
            setContentDescription(R.id.next,"Abrir lectura")
        }
        setViewVisibility(R.id.next, if (!special && (isTime || d.feed == Feed.PURPOSE || d.fixed != null)) View.GONE else View.VISIBLE)
    }
    try { manager.updateAppWidget(id, views) } finally { image.recycle() }
}

suspend fun releaseFixed(id: String) {
    val previous = App.settings.first()
    App.update { s -> s.copy(design = if (s.design.fixed == id) s.design.copy(fixed = null) else s.design,
        rules = s.rules.filterNot { it.fixed == id }) }
    quoteWidgets().forEach { widget ->
        val d = widgetDesign(widget,previous.design)
        if (d.fixed == id) {
            configure(widget,d.copy(fixed = null))
            renderWidget(widget,true)
        }
    }
    if (previous.rules.any { it.fixed == id }) reschedule()
}

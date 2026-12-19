package com.despertar.app

import android.content.*
import android.graphics.*
import android.text.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.*

object QuoteCardRenderer {
    fun draw(q: Quote, design: Design, width: Int, height: Int, dark: Boolean = true): Bitmap {
        val name = if (design.system) if (dark) "Minimalista oscuro" else "Minimalista claro" else design.template
        var t = templates.getValue(name)
        fun parseHex(hex: String) = Color.parseColor("#$hex")
        if (name == "Personalizada") {
            val bg = parseHex(design.background)
            t = t.copy(top = bg, bottom = bg, ink = if (Color.luminance(bg) > .18f) Color.BLACK else Color.WHITE)
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
        val c = Canvas(bitmap)
        val w = width.toFloat()
        val h = height.toFloat()
        val side = minOf(w, h)
        val m = side * t.margin
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = LinearGradient(0f, 0f, w, h, t.top or Color.BLACK, t.bottom or Color.BLACK, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.color = if (design.accent.isBlank()) t.accent or Color.BLACK else parseHex(design.accent)
        val x = if (t.center) w / 2 else m * 1.6f
        val y = h * .105f
        paint.strokeWidth = (side * .008f).coerceAtLeast(1f)
        when (t.mark) {
            "moon" -> { c.drawCircle(x, y, side * .038f, paint)
                paint.color = t.top or Color.BLACK
                c.drawCircle(x + .016f * side, y - .012f * side, side * .034f, paint) }
            "sun" -> c.drawArc(x-m/2, y-m/2, x+m/2, y+m/2, 180f, 180f, true, paint)
            "diamond" -> { c.save(); c.rotate(45f, x, y); val a = side * .026f
                c.drawRect(x-a, y-a, x+a, y+a, paint); c.restore() }
            "glass" -> { paint.style = Paint.Style.STROKE
                c.drawRoundRect(m/2, m/2, w-m/2, h-m/2, m/2, m/2, paint)
                paint.style = Paint.Style.FILL; paint.color = 0x18ffffff
                c.drawRoundRect(m/2, m/2, w-m/2, h-m/2, m/2, m/2, paint) }
            else -> c.drawLine(x-m/2, y, x+m/2, y, paint)
        }
        val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = AppContainer.app.resources.getFont(if (t.serif) R.font.playfairdisplay else R.font.inter)
            color = t.ink or Color.BLACK
        }
        val inner = (w - 2*m).toInt().coerceAtLeast(1)
        fun layout(body: String, size: Int, lines: Int = Int.MAX_VALUE): StaticLayout {
            text.textSize = size.toFloat()
            return StaticLayout.Builder.obtain(body, 0, body.length, text, inner)
                .setAlignment(if (t.center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false).setLineSpacing(0f, 1.08f).setMaxLines(lines)
                .apply { if (lines < Int.MAX_VALUE) setEllipsize(TextUtils.TruncateAt.END) }.build()
        }
        fun place(l: StaticLayout, top: Float) { c.save(); c.translate(m, top); l.draw(c); c.restore() }
        val credit = q.credit.takeIf { t.credit }.orEmpty()
        val available = h * (if (credit.isEmpty()) .68f else .57f)
        val min = (side * .024f).toInt().coerceAtLeast(1)
        val size = fit(min, (side * .145f).toInt()) { layout(q.text, it).height <= available }
        val full = layout(q.text, size)
        val block = if (full.height <= available) full else layout(q.text, size,
            (available * full.lineCount / full.height).toInt().coerceAtLeast(1))
        place(block, h * .18f + (available - block.height) / 2)
        if (credit.isNotEmpty()) {
            text.typeface = Typeface.create(AppContainer.app.resources.getFont(R.font.inter), Typeface.BOLD)
            val font = fit(min, (side * .055f).toInt()) { layout(credit, it).height <= h * .10f }
            place(layout(credit, font, 2), h * .78f)
        }
        return bitmap
    }
}

@Composable fun ImageActions(q: Quote, design: Design) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            runCatching {
                withContext(Dispatchers.IO) {
                    val metrics = ctx.resources.displayMetrics
                    val bmp = QuoteCardRenderer.draw(q, design, metrics.widthPixels, metrics.heightPixels, ctx.dark())
                    try { checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use {
                        check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it))
                    } } finally { bmp.recycle() }
                }
            }.onSuccess { ctx.toast("Fondo guardado") }.onFailure { ctx.toast("No se pudo guardar el fondo") }
            busy = false
        }
    }
    IconButton({
        scope.launch {
            busy = true
            runCatching {
                val uri = withContext(Dispatchers.IO) {
                    val folder = File(ctx.cacheDir, "cards").apply { mkdirs() }
                    folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000 }?.forEach { it.delete() }
                    val file = File.createTempFile("lectura", ".png", folder)
                    val bmp = QuoteCardRenderer.draw(q, design, 1080, 1350, ctx.dark())
                    try { file.outputStream().use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
                    finally { bmp.recycle() }
                    FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
                }
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "Compartir imagen"))
            }.onFailure { ctx.toast("No se pudo compartir") }
            busy = false
        }
    }, enabled = !busy) { Icon(Icons.Outlined.Share, "Compartir imagen") }
    IconButton({ save.launch("Despertar.png") }, enabled = !busy) { Icon(Icons.Outlined.Wallpaper, "Guardar fondo de pantalla") }
}

fun Context.dark() = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
    android.content.res.Configuration.UI_MODE_NIGHT_YES
fun Context.toast(msg: String) = android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()

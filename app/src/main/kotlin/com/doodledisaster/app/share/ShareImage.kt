package com.doodledisaster.app.share

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.doodledisaster.core.Stroke
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Una fila de la imagen: etiqueta ("Dibujado por Ana") + texto o dibujo. */
data class ShareRow(val label: String, val text: String?, val strokes: List<Stroke>?)

object ShareImage {
    private const val W = 1080
    private const val PAD = 48
    private val INK = Color.parseColor("#1B1B2F")
    private val PAPER = Color.parseColor("#FFF8E7")

    fun render(title: String, rows: List<ShareRow>, footer: String): Bitmap {
        val inner = W - 2 * PAD
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 64f; typeface = Typeface.DEFAULT_BOLD }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 36f; typeface = Typeface.DEFAULT_BOLD; alpha = 190 }
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 52f; typeface = Typeface.DEFAULT_BOLD }
        val footPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 32f; alpha = 160 }

        fun layout(t: String, p: TextPaint, w: Int) =
            StaticLayout.Builder.obtain(t, 0, t.length, p, w).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()

        val titleL = layout(title, titlePaint, inner)
        val labelLs = rows.map { layout(it.label, labelPaint, inner) }
        val textLs = rows.map { r -> r.text?.let { layout(it, textPaint, inner - 64) } }
        val footL = layout(footer, footPaint, inner)

        var h = PAD + titleL.height + 32
        rows.forEachIndexed { i, r ->
            h += labelLs[i].height + 12
            h += if (r.strokes != null) inner else (textLs[i]?.height ?: 0) + 64
            h += 36
        }
        h += footL.height + PAD

        val bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(PAPER)
        var y = PAD.toFloat()
        c.save(); c.translate(PAD.toFloat(), y); titleL.draw(c); c.restore(); y += titleL.height + 32

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 8f; color = INK }
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        rows.forEachIndexed { i, r ->
            c.save(); c.translate(PAD.toFloat(), y); labelLs[i].draw(c); c.restore(); y += labelLs[i].height + 12
            if (r.strokes != null) {
                val box = RectF(PAD.toFloat(), y, (PAD + inner).toFloat(), y + inner)
                c.drawRoundRect(box, 36f, 36f, white)
                c.save(); c.clipRect(box); c.translate(box.left, box.top)
                drawStrokes(c, r.strokes, inner.toFloat()); c.restore()
                c.drawRoundRect(box, 36f, 36f, border)
                y += inner
            } else {
                val tl = textLs[i]
                val boxH = (tl?.height ?: 0) + 64
                val box = RectF(PAD.toFloat(), y, (PAD + inner).toFloat(), y + boxH)
                c.drawRoundRect(box, 36f, 36f, white); c.drawRoundRect(box, 36f, 36f, border)
                if (tl != null) { c.save(); c.translate(box.left + 32, box.top + 32); tl.draw(c); c.restore() }
                y += boxH
            }
            y += 36
        }
        c.save(); c.translate(PAD.toFloat(), y); footL.draw(c); c.restore()
        return bmp
    }

    private fun drawStrokes(c: Canvas, strokes: List<Stroke>, side: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (s in strokes) {
            val p = s.points
            if (p.size < 2) continue
            val color = Color.parseColor(s.color); val w = (s.width * side).coerceAtLeast(1f)
            if (p.size == 2) { dot.color = color; c.drawCircle(p[0] * side, p[1] * side, w / 2f, dot); continue }
            paint.color = color; paint.strokeWidth = w
            val path = Path().apply { moveTo(p[0] * side, p[1] * side); var i = 2; while (i + 1 < p.size) { lineTo(p[i] * side, p[i + 1] * side); i += 2 } }
            c.drawPath(path, paint)
        }
    }

    /** Crea el PNG en cache/share y abre el selector de apps. Devuelve false si falló. */
    suspend fun share(context: Context, chooserTitle: String, title: String, rows: List<ShareRow>, footer: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val dir = File(context.cacheDir, "share").apply { mkdirs() }
                dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3_600_000) it.delete() }
                val file = File(dir, "doodle-disaster-${System.currentTimeMillis()}.png")
                val bmp = render(title, rows, footer)
                file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                withContext(Dispatchers.Main) {
                    context.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                true
            } catch (e: Exception) { false }
        }
}

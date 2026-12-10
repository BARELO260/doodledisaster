package com.doodledisaster.core

enum class Tool { PEN, LINE, ERASER }

/**
 * Estado del lienzo sin dependencias de Android: herramientas, trazos, deshacer y limpiar.
 * Coordenadas normalizadas 0..1 (lienzo cuadrado). La capa Compose solo traduce gestos a begin/move/end.
 */
class DrawingBoard(val palette: List<String> = Palette.CLASSIC.colors) {
    companion object {
        const val MAX_STROKES = 400
        const val MAX_POINTS = 20_000
        const val ERASER_COLOR = "#FFFFFF"
        const val MIN_STEP = 0.003f
        /** Paleta gratuita por defecto (ver [Palette] para las desbloqueables). */
        val PALETTE: List<String> get() = Palette.CLASSIC.colors
    }

    var tool: Tool = Tool.PEN
    var color: String = palette.first()
    /** Grosor del pincel como fracción del lado. */
    var width: Float = 0.012f
        set(v) { field = v.coerceIn(0.004f, 0.06f) }

    private val done = mutableListOf<Stroke>()
    private var cleared: List<Stroke>? = null
    private var pts: MutableList<Float>? = null
    private var activeColor = color
    private var activeWidth = width
    private var activeTool = tool
    private var totalPoints = 0

    val strokes: List<Stroke> get() = done.toList()
    val canUndo: Boolean get() = done.isNotEmpty() || cleared != null
    val isEmpty: Boolean get() = done.isEmpty() && pts == null

    /** Trazo en curso (para pintarlo mientras el dedo está apoyado). */
    fun activeStroke(): Stroke? = pts?.let { strokeOf(it, activeColor, activeWidth, activeTool) }

    /** Todo lo dibujado, incluido el trazo en curso: lo que se envía al confirmar. */
    fun snapshot(): List<Stroke> = done.toList() + listOfNotNull(activeStroke())

    fun begin(x: Float, y: Float): Boolean {
        if (pts != null) end()
        if (done.size >= MAX_STROKES || totalPoints >= MAX_POINTS) return false
        activeTool = tool
        activeColor = if (tool == Tool.ERASER) ERASER_COLOR else color
        activeWidth = if (tool == Tool.ERASER) (width * 2.5f).coerceAtMost(0.2f) else width
        pts = mutableListOf(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        return true
    }

    fun move(x: Float, y: Float) {
        val p = pts ?: return
        val nx = x.coerceIn(0f, 1f); val ny = y.coerceIn(0f, 1f)
        if (activeTool == Tool.LINE) {
            // Una línea recta: siempre dos puntos, inicio fijo y final móvil.
            if (p.size == 2) { p += nx; p += ny } else { p[2] = nx; p[3] = ny }
            return
        }
        if (totalPoints + p.size / 2 >= MAX_POINTS) return
        val dx = nx - p[p.size - 2]; val dy = ny - p[p.size - 1]
        if (dx * dx + dy * dy < MIN_STEP * MIN_STEP) return
        p += nx; p += ny
    }

    fun end() {
        val p = pts ?: return
        pts = null
        val s = strokeOf(p, activeColor, activeWidth, activeTool)
        // Una línea sin arrastrar no se guarda; un toque con pincel/borrador es un punto.
        if (activeTool == Tool.LINE && p.size < 4) return
        done += s
        totalPoints += p.size / 2
        cleared = null
    }

    fun cancel() { pts = null }

    fun undo(): Boolean {
        if (pts != null) { pts = null; return true }
        if (done.isNotEmpty()) {
            val s = done.removeAt(done.size - 1); totalPoints -= s.points.size / 2; return true
        }
        val c = cleared
        if (c != null) { done += c; totalPoints = c.sumOf { it.points.size / 2 }; cleared = null; return true }
        return false
    }

    /** Limpia el lienzo; un deshacer inmediato lo recupera. */
    fun clear() {
        pts = null
        if (done.isNotEmpty()) cleared = done.toList()
        done.clear(); totalPoints = 0
    }

    private fun strokeOf(p: List<Float>, c: String, w: Float, t: Tool) =
        Stroke(c, w, p.toFloatArray().also { if (t != Tool.LINE && it.size == 2) { /* punto: se pinta como círculo */ } })
}

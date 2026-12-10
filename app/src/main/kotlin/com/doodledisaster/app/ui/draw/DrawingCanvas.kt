package com.doodledisaster.app.ui.draw

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.doodledisaster.app.R
import com.doodledisaster.app.ui.components.CartoonChip
import com.doodledisaster.app.ui.theme.DD
import com.doodledisaster.core.DrawingBoard
import com.doodledisaster.core.Palette
import com.doodledisaster.core.Tool
import com.doodledisaster.core.Stroke as DStroke

/** Paleta de pincel elegida en Ajustes (cosmético). La provee AppNav. */
val LocalPalette = androidx.compose.runtime.compositionLocalOf { Palette.CLASSIC }

/** Pinta trazos normalizados sobre un lienzo cuadrado. Lo usan el dibujo, la revelación y el historial. */
fun DrawScope.drawStrokes(strokes: List<DStroke>) {
    val side = size.minDimension
    for (s in strokes) {
        val color = Color(android.graphics.Color.parseColor(s.color))
        val w = (s.width * side).coerceAtLeast(1f)
        val p = s.points
        if (p.size < 2) continue
        if (p.size == 2) { drawCircle(color, radius = w / 2f, center = Offset(p[0] * side, p[1] * side)); continue }
        val path = Path().apply {
            moveTo(p[0] * side, p[1] * side)
            var i = 2
            while (i + 1 < p.size) { lineTo(p[i] * side, p[i + 1] * side); i += 2 }
        }
        drawPath(path, color, style = DrawStroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private val PaperShape = RoundedCornerShape(18.dp)

/** Dibujo de solo lectura (frase a describir, revelación, historial). */
@Composable
fun StrokesView(strokes: List<DStroke>, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().aspectRatio(1f).clip(PaperShape).background(Color.White).border(3.dp, DD.Ink, PaperShape)) {
        drawStrokes(strokes)
    }
}

/** Envuelve DrawingBoard (Kotlin puro) con un contador para que Compose repinte al cambiar. */
@Stable
class DrawingState(palette: List<String> = Palette.CLASSIC.colors) {
    val board = DrawingBoard(palette)
    var version by mutableIntStateOf(0)
        private set
    fun touch() { version++ }
}

@Composable
fun DrawingCanvas(state: DrawingState, modifier: Modifier = Modifier) {
    val v = state.version // suscribe el repintado
    Canvas(
        modifier.fillMaxWidth().aspectRatio(1f).clip(PaperShape).background(Color.White).border(3.dp, DD.Ink, PaperShape)
            .pointerInput(state) {
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!state.board.begin(down.position.x / w, down.position.y / h)) return@awaitEachGesture
                    down.consume(); state.touch()
                    val id = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val ch = event.changes.firstOrNull { it.id == id } ?: break
                        if (!ch.pressed) { ch.consume(); break }
                        state.board.move(ch.position.x / w, ch.position.y / h)
                        ch.consume(); state.touch()
                    }
                    state.board.end(); state.touch()
                }
            },
    ) {
        v.let { }
        drawStrokes(state.board.strokes)
        state.board.activeStroke()?.let { drawStrokes(listOf(it)) }
    }
}

@Composable
fun DrawingToolbar(state: DrawingState, modifier: Modifier = Modifier) {
    val b = state.board
    state.version // repintar al cambiar herramienta/color
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ToolChip("✏️ " + stringResource(R.string.draw_pen), b.tool == Tool.PEN, Modifier.weight(1f)) { b.tool = Tool.PEN; state.touch() }
            ToolChip("📏 " + stringResource(R.string.draw_line), b.tool == Tool.LINE, Modifier.weight(1f)) { b.tool = Tool.LINE; state.touch() }
            ToolChip("🧽 " + stringResource(R.string.draw_eraser), b.tool == Tool.ERASER, Modifier.weight(1f)) { b.tool = Tool.ERASER; state.touch() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CartoonChip("↩ " + stringResource(R.string.draw_undo), false, { b.undo(); state.touch() }, Modifier.weight(1f))
            CartoonChip("🗑 " + stringResource(R.string.draw_clear), false, { b.clear(); state.touch() }, Modifier.weight(1f), color = DD.Pink)
        }
        val colorDesc = stringResource(R.string.draw_color)
        b.palette.chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { hex ->
                    val c = Color(android.graphics.Color.parseColor(hex))
                    val sel = b.color == hex && b.tool != Tool.ERASER
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(c)
                            .border(if (sel) 5.dp else 2.dp, DD.Ink, CircleShape)
                            .clickable(onClickLabel = colorDesc) {
                                b.color = hex; if (b.tool == Tool.ERASER) b.tool = Tool.PEN; state.touch()
                            },
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.draw_size), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 12.dp))
            Slider(
                value = b.width, onValueChange = { b.width = it; state.touch() }, valueRange = 0.004f..0.06f,
                colors = SliderDefaults.colors(thumbColor = DD.Tomato, activeTrackColor = DD.Ink),
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.size((8 + b.width * 400).dp).clip(CircleShape).background(Color(android.graphics.Color.parseColor(b.color))).border(2.dp, DD.Ink, CircleShape))
        }
    }
}

@Composable
private fun ToolChip(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) =
    CartoonChip(text, selected, onClick, modifier, color = DD.Mint)

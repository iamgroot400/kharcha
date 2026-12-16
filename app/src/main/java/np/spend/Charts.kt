package np.spend

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 0 → 1 once when a chart appears (and again when its data changes), for draw-in animations. */
@Composable
private fun reveal(key: Any?): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(key) { a.snapTo(0f); a.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    return a.value
}

/** Readout line above a chart: the tapped bar/point, or the default text. */
@Composable
private fun Readout(text: String) = Text(text, Modifier.fillMaxWidth().padding(bottom = Sp.s),
    style = MaterialTheme.typography.labelMedium, color = Secondary)

/**
 * Vertical bars (daily spending, monthly comparison). Tap a bar to read it.
 * [second] draws a paired series (e.g. income next to spending).
 */
@Composable
fun BarChart(values: List<Long>, labels: List<String>, color: Color, height: Dp = 140.dp,
             second: List<Long>? = null, secondColor: Color = Green, describe: (Int) -> String) {
    var sel by remember(values) { mutableIntStateOf(-1) }
    val t = reveal(values)
    val h = LocalHapticFeedback.current
    val max = (values + (second ?: emptyList())).maxOrNull()?.coerceAtLeast(1) ?: 1
    val track = Fill
    Column {
        Readout(if (sel >= 0) describe(sel) else "Tap a bar to see its amount")
        Canvas(Modifier.fillMaxWidth().height(height).pointerInput(values) {
            detectTapGestures { o ->
                val i = (o.x / (size.width / values.size.coerceAtLeast(1))).toInt().coerceIn(0, values.lastIndex)
                sel = if (sel == i) -1 else i; h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }) {
            if (values.isEmpty()) return@Canvas
            val slot = size.width / values.size
            val pair = second != null
            val bw = (slot * if (pair) 0.34f else 0.56f).coerceAtMost(28.dp.toPx())
            values.forEachIndexed { i, v ->
                val dim = sel >= 0 && sel != i
                fun bar(x: Float, value: Long, c: Color) {
                    val bh = size.height * value / max * t
                    drawRoundRect(track, Offset(x, 0f), Size(bw, size.height), CornerRadius(bw / 2))
                    if (bh > 0) drawRoundRect(if (dim) c.copy(alpha = 0.35f) else c, Offset(x, size.height - bh), Size(bw, bh), CornerRadius(bw / 2))
                }
                val cx = slot * i + slot / 2
                if (pair) { bar(cx - bw - 1.5f, v, color); bar(cx + 1.5f, second!![i], secondColor) } else bar(cx - bw / 2, v, color)
            }
        }
        if (labels.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = Sp.xs)) {
            labels.forEach { Text(it, Modifier.weight(1f).wrapContentWidth(unbounded = true), style = MaterialTheme.typography.labelSmall,
                color = Secondary, textAlign = TextAlign.Center, softWrap = false) }
        }
    }
}

/** Smooth area line (spending over time). Draws left-to-right on appear; tap to read a point. */
@Composable
fun AreaChart(values: List<Long>, color: Color, height: Dp = 160.dp, labels: List<String> = emptyList(), describe: (Int) -> String) {
    var sel by remember(values) { mutableIntStateOf(-1) }
    val t = reveal(values)
    val h = LocalHapticFeedback.current
    val grid = Separator
    val surface = Surface
    Column {
        Readout(if (sel >= 0) describe(sel) else "Tap the chart to see a point")
        Canvas(Modifier.fillMaxWidth().height(height).pointerInput(values) {
            detectTapGestures { o ->
                if (values.size < 2) return@detectTapGestures
                sel = Math.round(o.x / size.width * values.lastIndex).coerceIn(0, values.lastIndex)
                h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }) {
            repeat(4) { k -> val y = size.height * k / 3f; drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f) }
            if (values.size < 2) return@Canvas
            val max = values.max().coerceAtLeast(1)
            val pad = 6.dp.toPx()
            val pts = values.mapIndexed { i, v -> Offset(size.width * i / values.lastIndex, pad + (size.height - 2 * pad) * (1 - v.toFloat() / max)) }
            val line = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) { // smooth curve through each point
                    val a = pts[i - 1]; val b = pts[i]; val mx = (a.x + b.x) / 2
                    cubicTo(mx, a.y, mx, b.y, b.x, b.y)
                }
            }
            val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            clipRect(right = size.width * t) {
                drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0f))))
                drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            }
            if (sel >= 0) {
                val p = pts[sel]
                drawLine(color.copy(alpha = 0.4f), Offset(p.x, 0f), Offset(p.x, size.height), 1.dp.toPx())
                drawCircle(surface, 6.dp.toPx(), p); drawCircle(color, 4.dp.toPx(), p)
            }
        }
        if (labels.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = Sp.xs), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = Secondary) }
        }
    }
}

/** Donut of shares; sweeps in on appear. [center] sits in the hole. */
@Composable
fun Donut(slices: List<Pair<Color, Long>>, size: Dp = 150.dp, thickness: Dp = 22.dp, center: @Composable () -> Unit = {}) {
    val t = reveal(slices)
    val total = slices.sumOf { it.second }.coerceAtLeast(1)
    val track = Fill
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val st = thickness.toPx()
            val box = Size(this.size.width - st, this.size.height - st)
            val tl = Offset(st / 2, st / 2)
            drawArc(track, 0f, 360f, false, tl, box, style = Stroke(st))
            var start = -90f
            slices.forEach { (c, v) ->
                val sweep = 360f * v / total * t
                if (sweep > 0) drawArc(c, start, (sweep - 1.5f).coerceAtLeast(0.5f), false, tl, box, style = Stroke(st))
                start += sweep
            }
        }
        center()
    }
}

/** Progress ring (budget used). */
@Composable
fun Ring(fraction: Float, color: Color, size: Dp = 84.dp, thickness: Dp = 9.dp, center: @Composable () -> Unit = {}) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(fraction) { a.animateTo(fraction.coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing)) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val st = thickness.toPx()
            val box = Size(this.size.width - st, this.size.height - st)
            val tl = Offset(st / 2, st / 2)
            drawArc(color.copy(alpha = 0.15f), 0f, 360f, false, tl, box, style = Stroke(st))
            drawArc(color, -90f, 360f * a.value, false, tl, box, style = Stroke(st, cap = StrokeCap.Round))
        }
        center()
    }
}

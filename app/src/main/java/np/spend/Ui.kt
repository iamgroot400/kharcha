package np.spend

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*

// ── Interaction ─────────────────────────────────────────────────────────────────

/** Tap with a light haptic tick and a gentle press-scale instead of a Material ripple. */
fun Modifier.tap(enabled: Boolean = true, haptic: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "press")
    val h = LocalHapticFeedback.current
    graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(source, indication = null, enabled = enabled) {
            if (haptic) h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

// ── Text & numbers ──────────────────────────────────────────────────────────────

/** Rupee amount that counts to its new value. */
@Composable
fun AnimatedAmount(paisa: Long, style: TextStyle, color: Color = Label, prefix: String = "", modifier: Modifier = Modifier) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(paisa) { anim.animateTo(paisa.toFloat(), tween(700, easing = FastOutSlowInEasing)) }
    Text(prefix + formatNpr(anim.value.toLong()), modifier, style = style, color = color, maxLines = 1)
}

/** "NPR 1,25,000" with Nepali grouping, no paisa: how amounts read at a glance. */
fun formatNpr(paisa: Long): String = formatRs((paisa / 100) * 100).replace("Rs ", "NPR ")

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, action: (@Composable () -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().padding(top = Sp.l, bottom = Sp.m), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Secondary) }
            Text(title, style = MaterialTheme.typography.headlineLarge, color = Label)
        }
        action?.invoke()
    }

/** Round "+" action in a title row. */
@Composable
fun AddButton(onClick: () -> Unit) =
    Box(Modifier.size(38.dp).clip(CircleShape).background(Hero).tap(onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(14.dp)) {
            val w = 2.2.dp.toPx()
            drawLine(Color.White, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), w, StrokeCap.Round)
            drawLine(Color.White, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), w, StrokeCap.Round)
        }
    }

/** Section heading with an optional trailing action ("See all"). Not a card: just type. */
@Composable
fun SectionLabel(text: String, action: String? = null, onAction: () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(top = Sp.xxl, bottom = Sp.s), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Label)
        action?.let { Text(it, Modifier.tap(onClick = onAction), style = MaterialTheme.typography.labelLarge, color = Blue) }
    }

@Composable
fun KCard(modifier: Modifier = Modifier, padding: Dp = Sp.l, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(CardShape).background(Surface).padding(padding), content = content)

@Composable
fun Divider(start: Dp = 0.dp) = HorizontalDivider(Modifier.padding(start = start), 0.5.dp, Separator)

/** Tinted rounded tile with the category's icon. */
@Composable
fun CatTile(cat: String, size: Dp = 40.dp) {
    val c = colorFor(cat)
    val icon = iconFor(cat)
    Box(Modifier.size(size).clip(TileShape).background(c.copy(alpha = if (LocalK.current.dark) 0.22f else 0.13f)),
        contentAlignment = Alignment.Center) {
        Text(icon, style = if (icon.length <= 2 && icon.first().isLetterOrDigit()) MaterialTheme.typography.titleMedium
            else MaterialTheme.typography.titleLarge, color = c)
    }
}

private val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())

/** One transaction: tile, payee + category, amount + time. */
@Composable
fun TxnLine(t: Txn, divider: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().tap(haptic = false, onClick = onClick)) {
        Row(Modifier.padding(horizontal = Sp.l, vertical = Sp.m), verticalAlignment = Alignment.CenterVertically) {
            CatTile(t.category)
            Spacer(Modifier.width(Sp.m))
            Column(Modifier.weight(1f)) {
                Text(t.payee.ifBlank { t.note.ifBlank { sourceLabel(t.source) } }, style = MaterialTheme.typography.titleMedium,
                    color = Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(t.category, t.note.takeIf { t.payee.isNotBlank() } ?: "").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text((if (t.isCredit) "+" else "-") + formatRs(t.amountPaisa).replace("Rs ", "NPR "),
                    style = MaterialTheme.typography.titleSmall,
                    color = when { t.category == TRANSFER -> Secondary; t.isCredit -> Green; else -> Label })
                Text(timeFmt.format(Date(t.timeMs)), style = MaterialTheme.typography.bodySmall, color = Secondary)
            }
        }
        if (divider) Divider(start = 68.dp)
    }
}

fun sourceLabel(s: String) = when (s) {
    "esewa" -> "eSewa"; "khalti" -> "Khalti"; "globalime" -> "Global IME"; "garima" -> "Garima Bank"; "manual" -> "Cash"; else -> s
}

/** Segmented control. The selected segment slides; [dark] uses the hero color like the reference's 1M/3M/6M/1Y. */
@Composable
fun Segmented(options: List<String>, selected: Int, dark: Boolean = false, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(modifier.fillMaxWidth().clip(ControlShape).background(Fill).padding(3.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            val bg by animateColorAsState(if (!on) Color.Transparent else if (dark) Hero else Surface, tween(200), label = "seg")
            val fg by animateColorAsState(if (on && dark) Color.White else if (on) Label else Secondary, tween(200), label = "segfg")
            Text(o, Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(bg).tap { onSelect(i) }.padding(vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = fg, textAlign = TextAlign.Center)
        }
    }
}

/** Small selectable chip (category filters). */
@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Blue else Surface, tween(180), label = "chip")
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(bg).tap(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
        style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else Label)
}

/** Thin progress bar that fills on appear and when the value changes. */
@Composable
fun ProgressLine(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(fraction) { anim.animateTo(fraction.coerceIn(0f, 1f), tween(800, easing = FastOutSlowInEasing)) }
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(color.copy(alpha = 0.15f), cornerRadius = r)
        if (anim.value > 0f) drawRoundRect(color, size = Size(size.width * anim.value, size.height), cornerRadius = r)
    }
}

/** Color for how much of a limit is used: green, then orange from 80%, red when over. */
fun usageColor(f: Float) = when { f >= 1f -> Red; f >= 0.8f -> Orange; else -> Green }

@Composable
fun EmptyState(icon: String, title: String, text: String) =
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = Sp.xxl), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(Sp.m))
        Text(title, style = MaterialTheme.typography.titleMedium, color = Label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Sp.xs))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Secondary, textAlign = TextAlign.Center)
    }

// ── Navigation icons (drawn, so no icon library is needed) ──────────────────────

enum class NavIcon { HOME, LIST, CHART, BUDGET, MORE }

@Composable
fun NavGlyph(icon: NavIcon, color: Color, modifier: Modifier = Modifier.size(24.dp)) = Canvas(modifier) {
    val w = size.width; val s = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    when (icon) {
        NavIcon.HOME -> drawPath(Path().apply {
            moveTo(w * .15f, w * .45f); lineTo(w * .5f, w * .15f); lineTo(w * .85f, w * .45f)
            moveTo(w * .25f, w * .38f); lineTo(w * .25f, w * .85f); lineTo(w * .75f, w * .85f); lineTo(w * .75f, w * .38f)
        }, color, style = s)
        NavIcon.LIST -> listOf(.28f, .5f, .72f).forEach { y ->
            drawCircle(color, w * .045f, Offset(w * .18f, w * y))
            drawLine(color, Offset(w * .34f, w * y), Offset(w * .85f, w * y), s.width, StrokeCap.Round)
        }
        NavIcon.CHART -> listOf(.25f to .55f, .5f to .3f, .75f to .45f).forEach { (x, top) ->
            drawLine(color, Offset(w * x, w * .85f), Offset(w * x, w * top), w * .12f, StrokeCap.Round)
        }
        NavIcon.BUDGET -> {
            drawCircle(color, w * .34f, Offset(w / 2, w / 2), style = s)
            drawArc(color, -90f, 110f, true, Offset(w * .16f, w * .16f), Size(w * .68f, w * .68f))
        }
        NavIcon.MORE -> listOf(.22f, .5f, .78f).forEach { x -> drawCircle(color, w * .07f, Offset(w * x, w / 2)) }
    }
}

/** Filled pill button in one color. */
@Composable
fun SmallButton(text: String, color: Color, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Text(text, modifier.clip(ControlShape).background(if (enabled) color.copy(alpha = 0.14f) else Fill).tap(enabled = enabled, onClick = onClick)
        .padding(horizontal = Sp.l, vertical = 10.dp), style = MaterialTheme.typography.labelLarge,
        color = if (enabled) color else Secondary, textAlign = TextAlign.Center)

/** Tinted one-line tip. */
@Composable
fun Tip(icon: String, text: String, tint: Color = Blue) =
    Row(Modifier.fillMaxWidth().clip(CardShape).background(tint.copy(alpha = 0.10f)).padding(Sp.l), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.width(Sp.m))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Label)
    }

/** "‹ More" back link at the top of a screen opened from the More tab. */
@Composable
fun BackRow(onBack: () -> Unit) =
    Text("‹ More", Modifier.padding(top = Sp.m).tap(onClick = onBack), style = MaterialTheme.typography.labelLarge, color = Blue)

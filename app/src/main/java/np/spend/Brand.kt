package np.spend

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Apple system colors (light mode). Blue is the one action tint; the rest only color categories.
val Blue = Color(0xFF007AFF)
val Indigo = Color(0xFF5856D6)
val Orange = Color(0xFFFF9500)
val Red = Color(0xFFFF3B30)
val Green = Color(0xFF34C759)
val Label = Color(0xFF1D1D1F)
val Secondary = Color(0xC73C3C43)   // rgba(60,60,67,0.78)
val Separator = Color(0x2E3C3C43)   // rgba(60,60,67,0.18)
val Fill = Color(0x1F767680)         // iOS tertiarySystemFill: search and text fields
val Grouped = Color(0xFFF2F2F7)      // iOS systemGroupedBackground

private val Scheme = lightColorScheme(
    primary = Blue, onPrimary = Color.White,
    primaryContainer = Color(0xFFE5F0FF), onPrimaryContainer = Blue,
    secondary = Indigo, error = Red,
    background = Grouped, surface = Color.White, onSurface = Label, onSurfaceVariant = Secondary,
    outline = Separator, outlineVariant = Separator,
)

// Inter: open-source (OFL), the closest legal stand-in for Apple's SF Pro, which may not ship on Android.
private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
private val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))
private fun style(size: Int, line: Int, w: Int, tracking: Double) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(w), letterSpacing = tracking.sp)

// Apple's text styles (Large Title 34 bold, Title 2 22, Headline 17 semibold, Body 17, Subheadline 15, Footnote 13).
private val Type = Typography(
    displayMedium = style(44, 50, 700, -0.8),   // the big "spent" number
    displaySmall = style(36, 42, 700, -0.6),
    headlineLarge = style(34, 41, 700, -0.4),   // Large Title
    headlineMedium = style(28, 34, 700, -0.4),
    headlineSmall = style(22, 28, 700, -0.3),   // Title 2
    titleLarge = style(20, 25, 600, -0.3),
    titleMedium = style(17, 22, 600, -0.4),     // Headline
    titleSmall = style(15, 20, 600, -0.2),
    bodyLarge = style(17, 22, 400, -0.4),       // Body
    bodyMedium = style(15, 20, 400, -0.2),      // Subheadline
    bodySmall = style(13, 18, 400, -0.1),       // Footnote
    labelLarge = style(15, 20, 600, -0.2),
    labelMedium = style(13, 18, 600, 0.0),
    labelSmall = style(11, 13, 500, 0.1),
)

@Composable
fun KharchaTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Scheme, typography = Type, content = content)

/** Near-white backdrop with a faint blue light at the top, so glass surfaces have something to refract. */
@Composable
fun GlassBackground(modifier: Modifier = Modifier) = Canvas(modifier.fillMaxSize()) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFFF7F9FC), Grouped)))
    fun glow(c: Color, x: Float, y: Float, r: Float) =
        drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), Offset(x, y), r), r, Offset(x, y))
    glow(Blue.copy(alpha = 0.10f), size.width * 0.15f, 0f, size.width * 0.9f)
    glow(Indigo.copy(alpha = 0.05f), size.width, size.height * 0.55f, size.width * 0.7f)
}

/** Vibrancy material (Apple "regular" 0.78 / "thick" 0.92 white). No border, no shadow. */
fun Modifier.glass(radius: Dp = 14.dp, alpha: Float = 0.78f): Modifier =
    clip(RoundedCornerShape(radius)).background(Color.White.copy(alpha = alpha))

/** One row of an iOS "inset grouped" list: only the first and last rows are rounded. */
fun groupShape(index: Int, count: Int, r: Dp = 14.dp): Shape = RoundedCornerShape(
    topStart = if (index == 0) r else 0.dp, topEnd = if (index == 0) r else 0.dp,
    bottomStart = if (index == count - 1) r else 0.dp, bottomEnd = if (index == count - 1) r else 0.dp,
)

private val Palette = listOf(Blue, Indigo, Orange, Green, Color(0xFFAF52DE), Color(0xFFFF2D55), Color(0xFF5AC8FA), Color(0xFFFFCC00))

/** Stable color per category name, so "Food" is the same color on every screen. */
fun colorFor(cat: String): Color = when (cat) {
    TRANSFER, OTHER -> Color(0xFF8E8E93)
    else -> DEFAULT_CATS.keys.indexOf(cat).let { i -> Palette[(if (i >= 0) i else cat.hashCode() and 0xFFFF) % Palette.size] }
}

fun kindName(k: Kind) = when (k) { Kind.NEED -> "Needs"; Kind.WANT -> "Wants"; Kind.OTHER -> "Other" }

package np.spend

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ── Design tokens ───────────────────────────────────────────────────────────────
// One accent (blue) for selection and charts, one deep "hero" surface for the focal card,
// green/red only for money in/out. Everything else is neutral.

data class KColors(
    val bg: Color, val surface: Color, val fill: Color, val label: Color, val secondary: Color,
    val separator: Color, val accent: Color, val hero: Color, val onHero: Color, val dark: Boolean,
)

private val LightK = KColors(
    bg = Color(0xFFF5F6FA), surface = Color.White, fill = Color(0xFFEEF0F5), label = Color(0xFF0F172A),
    secondary = Color(0xFF64748B), separator = Color(0xFFE5E8EF), accent = Color(0xFF2563EB),
    hero = Color(0xFF0F172A), onHero = Color.White, dark = false,
)
private val DarkK = KColors(
    bg = Color(0xFF0A0D14), surface = Color(0xFF151A24), fill = Color(0xFF212836), label = Color(0xFFF1F5F9),
    secondary = Color(0xFF94A3B8), separator = Color(0xFF262E3D), accent = Color(0xFF4C8DFF),
    hero = Color(0xFF1C2A4A), onHero = Color.White, dark = true,
)

val LocalK = staticCompositionLocalOf { LightK }

// Theme-aware names used across every screen (they change with dark mode).
val Blue: Color @Composable @ReadOnlyComposable get() = LocalK.current.accent
val Label: Color @Composable @ReadOnlyComposable get() = LocalK.current.label
val Secondary: Color @Composable @ReadOnlyComposable get() = LocalK.current.secondary
val Separator: Color @Composable @ReadOnlyComposable get() = LocalK.current.separator
val Fill: Color @Composable @ReadOnlyComposable get() = LocalK.current.fill
val Surface: Color @Composable @ReadOnlyComposable get() = LocalK.current.surface
val Grouped: Color @Composable @ReadOnlyComposable get() = LocalK.current.bg
val Hero: Color @Composable @ReadOnlyComposable get() = LocalK.current.hero

// Fixed semantic colors (readable on both themes).
val Green = Color(0xFF16A34A)
val Red = Color(0xFFEF4444)
val Orange = Color(0xFFF59E0B)
val Indigo = Color(0xFF6366F1)

// Spacing (8pt grid) and corner radii.
object Sp { val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 20.dp; val xxl = 24.dp }
val CardShape = RoundedCornerShape(16.dp)
val ControlShape = RoundedCornerShape(12.dp)
val TileShape = RoundedCornerShape(11.dp)

// Inter: open-source (OFL), the closest legal stand-in for Apple's SF Pro, which may not ship on Android.
private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
private val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))
private fun style(size: Int, line: Int, w: Int, tracking: Double) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(w), letterSpacing = tracking.sp)

private val Type = Typography(
    displayMedium = style(40, 46, 700, -1.0),   // hero amounts
    displaySmall = style(32, 38, 700, -0.8),
    headlineLarge = style(30, 36, 700, -0.6),   // screen titles
    headlineMedium = style(26, 32, 700, -0.5),
    headlineSmall = style(21, 27, 700, -0.3),
    titleLarge = style(19, 24, 600, -0.3),
    titleMedium = style(16, 21, 600, -0.2),
    titleSmall = style(14, 19, 600, -0.1),
    bodyLarge = style(16, 21, 400, -0.2),
    bodyMedium = style(14, 19, 400, -0.1),
    bodySmall = style(12, 16, 400, 0.0),
    labelLarge = style(14, 19, 600, -0.1),
    labelMedium = style(12, 16, 600, 0.0),
    labelSmall = style(10, 12, 600, 0.1),
)

/** Follows the phone's light/dark setting. */
@Composable
fun KharchaTheme(content: @Composable () -> Unit) {
    val k = if (isSystemInDarkTheme()) DarkK else LightK
    val scheme = if (k.dark) darkColorScheme(primary = k.accent, onPrimary = Color.White, background = k.bg, surface = k.surface,
            onSurface = k.label, onSurfaceVariant = k.secondary, outline = k.separator, error = Red)
        else lightColorScheme(primary = k.accent, onPrimary = Color.White, background = k.bg, surface = k.surface,
            onSurface = k.label, onSurfaceVariant = k.secondary, outline = k.separator, error = Red)
    CompositionLocalProvider(LocalK provides k) {
        MaterialTheme(colorScheme = scheme, typography = Type, content = content)
    }
}

/** Plain screen background. */
@Composable
fun GlassBackground(modifier: Modifier = Modifier) = Box(modifier.fillMaxSize().background(Grouped))

/** One row of a grouped list: only the first and last rows are rounded. */
fun groupShape(index: Int, count: Int, r: Dp = 16.dp): Shape = RoundedCornerShape(
    topStart = if (index == 0) r else 0.dp, topEnd = if (index == 0) r else 0.dp,
    bottomStart = if (index == count - 1) r else 0.dp, bottomEnd = if (index == count - 1) r else 0.dp,
)

private val Palette = listOf(Color(0xFF2563EB), Color(0xFF16A34A), Color(0xFFF59E0B), Color(0xFF8B5CF6),
    Color(0xFFEC4899), Color(0xFF06B6D4), Color(0xFFEF4444), Color(0xFF84CC16), Color(0xFFF97316), Color(0xFF14B8A6))

/** Stable color per category name, so "Food" is the same color on every screen. */
fun colorFor(cat: String): Color = when (cat) {
    TRANSFER, OTHER -> Color(0xFF94A3B8)
    else -> (DEFAULT_CATS.keys.toList() + INCOME_CATS).indexOf(cat)
        .let { i -> Palette[(if (i >= 0) i else cat.hashCode() and 0xFFFF) % Palette.size] }
}

/** Icon for a category tile. Custom categories show their first letter. */
fun iconFor(cat: String): String = when (cat) {
    "Rent" -> "🏠"; "Groceries" -> "🛒"; "Bills" -> "💡"; "Transport" -> "🚌"; "Health" -> "💊"; "Education" -> "📚"
    "Food" -> "🍜"; "Subscriptions" -> "📺"; "Shopping" -> "🛍️"; "Fun" -> "🎉"; OTHER -> "📦"; TRANSFER -> "⇄"
    "Salary" -> "💼"; "Business" -> "🏪"; "Freelance" -> "💻"; "Gift" -> "🎁"; "Refund" -> "↩️"; "Interest" -> "🏦"; OTHER_INCOME -> "💰"
    else -> cat.take(1).uppercase()
}

fun kindName(k: Kind) = when (k) { Kind.NEED -> "Needs"; Kind.WANT -> "Wants"; Kind.OTHER -> "Other" }

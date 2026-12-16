package np.spend

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*

private val mon = SimpleDateFormat("MMM", Locale.getDefault())
private val dm = SimpleDateFormat("d MMM", Locale.getDefault())

/** A chart period: its bucket edges and the equally long period before it, for the comparison. */
private class Period(val bounds: List<Long>, val prevFrom: Long, val label: (Int) -> String, val vs: String)

private fun period(i: Int): Period {
    val now = System.currentTimeMillis()
    return when (i) {
        0 -> { // this month, by day
            val from = monthStartOf(0)
            val days = Calendar.getInstance().getActualMaximum(Calendar.DAY_OF_MONTH)
            Period(dayBounds(from, days), monthStartOf(-1), { d -> dm.format(Date(dayBounds(from, d)[d])) }, "vs last month")
        }
        1 -> { // last 13 weeks, by week
            val from = startOfDay(now - 90L * 86_400_000)
            val b = (0..13).map { w -> Calendar.getInstance().apply { timeInMillis = from; add(Calendar.DAY_OF_YEAR, 7 * w) }.timeInMillis }
            Period(b, from - (b.last() - from), { w -> "Week of " + dm.format(Date(b[w])) }, "vs previous 3 months")
        }
        else -> { // 6 or 12 months, by month
            val n = if (i == 2) 6 else 12
            val b = monthBounds(n, now)
            Period(b, monthStartOf(-(2 * n - 1), now), { m -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(b[m])) },
                "vs previous $n months")
        }
    }
}

@Composable
fun AnalyticsScreen() {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    var sel by rememberSaveable { mutableIntStateOf(0) }
    // One read covers every period and its comparison (up to 24 months back).
    val all by remember { db.txns().betweenFlow(monthStartOf(-24), monthStartOf(1)) }.collectAsState(null)
    val cats by remember { db.cats().flow() }.collectAsState(emptyList())
    val rows = all ?: return Box(Modifier.fillMaxSize())

    LazyColumn(contentPadding = PaddingValues(start = Sp.l, end = Sp.l, bottom = 110.dp)) {
        item {
            ScreenTitle("Analytics")
            Segmented(listOf("1M", "3M", "6M", "1Y"), sel, dark = true) { sel = it }
        }
        item {
            AnimatedContent(sel, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "period") { s ->
                val p = period(s)
                val inPeriod = rows.filter { it.timeMs >= p.bounds.first() && it.timeMs < p.bounds.last() }
                val spent = inPeriod.filter { it.isSpend() }.sumOf { it.amountPaisa }
                val before = rows.filter { it.isSpend() && it.timeMs >= p.prevFrom && it.timeMs < p.bounds.first() }.sumOf { it.amountPaisa }
                val series = bucketTotals(inPeriod, p.bounds) { it.isSpend() }
                Column {
                    Spacer(Modifier.height(Sp.xl))
                    Text("Total spent", style = MaterialTheme.typography.bodyMedium, color = Secondary)
                    AnimatedAmount(spent, MaterialTheme.typography.displaySmall)
                    pctChange(spent, before)?.let { c ->
                        Text("${if (c > 0) "▲" else "▼"} ${kotlin.math.abs(c)}% ${p.vs}", style = MaterialTheme.typography.labelLarge,
                            color = if (c > 0) Red else Green)
                    }
                    Spacer(Modifier.height(Sp.l))
                    KCard {
                        AreaChart(series, Blue, labels = listOf(p.label(0), p.label(series.lastIndex)).map { it.substringAfter("Week of ") }) { i ->
                            "${p.label(i)}: ${formatRs(series[i])}"
                        }
                    }
                    CategoryBreakdown(spendTotals(inPeriod))
                    Habit(spendTotals(inPeriod), cats.associate { it.name to it.kind }, Goals.targets(ctx))
                }
            }
        }
        item { MonthlyComparison(rows) }
    }
}

@Composable
private fun CategoryBreakdown(totals: Map<String, Long>) {
    SectionLabel("By Category")
    if (totals.isEmpty()) { KCard { EmptyState("🍩", "No spending in this period", "Categories appear once you've spent something.") }; return }
    val sorted = totals.entries.sortedByDescending { it.value }
    // Top five by name; the rest grouped so the donut stays readable.
    val shown = sorted.take(5).map { it.key to it.value } + sorted.drop(5).sumOf { it.value }.let { if (it > 0) listOf("Others" to it) else emptyList() }
    val sum = totals.values.sum()
    KCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Donut(shown.map { colorFor(it.first) to it.second }, size = 140.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${shown.size}", style = MaterialTheme.typography.headlineSmall, color = Label)
                    Text("categories", style = MaterialTheme.typography.labelSmall, color = Secondary)
                }
            }
            Spacer(Modifier.width(Sp.l))
            Column(verticalArrangement = Arrangement.spacedBy(Sp.s)) {
                shown.forEach { (c, v) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(colorFor(c)))
                        Spacer(Modifier.width(Sp.s))
                        Text(c, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${v * 100 / sum}%", style = MaterialTheme.typography.labelLarge, color = Secondary)
                    }
                }
            }
        }
    }
}

/** Needs / Wants / Other against your goal split. */
@Composable
private fun Habit(totals: Map<String, Long>, custom: Map<String, Kind>, targets: Map<Kind, Int>) {
    val sum = totals.values.sum()
    if (sum == 0L) return
    val kinds = kindTotals(totals, custom)
    val over = overTarget(kinds, targets)
    SectionLabel("Needs, Wants & Other")
    KCard {
        Kind.entries.forEachIndexed { i, k ->
            val share = (kinds[k] ?: 0).toFloat() / sum
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(kindName(k), Modifier.width(64.dp), style = MaterialTheme.typography.labelLarge, color = Label)
                ProgressLine(share, if (k in over) Red else Blue, Modifier.weight(1f))
                Text("${(share * 100).toInt()}% / ${targets[k]}%", Modifier.width(76.dp).padding(start = Sp.s),
                    style = MaterialTheme.typography.labelMedium, color = if (k in over) Red else Secondary)
            }
            if (i < Kind.entries.lastIndex) Spacer(Modifier.height(Sp.m))
        }
    }
}

@Composable
private fun MonthlyComparison(rows: List<Txn>) {
    val b = monthBounds(6)
    val spent = bucketTotals(rows, b) { it.isSpend() }
    val income = bucketTotals(rows, b) { it.isIncome() }
    SectionLabel("Monthly Comparison")
    KCard {
        Row(horizontalArrangement = Arrangement.spacedBy(Sp.l)) {
            Legend("Spent", Blue); Legend("Income", Green)
        }
        Spacer(Modifier.height(Sp.s))
        BarChart(spent, b.dropLast(1).map { mon.format(Date(it)) }, Blue, second = income) { i ->
            "${SimpleDateFormat("MMMM", Locale.getDefault()).format(Date(b[i]))}: spent ${formatRs(spent[i])}, income ${formatRs(income[i])}"
        }
    }
}

@Composable
private fun Legend(text: String, color: androidx.compose.ui.graphics.Color) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    Spacer(Modifier.width(6.dp))
    Text(text, style = MaterialTheme.typography.labelMedium, color = Secondary)
}

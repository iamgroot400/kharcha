package np.spend

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*

private val longDate = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 4..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening"
}

/** The month at a glance. Every number comes from your own payments; nothing is sample data. */
@Composable
fun HomeScreen(onSeeAll: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    val from = monthStartOf(0); val lastFrom = monthStartOf(-1)
    val all by remember { db.txns().betweenFlow(lastFrom, monthStartOf(1)) }.collectAsState(null)
    val rows = all ?: return Box(Modifier.fillMaxSize())
    // Six months, only for spotting recurring payments.
    val history by remember { db.txns().betweenFlow(monthStartOf(-6), monthStartOf(1)) }.collectAsState(emptyList())
    val now = rows.filter { it.timeMs >= from }
    val elapsed = System.currentTimeMillis() - from
    // Compare with the same stretch of last month, not all of it, so day 5 isn't measured against day 31.
    val lastSoFar = rows.filter { it.timeMs < lastFrom + elapsed && it.timeMs >= lastFrom }
    val spent = now.filter { it.isSpend() }.sumOf { it.amountPaisa }
    val income = now.filter { it.isIncome() }.sumOf { it.amountPaisa }
    val change = pctChange(spent, lastSoFar.filter { it.isSpend() }.sumOf { it.amountPaisa })
    val budget = Goals.budget(ctx)
    val dayOfMonth = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
    val daysInMonth = Calendar.getInstance().getActualMaximum(Calendar.DAY_OF_MONTH)
    val totals = spendTotals(now)
    val open = LocalOpenTxn.current

    LazyColumn(contentPadding = PaddingValues(start = Sp.l, end = Sp.l, bottom = 110.dp)) {
        item {
            ScreenTitle(greeting(), longDate.format(Date())) { AddButton { ctx.startActivity(NoteActivity.newEntry(ctx)) } }
            SetupCard()
        }
        item { HeroCard(spent, income, budget, change) }
        item {
            Spacer(Modifier.height(Sp.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Sp.m)) {
                StatTile("Income", "+" + formatNpr(income), Green, Modifier.weight(1f))
                StatTile("Expenses", formatNpr(spent), Label, Modifier.weight(1f))
            }
            Spacer(Modifier.height(Sp.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Sp.m)) {
                StatTile("Savings rate", if (income > 0) "${((income - spent) * 100 / income).coerceAtLeast(-999)}%" else "—",
                    if (income >= spent) Green else Red, Modifier.weight(1f))
                StatTile("Daily average", formatNpr(spent / dayOfMonth), Label, Modifier.weight(1f))
            }
        }
        item {
            SectionLabel("Spending Trend")
            val daily = bucketTotals(now, dayBounds(from, daysInMonth)) { it.isSpend() }
            KCard {
                BarChart(daily, (1..daysInMonth).map { if (it == 1 || it % 7 == 0) "$it" else "" }, Blue, height = 120.dp) { i ->
                    "${i + 1} ${SimpleDateFormat("MMM", Locale.getDefault()).format(Date(from))}: ${formatRs(daily[i])}"
                }
            }
        }
        val upcoming = history.let { h -> findRecurring(h).filter { it.nextMs >= startOfDay(System.currentTimeMillis()) && it.nextMs < System.currentTimeMillis() + 31L * 86_400_000 } }
        if (upcoming.isNotEmpty()) item {
            SectionLabel("Upcoming")
            KCard(padding = 0.dp) { upcoming.take(3).forEachIndexed { i, r -> DueLine(r); if (i < minOf(upcoming.size, 3) - 1) Divider(start = 68.dp) } }
        }
        if (totals.isNotEmpty()) item {
            SectionLabel("Top Categories")
            KCard(padding = 0.dp) {
                val top = totals.entries.sortedByDescending { it.value }.take(4)
                top.forEachIndexed { i, (cat, amt) ->
                    Row(Modifier.padding(horizontal = Sp.l, vertical = Sp.m), verticalAlignment = Alignment.CenterVertically) {
                        CatTile(cat, 36.dp)
                        Spacer(Modifier.width(Sp.m))
                        Column(Modifier.weight(1f)) {
                            Row {
                                Text(cat, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Label)
                                Text(formatNpr(amt), style = MaterialTheme.typography.titleSmall, color = Label)
                            }
                            Spacer(Modifier.height(6.dp))
                            ProgressLine(amt.toFloat() / spent, colorFor(cat), height = 5.dp)
                        }
                    }
                    if (i < top.lastIndex) Divider(start = 64.dp)
                }
            }
            insight(now, lastSoFar, totals)?.let { text ->
                Spacer(Modifier.height(Sp.m))
                Row(Modifier.fillMaxWidth().clip(CardShape).background(Blue.copy(alpha = 0.10f)).padding(Sp.l),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("💡", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.width(Sp.m))
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = Label)
                }
            }
        }
        val needsNote = now.filter { !it.reviewed && !it.unreadable }
        if (needsNote.isNotEmpty()) item {
            SectionLabel("Needs a note")
            KCard(padding = 0.dp) { needsNote.take(5).forEachIndexed { i, t -> TxnLine(t, i < minOf(needsNote.size, 5) - 1) { open(t) } } }
        }
        val unreadable = now.filter { it.unreadable }
        if (unreadable.isNotEmpty()) item { Unreadable(unreadable) }
        item {
            SectionLabel("Recent Transactions", "See all", onSeeAll)
            val recent = now.filter { !it.unreadable }.take(5)
            if (recent.isEmpty()) KCard { EmptyState("🧾", "No payments yet", "They appear here as you pay, or tap + to add cash spending.") }
            else KCard(padding = 0.dp) { recent.forEachIndexed { i, t -> TxnLine(t, i < recent.lastIndex) { open(t) } } }
        }
    }
}

/** The one dark card: the figure that matters most this month. */
@Composable
private fun HeroCard(spent: Long, income: Long, budget: Long, change: Int?) {
    val (label, value) = when {
        income > 0 -> (if (income >= spent) "Saved this month" else "Overspent this month") to kotlin.math.abs(income - spent)
        budget > 0 -> (if (budget >= spent) "Left to spend" else "Over budget by") to kotlin.math.abs(budget - spent)
        else -> "Spent this month" to spent
    }
    Column(Modifier.fillMaxWidth().clip(CardShape).background(Hero).padding(Sp.xl)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f))
        Spacer(Modifier.height(Sp.xs))
        AnimatedAmount(value, MaterialTheme.typography.displayMedium, Color.White)
        Spacer(Modifier.height(Sp.m))
        if (change != null) {
            val up = change > 0
            Text("${if (up) "▲" else "▼"} ${kotlin.math.abs(change)}% spending vs this time last month",
                Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelMedium, color = if (up) Color(0xFFFF8A80) else Color(0xFF6EE7A0))
        } else Text("Spending this month: ${formatNpr(spent)}", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
        if (budget > 0) {
            Spacer(Modifier.height(Sp.l))
            ProgressLine(spent.toFloat() / budget, if (spent > budget) Color(0xFFFF8A80) else Color(0xFF6EE7A0), height = 6.dp)
            Spacer(Modifier.height(6.dp))
            Text("${formatNpr(spent)} of ${formatNpr(budget)} budget", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, color: Color, modifier: Modifier) =
    Column(modifier.clip(CardShape).background(Surface).padding(Sp.l)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Secondary)
        Spacer(Modifier.height(Sp.xs))
        Text(value, style = MaterialTheme.typography.titleLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

/** One useful sentence, or nothing. */
private fun insight(now: List<Txn>, lastSoFar: List<Txn>, totals: Map<String, Long>): String? {
    val top = totals.maxByOrNull { it.value } ?: return null
    val before = lastSoFar.filter { it.isSpend() && it.category == top.key }.sumOf { it.amountPaisa }
    val c = pctChange(top.value, before)
    val share = top.value * 100 / totals.values.sum().coerceAtLeast(1)
    return when {
        c != null && c >= 20 -> "${top.key} is up $c% compared with this point last month."
        c != null && c <= -20 -> "Nice: ${top.key} is down ${-c}% compared with this point last month."
        else -> "${top.key} is your biggest category: $share% of this month's spending."
    }
}

@Composable
private fun Unreadable(rows: List<Txn>) {
    var show by remember { mutableStateOf(false) }
    SectionLabel("Couldn't read", if (show) "Hide" else "Show") { show = !show }
    KCard {
        Text("${rows.size} message${if (rows.size == 1) "" else "s"} had an amount Kharcha couldn't read. " +
            "Turn on the AI reader in Settings, or add them by hand.", style = MaterialTheme.typography.bodyMedium, color = Secondary)
        AnimatedVisibility(show) {
            Column { rows.forEach { Text(it.raw, Modifier.padding(top = Sp.m), style = MaterialTheme.typography.bodySmall, color = Label) } }
        }
    }
}

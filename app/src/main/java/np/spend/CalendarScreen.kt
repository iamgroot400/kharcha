package np.spend

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*

/** "2.1k" style amount for a calendar cell. */
fun shortNpr(paisa: Long): String {
    val r = paisa / 100
    return when { r >= 100_000 -> "${r / 100_000}L"; r >= 1000 -> "%.1fk".format(r / 1000.0).replace(".0k", "k"); else -> "$r" }
}

@Composable
fun CalendarScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    val openTxn = LocalOpenTxn.current
    var offset by remember { mutableIntStateOf(0) }
    val from = monthStartOf(offset)
    val days = Calendar.getInstance().apply { timeInMillis = from }.getActualMaximum(Calendar.DAY_OF_MONTH)
    val bounds = dayBounds(from, days)
    // Six months back so recurring payments can be found.
    val history by remember { db.txns().betweenFlow(monthStartOf(-6), monthStartOf(1)) }.collectAsState(emptyList())
    val rows = history.filter { it.timeMs >= from && it.timeMs < bounds.last() && !it.unreadable }
    val spent = bucketTotals(rows, bounds) { it.isSpend() }
    val income = bucketTotals(rows, bounds) { it.isIncome() }
    val due = findRecurring(history).filter { it.nextMs >= from && it.nextMs < bounds.last() }
    val today = startOfDay(System.currentTimeMillis())
    var selected by remember(from) { mutableIntStateOf(bounds.indexOfLast { it <= today }.takeIf { it in 0 until days } ?: 0) }
    val max = spent.maxOrNull()?.coerceAtLeast(1) ?: 1
    val firstWeekday = (Calendar.getInstance().apply { timeInMillis = from }.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday first
    val past = if (offset < 0) days else (bounds.indexOfLast { it <= today } + 1).coerceIn(0, days)

    LazyColumn(contentPadding = PaddingValues(start = Sp.l, end = Sp.l, bottom = 40.dp)) {
        item {
            BackRow(onBack); ScreenTitle("Calendar")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("‹", Modifier.tap { offset-- }.padding(horizontal = Sp.m), style = MaterialTheme.typography.headlineSmall, color = Blue)
                Text(SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(from)), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium, color = Label, textAlign = TextAlign.Center)
                Text("›", Modifier.tap(enabled = offset < 0) { offset++ }.padding(horizontal = Sp.m),
                    style = MaterialTheme.typography.headlineSmall, color = if (offset < 0) Blue else Separator)
            }
            Spacer(Modifier.height(Sp.m))
            KCard(padding = Sp.m) {
                Row { listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                    Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Secondary, textAlign = TextAlign.Center) } }
                Spacer(Modifier.height(Sp.s))
                val cells = List(firstWeekday) { -1 } + (0 until days).toList()
                cells.chunked(7).forEach { week ->
                    Row {
                        (0 until 7).forEach { c ->
                            val d = week.getOrNull(c) ?: -1
                            Box(Modifier.weight(1f).aspectRatio(0.82f).padding(2.dp), contentAlignment = Alignment.Center) {
                                if (d >= 0) DayCell(d + 1, spent[d], max, income[d] > 0, due.any { it.nextMs in bounds[d] until bounds[d + 1] },
                                    bounds[d] == today, d == selected) { selected = d }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(Sp.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Sp.m)) {
                MiniStat("Spent", formatNpr(spent.sum()), Modifier.weight(1f))
                MiniStat("No-spend days", "${(0 until past).count { spent[it] == 0L }} of $past", Modifier.weight(1f))
            }
        }
        item {
            val dayRows = rows.filter { it.timeMs >= bounds[selected] && it.timeMs < bounds[selected + 1] }
            val dayDue = due.filter { it.nextMs in bounds[selected] until bounds[selected + 1] }
            SectionLabel(dayHeading(bounds[selected]))
            if (dayRows.isEmpty() && dayDue.isEmpty()) KCard { Text("Nothing on this day.", style = MaterialTheme.typography.bodyMedium, color = Secondary) }
            else KCard(padding = 0.dp) {
                dayDue.forEach { r -> DueLine(r); Divider(start = 68.dp) }
                dayRows.forEachIndexed { i, t -> TxnLine(t, i < dayRows.lastIndex) { openTxn(t) } }
            }
        }
    }
}

@Composable
private fun DayCell(n: Int, spent: Long, max: Long, income: Boolean, due: Boolean, today: Boolean, selected: Boolean, onClick: () -> Unit) {
    val heat = if (spent > 0) 0.12f + 0.5f * spent / max else 0f
    Column(Modifier.fillMaxSize().clip(TileShape)
        .background(if (selected) Blue else Blue.copy(alpha = heat))
        .then(if (due) Modifier.border(1.5.dp, Orange, TileShape) else if (today && !selected) Modifier.border(1.dp, Blue, TileShape) else Modifier)
        .tap(onClick = onClick).padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", style = MaterialTheme.typography.labelLarge, color = if (selected) androidx.compose.ui.graphics.Color.White else Label)
        if (spent > 0) Text(shortNpr(spent), style = MaterialTheme.typography.labelSmall,
            color = if (selected) androidx.compose.ui.graphics.Color.White else Secondary, maxLines = 1)
        if (income) Box(Modifier.padding(top = 2.dp).size(5.dp).clip(CircleShape).background(Green))
    }
}

@Composable
fun DueLine(r: Recurring) = Row(Modifier.padding(horizontal = Sp.l, vertical = Sp.m), verticalAlignment = Alignment.CenterVertically) {
    CatTile(r.category)
    Spacer(Modifier.width(Sp.m))
    Column(Modifier.weight(1f)) {
        Text(r.payee, style = MaterialTheme.typography.titleMedium, color = Label, maxLines = 1)
        Text("Expected · usually ${formatNpr(r.amountPaisa)}", style = MaterialTheme.typography.bodySmall, color = Orange)
    }
    Text(SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(r.nextMs)), style = MaterialTheme.typography.labelLarge, color = Secondary)
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) =
    Column(modifier.clip(CardShape).background(Surface).padding(Sp.l)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Secondary)
        Text(value, style = MaterialTheme.typography.titleMedium, color = Label)
    }

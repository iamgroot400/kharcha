package np.spend

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*

private val monthTitle = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
private val dayTitle = SimpleDateFormat("EEE, d MMM", Locale.getDefault())

/** Heading for a day group: Today, Yesterday, or "Mon, 14 Dec". */
fun dayHeading(dayStart: Long, now: Long = System.currentTimeMillis()): String {
    val today = startOfDay(now)
    val yesterday = Calendar.getInstance().apply { timeInMillis = today; add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
    return when (dayStart) { today -> "Today"; yesterday -> "Yesterday"; else -> dayTitle.format(Date(dayStart)) }
}

fun startOfDay(t: Long): Long = Calendar.getInstance().apply {
    timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

@Composable
fun TransactionsScreen() {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    val openTxn = LocalOpenTxn.current
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableIntStateOf(0) } // 0 all, 1 income, 2 expense
    var cat by rememberSaveable { mutableStateOf<String?>(null) }
    val from = monthStartOf(offset)
    val rows by remember(from) { db.txns().betweenFlow(from, monthStartOf(offset + 1)) }.collectAsState(null)
    val readable = rows?.filter { !it.unreadable } ?: emptyList()
    val shown = readable.filter { t ->
        (type == 0 || (type == 1 && t.isCredit) || (type == 2 && !t.isCredit)) && (cat == null || t.category == cat) &&
            (query.isBlank() || listOf(t.payee, t.note, t.category).any { it.contains(query.trim(), true) })
    }
    val cats = readable.map { it.category }.distinct().sorted()

    LazyColumn(contentPadding = PaddingValues(start = Sp.l, end = Sp.l, bottom = 110.dp)) {
        item {
            ScreenTitle("Transactions") { AddButton { ctx.startActivity(NoteActivity.newEntry(ctx)) } }
            Field(query, { query = it }, "Search payee, note or category")
            Spacer(Modifier.height(Sp.m))
            Segmented(listOf("All", "Income", "Expense"), type) { type = it }
            Row(Modifier.fillMaxWidth().padding(vertical = Sp.m), verticalAlignment = Alignment.CenterVertically) {
                Text("‹", Modifier.tap { offset-- }.padding(horizontal = Sp.m), style = MaterialTheme.typography.headlineSmall, color = Blue)
                Text(monthTitle.format(Date(from)), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    color = Label, textAlign = TextAlign.Center)
                Text("›", Modifier.tap(enabled = offset < 0) { offset++ }.padding(horizontal = Sp.m),
                    style = MaterialTheme.typography.headlineSmall, color = if (offset < 0) Blue else Separator)
            }
        }
        if (cats.size > 1) item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Sp.s), contentPadding = PaddingValues(bottom = Sp.s)) {
                item { Chip("All categories", cat == null) { cat = null } }
                items(cats) { c -> Chip(c, cat == c) { cat = if (cat == c) null else c } }
            }
        }
        if (shown.isNotEmpty()) item {
            val inSum = shown.filter { it.isIncome() }.sumOf { it.amountPaisa }
            val outSum = shown.filter { it.isSpend() }.sumOf { it.amountPaisa }
            Text("In +${formatNpr(inSum)}  ·  Out ${formatNpr(outSum)}", Modifier.padding(vertical = Sp.xs),
                style = MaterialTheme.typography.labelMedium, color = Secondary)
        }
        when {
            rows == null -> {}
            shown.isEmpty() -> item {
                EmptyState(if (query.isBlank()) "🧾" else "🔍", if (query.isBlank()) "Nothing here yet" else "No matches",
                    if (query.isBlank()) "Payments for this month will show up here." else "Try another word, or clear the filters.")
            }
            else -> shown.groupBy { startOfDay(it.timeMs) }.forEach { (day, list) ->
                item(key = day) {
                    Text(dayHeading(day), Modifier.padding(top = Sp.l, bottom = Sp.s, start = Sp.xs),
                        style = MaterialTheme.typography.labelLarge, color = Secondary)
                    KCard(padding = 0.dp) {
                        list.forEachIndexed { i, t -> TxnLine(t, i < list.lastIndex) { openTxn(t) } }
                    }
                }
            }
        }
    }
}

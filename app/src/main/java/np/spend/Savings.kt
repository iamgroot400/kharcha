package np.spend

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private val GOAL_ICONS = listOf("🏍️", "💻", "📱", "✈️", "🏠", "🎓", "💍", "🛟", "🚗", "🎁")
private val monYear = SimpleDateFormat("MMM yyyy", Locale.getDefault())

/** Months left until [deadline] (at least 1), or 0 with no deadline. */
fun monthsLeft(deadline: Long, now: Long = System.currentTimeMillis()): Int {
    if (deadline <= 0) return 0
    val a = Calendar.getInstance().apply { timeInMillis = now }; val b = Calendar.getInstance().apply { timeInMillis = deadline }
    return maxOf(1, (b.get(Calendar.YEAR) - a.get(Calendar.YEAR)) * 12 + b.get(Calendar.MONTH) - a.get(Calendar.MONTH))
}

@Composable
fun SavingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    val scope = rememberCoroutineScope()
    val goals by remember { db.goals().flow() }.collectAsState(null)
    val month by remember { db.txns().betweenFlow(monthStartOf(0), monthStartOf(1)) }.collectAsState(emptyList())
    var adding by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Long?>(null) }
    val list = goals ?: return
    val saved = list.sumOf { it.savedPaisa }; val target = list.sumOf { it.targetPaisa }
    val leftover = month.filter { it.isIncome() }.sumOf { it.amountPaisa } - month.filter { it.isSpend() }.sumOf { it.amountPaisa }

    LazyColumn(contentPadding = PaddingValues(start = Sp.l, end = Sp.l, bottom = 40.dp)) {
        item { BackRow(onBack); ScreenTitle("Savings Goals") { AddButton { adding = !adding } } }
        item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(Hero).padding(Sp.xl)) {
                Text("Total saved", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f))
                AnimatedAmount(saved, MaterialTheme.typography.displaySmall, Color.White)
                if (target > 0) {
                    Spacer(Modifier.height(Sp.m))
                    ProgressLine(saved.toFloat() / target, Color(0xFF6EE7A0))
                    Spacer(Modifier.height(6.dp))
                    Text("${(saved * 100 / target)}% of ${formatNpr(target)} across ${list.size} goal${if (list.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
                }
            }
            if (leftover > 0 && list.isNotEmpty()) {
                Spacer(Modifier.height(Sp.m))
                Tip("💡", "You have ${formatNpr(leftover)} left over this month (money in minus spent). Put some towards a goal?")
            }
        }
        item {
            AnimatedVisibility(adding, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                NewGoal { g -> scope.launch { db.goals().upsert(g) }; adding = false }
            }
        }
        if (list.isEmpty() && !adding) item {
            Spacer(Modifier.height(Sp.m))
            KCard { EmptyState("🎯", "No goals yet", "Tap + to save for something: a bike, a laptop, an emergency fund.") }
        }
        list.forEach { g ->
            item(key = g.id) {
                Spacer(Modifier.height(Sp.m))
                GoalCard(g, open == g.id, onToggle = { open = if (open == g.id) null else g.id },
                    onSave = { scope.launch { db.goals().upsert(it) } }, onDelete = { scope.launch { db.goals().delete(g.id) }; open = null })
            }
        }
    }
}

@Composable
private fun GoalCard(g: SavingsGoal, expanded: Boolean, onToggle: () -> Unit, onSave: (SavingsGoal) -> Unit, onDelete: () -> Unit) {
    val f = if (g.targetPaisa > 0) g.savedPaisa.toFloat() / g.targetPaisa else 0f
    val done = g.savedPaisa >= g.targetPaisa
    KCard(Modifier.tap(haptic = false, onClick = onToggle)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(f, if (done) Green else Blue, 64.dp, 7.dp) { Text(g.icon, style = MaterialTheme.typography.titleLarge) }
            Spacer(Modifier.width(Sp.l))
            Column(Modifier.weight(1f)) {
                Text(g.name, style = MaterialTheme.typography.titleMedium, color = Label)
                Text("${formatNpr(g.savedPaisa)} of ${formatNpr(g.targetPaisa)}", style = MaterialTheme.typography.bodySmall, color = Secondary)
                val m = monthsLeft(g.deadlineMs)
                Text(when {
                    done -> "Reached 🎉"
                    m > 0 -> "${formatNpr((g.targetPaisa - g.savedPaisa) / m)}/month to reach it by ${monYear.format(Date(g.deadlineMs))}"
                    else -> "${formatNpr(g.targetPaisa - g.savedPaisa)} to go"
                }, style = MaterialTheme.typography.labelMedium, color = if (done) Green else Blue)
            }
            Text("${(f * 100).toInt().coerceAtMost(999)}%", style = MaterialTheme.typography.titleMedium, color = Label)
        }
        AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            var amount by remember { mutableStateOf("") }
            val p = (amount.toLongOrNull() ?: 0) * 100
            Column(Modifier.padding(top = Sp.m)) {
                Field(amount, { amount = it.filter(Char::isDigit).take(9) }, "Amount in NPR", keyboard = KeyboardType.Number)
                Spacer(Modifier.height(Sp.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Sp.s)) {
                    SmallButton("Add", Blue, p > 0) { onSave(g.copy(savedPaisa = g.savedPaisa + p)); amount = "" }
                    SmallButton("Take out", Orange, p in 1..g.savedPaisa) { onSave(g.copy(savedPaisa = g.savedPaisa - p)); amount = "" }
                    Spacer(Modifier.weight(1f))
                    SmallButton("Delete", Red, true, onClick = onDelete)
                }
            }
        }
    }
}

@Composable
private fun NewGoal(onCreate: (SavingsGoal) -> Unit) {
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(GOAL_ICONS[0]) }
    var target by remember { mutableStateOf("") }
    var months by remember { mutableIntStateOf(0) }
    Column {
        Spacer(Modifier.height(Sp.m))
        KCard {
            Field(name, { name = it.take(30) }, "What are you saving for?")
            Spacer(Modifier.height(Sp.m))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Sp.s)) {
                items(GOAL_ICONS) { i ->
                    Text(i, Modifier.clip(TileShape).background(if (i == icon) Blue.copy(alpha = 0.18f) else Fill).tap { icon = i }
                        .padding(10.dp), style = MaterialTheme.typography.titleLarge)
                }
            }
            Spacer(Modifier.height(Sp.m))
            Field(target, { target = it.filter(Char::isDigit).take(9) }, "Target in NPR", keyboard = KeyboardType.Number)
            Spacer(Modifier.height(Sp.m))
            Text("Deadline", style = MaterialTheme.typography.labelMedium, color = Secondary)
            Spacer(Modifier.height(Sp.s))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Sp.s)) {
                items(listOf(0, 3, 6, 12, 24)) { m -> Chip(if (m == 0) "None" else "$m months", months == m) { months = m } }
            }
            Spacer(Modifier.height(Sp.m))
            val t = (target.toLongOrNull() ?: 0) * 100
            val ok = name.isNotBlank() && t > 0
            SmallButton("Create goal", Blue, ok, Modifier.fillMaxWidth()) {
                val deadline = if (months == 0) 0 else Calendar.getInstance().apply { add(Calendar.MONTH, months) }.timeInMillis
                onCreate(SavingsGoal(name = name.trim(), icon = icon, targetPaisa = t, deadlineMs = deadline))
            }
        }
    }
}

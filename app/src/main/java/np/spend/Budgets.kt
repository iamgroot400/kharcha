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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun BudgetsScreen() {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    val scope = rememberCoroutineScope()
    val rows by remember { db.txns().betweenFlow(monthStartOf(0), monthStartOf(1)) }.collectAsState(null)
    val limits by remember { db.budgets().flow() }.collectAsState(emptyList())
    val custom by remember { db.cats().flow() }.collectAsState(emptyList())
    var overall by remember { mutableLongStateOf(Goals.budget(ctx)) }
    var editing by remember { mutableStateOf<String?>(null) } // category being edited, "" = overall, null = none
    var adding by remember { mutableStateOf(false) }
    val totals = spendTotals(rows ?: emptyList())
    val spent = totals.values.sum()
    val uses = budgetUses(totals, limits.associate { it.category to it.limitPaisa })
    val cal = Calendar.getInstance()
    val daysLeft = cal.getActualMaximum(Calendar.DAY_OF_MONTH) - cal.get(Calendar.DAY_OF_MONTH) + 1

    LazyColumn(contentPadding = PaddingValues(start = Sp.l, end = Sp.l, bottom = 110.dp)) {
        item { ScreenTitle("Budgets", "This month") { AddButton { adding = !adding; editing = null } } }

        item { // overall ring
            KCard(Modifier.tap(haptic = false) { editing = if (editing == "") null else "" }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val f = if (overall > 0) spent.toFloat() / overall else 0f
                    Ring(f, if (overall > 0) usageColor(f) else Blue, 92.dp) {
                        Text(if (overall > 0) "${(f * 100).toInt()}%" else "—", style = MaterialTheme.typography.titleLarge, color = Label)
                    }
                    Spacer(Modifier.width(Sp.l))
                    Column(Modifier.weight(1f)) {
                        Text("Monthly budget", style = MaterialTheme.typography.bodySmall, color = Secondary)
                        Text(if (overall > 0) formatNpr(overall) else "Not set", style = MaterialTheme.typography.headlineSmall, color = Label)
                        Spacer(Modifier.height(Sp.xs))
                        Text(when {
                            overall <= 0 -> "Tap to set a limit for the whole month"
                            spent > overall -> "Over by ${formatNpr(spent - overall)}"
                            else -> "${formatNpr(overall - spent)} left · ${formatNpr((overall - spent) / daysLeft)}/day for $daysLeft days"
                        }, style = MaterialTheme.typography.bodySmall, color = if (overall in 1 until spent) Red else Secondary)
                    }
                }
                AnimatedVisibility(editing == "", enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    LimitEditor(overall, onSave = { p -> Goals.save(ctx, p, Goals.targets(ctx)); overall = p; editing = null },
                        onRemove = if (overall > 0) ({ Goals.save(ctx, 0, Goals.targets(ctx)); overall = 0; editing = null }) else null)
                }
            }
        }

        val over = uses.filter { it.fraction >= 1f }
        val near = uses.filter { it.fraction in 0.8f..0.9999f }
        if (over.isNotEmpty() || near.isNotEmpty()) item {
            Spacer(Modifier.height(Sp.m))
            val bad = over.isNotEmpty()
            Row(Modifier.fillMaxWidth().clip(CardShape).background((if (bad) Red else Orange).copy(alpha = 0.12f)).padding(Sp.l),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (bad) "⚠️" else "⏳", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(Sp.m))
                Text(if (bad) "Over budget: ${over.joinToString { it.category }}"
                    else "Close to the limit: ${near.joinToString { it.category }}",
                    style = MaterialTheme.typography.bodyMedium, color = Label)
            }
        }

        item {
            AnimatedVisibility(adding, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                val options = (DEFAULT_CATS.keys + custom.map { it.name }).filter { c -> limits.none { it.category == c } }
                var pick by remember { mutableStateOf<String?>(null) }
                Column {
                    SectionLabel("New Budget")
                    KCard {
                        Text("Category", style = MaterialTheme.typography.labelMedium, color = Secondary)
                        Spacer(Modifier.height(Sp.s))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(Sp.s)) { items(options) { c -> Chip(c, pick == c) { pick = c } } }
                        pick?.let { c ->
                            Spacer(Modifier.height(Sp.m))
                            LimitEditor(0, onSave = { p -> scope.launch { db.budgets().upsert(Budget(c, p)) }; adding = false; pick = null })
                        }
                    }
                }
            }
        }

        item { SectionLabel("Categories") }
        if (uses.isEmpty()) item {
            KCard { EmptyState("🎯", "No category budgets", "Tap + to cap a category, like NPR 8,000 a month for Food.") }
        } else item {
            KCard(padding = 0.dp) {
                uses.forEachIndexed { i, u ->
                    Column(Modifier.fillMaxWidth().tap(haptic = false) { editing = if (editing == u.category) null else u.category }
                        .padding(horizontal = Sp.l, vertical = Sp.m)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CatTile(u.category, 36.dp)
                            Spacer(Modifier.width(Sp.m))
                            Column(Modifier.weight(1f)) {
                                Text(u.category, style = MaterialTheme.typography.titleSmall, color = Label)
                                Text(if (u.left >= 0) "${formatNpr(u.left)} left" else "${formatNpr(-u.left)} over",
                                    style = MaterialTheme.typography.bodySmall, color = if (u.left < 0) Red else Secondary)
                            }
                            Text("${formatNpr(u.spent)} / ${formatNpr(u.limit).removePrefix("NPR ")}",
                                style = MaterialTheme.typography.labelLarge, color = Label)
                        }
                        Spacer(Modifier.height(Sp.s))
                        ProgressLine(u.fraction, usageColor(u.fraction))
                        AnimatedVisibility(editing == u.category, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                            LimitEditor(u.limit,
                                onSave = { p -> scope.launch { db.budgets().upsert(Budget(u.category, p)) }; editing = null },
                                onRemove = { scope.launch { db.budgets().delete(u.category) }; editing = null })
                        }
                    }
                    if (i < uses.lastIndex) Divider(start = 64.dp)
                }
            }
        }
    }
}

/** Amount field with Save (and Remove when there's something to remove). */
@Composable
private fun LimitEditor(current: Long, onSave: (Long) -> Unit, onRemove: (() -> Unit)? = null) {
    var text by remember(current) { mutableStateOf(if (current > 0) (current / 100).toString() else "") }
    val value = text.toLongOrNull() ?: 0
    Column(Modifier.padding(top = Sp.m)) {
        Field(text, { text = it.filter(Char::isDigit).take(9) }, "Monthly limit in NPR", keyboard = KeyboardType.Number)
        Spacer(Modifier.height(Sp.s))
        Row(horizontalArrangement = Arrangement.spacedBy(Sp.s)) {
            onRemove?.let { Text("Remove", Modifier.clip(ControlShape).background(Red.copy(alpha = 0.12f)).tap(onClick = it)
                .padding(horizontal = Sp.l, vertical = 10.dp), style = MaterialTheme.typography.labelLarge, color = Red) }
            Spacer(Modifier.weight(1f))
            Text("Save", Modifier.clip(ControlShape).background(if (value > 0) Blue else Fill).tap(enabled = value > 0) { onSave(value * 100) }
                .padding(horizontal = Sp.xl, vertical = 10.dp), style = MaterialTheme.typography.labelLarge,
                color = if (value > 0) androidx.compose.ui.graphics.Color.White else Secondary)
        }
    }
}

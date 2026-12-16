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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Kinds of holding, with their icon and color. The last two are debts and count against net worth. */
private val KINDS = listOf("Bank" to "🏦", "Wallet" to "📲", "Cash" to "💵", "Shares" to "📈", "Fixed deposit" to "🔒",
    "Gold" to "🪙", "Loan" to "📄", "Credit card" to "💳")
val DEBT_KINDS = setOf("Loan", "Credit card")
private val kindColor = listOf(Color(0xFF2563EB), Color(0xFF16A34A), Color(0xFF84CC16), Color(0xFF8B5CF6), Color(0xFF06B6D4),
    Color(0xFFF59E0B), Color(0xFFEF4444), Color(0xFFEC4899))
private fun colorOfKind(k: String) = kindColor[KINDS.indexOfFirst { it.first == k }.coerceAtLeast(0)]
private fun iconOfKind(k: String) = KINDS.firstOrNull { it.first == k }?.second ?: "•"

/** What you own minus what you owe. */
fun netWorth(assets: List<Asset>): Long = assets.sumOf { if (it.kind in DEBT_KINDS) -it.valuePaisa else it.valuePaisa }

private fun ago(ms: Long): String {
    val d = ((System.currentTimeMillis() - ms) / 86_400_000).toInt()
    return when { d <= 0 -> "Updated today"; d == 1 -> "Updated yesterday"; d < 60 -> "Updated $d days ago"; else -> "Updated ${d / 30} months ago" }
}

@Composable
fun WealthScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    val scope = rememberCoroutineScope()
    val all by remember { db.assets().flow() }.collectAsState(null)
    var adding by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Long?>(null) }
    val list = all ?: return
    val owned = list.filter { it.kind !in DEBT_KINDS }.sumOf { it.valuePaisa }
    val owed = list.filter { it.kind in DEBT_KINDS }.sumOf { it.valuePaisa }

    LazyColumn(contentPadding = PaddingValues(start = Sp.l, end = Sp.l, bottom = 40.dp)) {
        item { BackRow(onBack); ScreenTitle("My Wealth") { AddButton { adding = !adding } } }
        item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(Hero).padding(Sp.xl)) {
                Text("Net worth", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f))
                AnimatedAmount(kotlin.math.abs(owned - owed), MaterialTheme.typography.displaySmall, Color.White,
                    prefix = if (owned < owed) "-" else "")
                Spacer(Modifier.height(Sp.m))
                Row {
                    Column(Modifier.weight(1f)) {
                        Text("You own", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
                        Text(formatNpr(owned), style = MaterialTheme.typography.titleSmall, color = Color(0xFF6EE7A0))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("You owe", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
                        Text(formatNpr(owed), style = MaterialTheme.typography.titleSmall, color = Color(0xFFFF8A80))
                    }
                }
            }
        }
        item {
            AnimatedVisibility(adding, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                NewAsset { a -> scope.launch { db.assets().upsert(a) }; adding = false }
            }
        }
        val byKind = list.filter { it.kind !in DEBT_KINDS }.groupBy { it.kind }.mapValues { e -> e.value.sumOf { it.valuePaisa } }
        if (byKind.values.sum() > 0) item {
            SectionLabel("Where it is")
            KCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Donut(byKind.map { colorOfKind(it.key) to it.value }, 120.dp, 18.dp)
                    Spacer(Modifier.width(Sp.l))
                    Column(verticalArrangement = Arrangement.spacedBy(Sp.s)) {
                        byKind.entries.sortedByDescending { it.value }.forEach { (k, v) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(9.dp).clip(CircleShape).background(colorOfKind(k)))
                                Spacer(Modifier.width(Sp.s))
                                Text(k, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Label)
                                Text("${v * 100 / owned}%", style = MaterialTheme.typography.labelLarge, color = Secondary)
                            }
                        }
                    }
                }
            }
        }
        if (list.isEmpty() && !adding) item {
            Spacer(Modifier.height(Sp.m))
            KCard { EmptyState("🏦", "Nothing added yet", "Tap + to add a bank balance, wallet, shares or a loan. You type the amounts; Kharcha can't read your balances.") }
        }
        listOf(false, true).forEach { debt ->
            val group = list.filter { (it.kind in DEBT_KINDS) == debt }
            if (group.isNotEmpty()) item {
                SectionLabel(if (debt) "Debts" else "Accounts & holdings")
                KCard(padding = 0.dp) {
                    group.forEachIndexed { i, a ->
                        AssetRow(a, open == a.id, onToggle = { open = if (open == a.id) null else a.id },
                            onSave = { v -> scope.launch { db.assets().upsert(a.copy(valuePaisa = v, updatedMs = System.currentTimeMillis())) }; open = null },
                            onDelete = { scope.launch { db.assets().delete(a.id) }; open = null })
                        if (i < group.lastIndex) Divider(start = 68.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AssetRow(a: Asset, expanded: Boolean, onToggle: () -> Unit, onSave: (Long) -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().tap(haptic = false, onClick = onToggle).padding(horizontal = Sp.l, vertical = Sp.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(TileShape).background(colorOfKind(a.kind).copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Text(iconOfKind(a.kind), style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.width(Sp.m))
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.titleSmall, color = Label)
                Text("${a.kind} · ${ago(a.updatedMs)}", style = MaterialTheme.typography.bodySmall, color = Secondary)
            }
            Text((if (a.kind in DEBT_KINDS) "-" else "") + formatNpr(a.valuePaisa), style = MaterialTheme.typography.titleSmall,
                color = if (a.kind in DEBT_KINDS) Red else Label)
        }
        AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            var v by remember { mutableStateOf((a.valuePaisa / 100).toString()) }
            Column(Modifier.padding(top = Sp.m)) {
                Field(v, { v = it.filter(Char::isDigit).take(10) }, "New amount in NPR", keyboard = KeyboardType.Number)
                Spacer(Modifier.height(Sp.s))
                Row {
                    SmallButton("Delete", Red, true, onClick = onDelete)
                    Spacer(Modifier.weight(1f))
                    SmallButton("Update", Blue, v.isNotEmpty()) { onSave((v.toLongOrNull() ?: 0) * 100) }
                }
            }
        }
    }
}

@Composable
private fun NewAsset(onCreate: (Asset) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("Bank") }
    var value by remember { mutableStateOf("") }
    Column {
        Spacer(Modifier.height(Sp.m))
        KCard {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Sp.s)) { items(KINDS) { (k, i) -> Chip("$i $k", kind == k) { kind = k } } }
            Spacer(Modifier.height(Sp.m))
            Field(name, { name = it.take(30) }, if (kind in DEBT_KINDS) "Name, e.g. Bike loan" else "Name, e.g. Global IME savings")
            Spacer(Modifier.height(Sp.m))
            Field(value, { value = it.filter(Char::isDigit).take(10) }, if (kind in DEBT_KINDS) "Amount you owe in NPR" else "Amount in NPR",
                keyboard = KeyboardType.Number)
            Spacer(Modifier.height(Sp.m))
            val v = (value.toLongOrNull() ?: 0) * 100
            SmallButton("Add", Blue, name.isNotBlank() && value.isNotEmpty(), Modifier.fillMaxWidth()) {
                onCreate(Asset(name = name.trim(), kind = kind, valuePaisa = v, updatedMs = System.currentTimeMillis()))
            }
        }
    }
}

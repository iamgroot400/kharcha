package np.spend

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*

private const val ASSISTANT_SYSTEM = """You are Kharcha's money assistant for one person in Nepal.
Answer only from the data below. Amounts are in NPR. Be brief: a few sentences or a short list.
If the data can't answer the question, say so. Never invent payments. Give practical, specific suggestions, not investment advice."""

private val SUGGESTIONS = listOf("Where did most of my money go this month?", "How can I spend less on food?",
    "Am I on track with my budgets?", "Which payments repeat every month?")

/** The AI is usable when a key, https URL and model are set (the backup-reader switch doesn't matter here). */
fun assistantReady(ctx: Context) =
    AiSettings.key(ctx).isNotBlank() && AiSettings.baseUrl(ctx).startsWith("https://") && AiSettings.model(ctx).isNotBlank()

private val ymd = SimpleDateFormat("yyyy-MM-dd", Locale.US)

/** Plain-text summary of the last 3 months: the only data the assistant sees. */
fun financeContext(rows: List<Txn>, budgets: List<Budget>, goals: List<SavingsGoal>, assets: List<Asset>, now: Long = System.currentTimeMillis()): String =
    buildString {
        appendLine("Today: ${ymd.format(Date(now))}")
        val b = monthBounds(3, now)
        b.dropLast(1).forEachIndexed { i, from ->
            val m = rows.filter { it.timeMs >= from && it.timeMs < b[i + 1] }
            appendLine("Month ${SimpleDateFormat("MMMM yyyy", Locale.US).format(Date(from))}: income ${formatRs(m.filter { it.isIncome() }.sumOf { it.amountPaisa })}, " +
                "spent ${formatRs(m.filter { it.isSpend() }.sumOf { it.amountPaisa })}; by category: " +
                spendTotals(m).entries.sortedByDescending { it.value }.joinToString { "${it.key} ${formatRs(it.value)}" })
        }
        if (budgets.isNotEmpty()) appendLine("Monthly budgets: " + budgets.joinToString { "${it.category} ${formatRs(it.limitPaisa)}" })
        if (goals.isNotEmpty()) appendLine("Savings goals: " + goals.joinToString { "${it.name} ${formatRs(it.savedPaisa)} of ${formatRs(it.targetPaisa)}" })
        if (assets.isNotEmpty()) appendLine("Net worth: ${formatRs(netWorth(assets))}")
        val rec = findRecurring(rows, now)
        if (rec.isNotEmpty()) appendLine("Recurring: " + rec.joinToString { "${it.payee} about ${formatRs(it.amountPaisa)} next ${ymd.format(Date(it.nextMs))}" })
        appendLine("Payments (newest first, date | in/out | amount | payee | category | note):")
        rows.filter { !it.unreadable && it.timeMs >= b.first() }.sortedByDescending { it.timeMs }.take(150).forEach {
            appendLine("${ymd.format(Date(it.timeMs))} | ${if (it.isCredit) "in" else "out"} | ${formatRs(it.amountPaisa)} | ${it.payee} | ${it.category} | ${it.note}")
        }
    }

@Composable
fun AssistantScreen(onBack: () -> Unit, onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    val scope = rememberCoroutineScope()
    val chat = remember { mutableStateListOf<Pair<String, String>>() } // kept in memory only
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val ready = remember { assistantReady(ctx) }
    LaunchedEffect(chat.size, busy) { if (chat.isNotEmpty()) list.animateScrollToItem(chat.size + 1) }

    fun send(q: String) {
        if (q.isBlank() || busy) return
        chat += "user" to q.trim(); input = ""; busy = true
        scope.launch {
            val answer = try {
                withContext(Dispatchers.IO) {
                    val rows = db.txns().between(monthStartOf(-6), monthStartOf(1))
                    val system = ASSISTANT_SYSTEM + "\n\n" + financeContext(rows, db.budgets().flow().first(), db.goals().flow().first(), db.assets().flow().first())
                    aiChat(ctx, system, chat.toList()).trim().ifBlank { "The AI sent an empty reply. Try again." }
                }
            } catch (e: IOException) { "Couldn't reach ${AiSettings.provider(ctx)}. Check your internet and try again." }
              catch (e: AiHttpError) { "${AiSettings.provider(ctx)} said HTTP ${e.code}. Check your key and model in Settings → AI." }
              catch (e: Exception) { "Something went wrong: ${e.message}" }
            chat += "assistant" to answer; busy = false
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(start = Sp.l, end = Sp.l, bottom = Sp.l)) {
            item {
                BackRow(onBack); ScreenTitle("Assistant")
                if (!ready) {
                    KCard { EmptyState("✨", "Connect an AI first", "The assistant uses the AI provider and key from Settings → AI backup reader. Any provider works, free or paid.") }
                    Spacer(Modifier.height(Sp.m))
                    SmallButton("Open Settings", Blue, true, Modifier.fillMaxWidth(), onOpenSettings)
                } else Text("Your question and a summary of your last 3 months (payees, amounts, categories, notes, budgets, goals) " +
                    "are sent to ${AiSettings.provider(ctx)}. Nothing is saved after you leave this screen.",
                    style = MaterialTheme.typography.bodySmall, color = Secondary)
            }
            items(chat.size) { i ->
                val (role, text) = chat[i]
                val me = role == "user"
                Row(Modifier.fillMaxWidth().padding(top = Sp.m), horizontalArrangement = if (me) Arrangement.End else Arrangement.Start) {
                    Text(text, Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).background(if (me) Blue else Surface)
                        .padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = if (me) Color.White else Label)
                }
            }
            item { if (busy) Text("Thinking…", Modifier.padding(top = Sp.m), style = MaterialTheme.typography.bodySmall, color = Secondary) }
        }
        if (ready) {
            if (chat.isEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = Sp.l), horizontalArrangement = Arrangement.spacedBy(Sp.s)) {
                items(SUGGESTIONS) { s -> Chip(s, false) { send(s) } }
            }
            Row(Modifier.padding(Sp.l), verticalAlignment = Alignment.CenterVertically) {
                Field(input, { input = it.take(500) }, "Ask about your money", Modifier.weight(1f))
                Spacer(Modifier.width(Sp.s))
                SmallButton("Send", Blue, input.isNotBlank() && !busy) { send(input) }
            }
        }
    }
}

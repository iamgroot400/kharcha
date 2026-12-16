package np.spend

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*

/** Tapping a payment anywhere calls this; the app shell shows the details sheet. */
val LocalOpenTxn = staticCompositionLocalOf<(Txn) -> Unit> { {} }

private val fullDate = SimpleDateFormat("EEEE, d MMMM yyyy · h:mm a", Locale.getDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TxnDetailSheet(id: Long, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    // Live, so an edit in the form shows up here at once; null after a delete closes the sheet.
    val t by remember(id) { db.txns().byIdFlow(id) }.collectAsState(null)
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(t) { if (t != null) seen = true else if (seen) onClose() }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Grouped) {
        val txn = t ?: return@ModalBottomSheet
        val same by remember(txn.payee) { if (txn.payee.isBlank()) kotlinx.coroutines.flow.flowOf(emptyList()) else db.txns().search(txn.payee) }
            .collectAsState(emptyList())
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Sp.l).padding(bottom = Sp.xxl),
            horizontalAlignment = Alignment.CenterHorizontally) {
            CatTile(txn.category, 64.dp)
            Spacer(Modifier.height(Sp.m))
            Text(txn.payee.ifBlank { txn.note.ifBlank { sourceLabel(txn.source) } }, style = MaterialTheme.typography.titleLarge,
                color = Label, textAlign = TextAlign.Center)
            Text((if (txn.isCredit) "+" else "-") + formatRs(txn.amountPaisa).replace("Rs ", "NPR "),
                style = MaterialTheme.typography.displaySmall,
                color = when { txn.category == TRANSFER -> Secondary; txn.isCredit -> Green; else -> Label })
            Text(fullDate.format(Date(txn.timeMs)), style = MaterialTheme.typography.bodySmall, color = Secondary)
            Spacer(Modifier.height(Sp.xl))
            KCard(padding = 0.dp) {
                val rows = listOf(
                    "Category" to txn.category,
                    "Type" to when { txn.category == TRANSFER -> "Self transfer"; txn.isCredit -> "Money in"; else -> "Money out" },
                    "From" to sourceLabel(txn.source),
                    "Note" to txn.note.ifBlank { "—" },
                )
                rows.forEachIndexed { i, (k, v) ->
                    Row(Modifier.padding(horizontal = Sp.l, vertical = 14.dp)) {
                        Text(k, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Secondary)
                        Text(v, style = MaterialTheme.typography.bodyMedium, color = Label, textAlign = TextAlign.End)
                    }
                    if (i < rows.lastIndex) Divider(start = Sp.l)
                }
            }
            val others = same.filter { normalizePayee(it.payee) == normalizePayee(txn.payee) && !it.unreadable }
            if (others.size > 1) {
                Spacer(Modifier.height(Sp.m))
                KCard {
                    Text("You've paid ${txn.payee} ${others.size} times", style = MaterialTheme.typography.titleSmall, color = Label)
                    Text("${formatNpr(others.filter { !it.isCredit }.sumOf { it.amountPaisa })} in total since ${
                        SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(Date(others.minOf { it.timeMs }))}",
                        style = MaterialTheme.typography.bodySmall, color = Secondary)
                }
            }
            if (txn.raw.isNotBlank() && txn.source != "manual") {
                Spacer(Modifier.height(Sp.m))
                KCard {
                    Text("Original message", style = MaterialTheme.typography.labelMedium, color = Secondary)
                    Spacer(Modifier.height(Sp.xs))
                    Text(txn.raw, style = MaterialTheme.typography.bodySmall, color = Label)
                }
            }
            Spacer(Modifier.height(Sp.l))
            Text("Edit", Modifier.fillMaxWidth().clip(ControlShape).background(Blue).tap {
                ctx.startActivity(NoteActivity.intent(ctx, txn.id))
            }.padding(vertical = 14.dp), style = MaterialTheme.typography.labelLarge, color = Color.White, textAlign = TextAlign.Center)
        }
    }
}

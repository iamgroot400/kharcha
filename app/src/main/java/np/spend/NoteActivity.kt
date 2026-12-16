package np.spend

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Sheet for one payment: note + category. Opened from the popup, a list row, or "+" (new manual entry). */
class NoteActivity : ComponentActivity() {
    companion object {
        private const val ID = "txn"
        fun intent(ctx: Context, id: Long) = Intent(ctx, NoteActivity::class.java).putExtra(ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        /** Add spending by hand (cash, or anything Kharcha didn't see). */
        fun newEntry(ctx: Context) = Intent(ctx, NoteActivity::class.java)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra(ID, -1)
        val db = AppDb.get(this)
        val blank = Txn(source = "manual", timeMs = System.currentTimeMillis(), amountPaisa = 0, payee = "",
            isCredit = false, category = OTHER, raw = "", reviewed = true)
        setContent {
            KharchaTheme {
                var txn by remember { mutableStateOf<Txn?>(if (id < 0) blank else null) }
                if (id >= 0) LaunchedEffect(id) { txn = db.txns().byId(id) ?: run { finish(); null } }
                val custom by remember { db.cats().flow() }.collectAsState(emptyList())
                txn?.let { t -> NoteForm(t, custom.map { it.name }, isNew = id < 0, onCancel = ::finish,
                    onDelete = { lifecycleScope.launch {
                        db.txns().delete(t.id); PaymentPrompt.dismiss(this@NoteActivity, t.id); Cloud.kick(this@NoteActivity); finish()
                    } }) { edited ->
                    lifecycleScope.launch {
                        val cat = edited.category
                        if (cat != TRANSFER && cat !in DEFAULT_CATS && cat !in INCOME_CATS && custom.none { it.name == cat })
                            db.cats().upsert(Cat(cat, Kind.OTHER))
                        if (id < 0) db.txns().insert(edited)
                        else {
                            db.txns().update(edited.copy(reviewed = true))
                            PaymentPrompt.dismiss(this@NoteActivity, t.id)
                        }
                        if (edited.payee.isNotBlank()) db.rules().upsert(Rule(ruleKey(edited.payee, edited.isCredit), cat))
                        // Marking one half of a self transfer also marks the other half (bank out → wallet in), if Kharcha saw it.
                        if (cat == TRANSFER) {
                            val near = db.txns().recent(edited.timeMs - 10 * 60_000L).filter { it.id != edited.id && it.category != TRANSFER }
                            isOwnTransfer(edited.event(), near.map { it.event() })?.let { pe ->
                                near.first { it.event() == pe }.let { db.txns().update(it.copy(category = TRANSFER, reviewed = true)) }
                            }
                        }
                        Cloud.kick(this@NoteActivity)
                        finish()
                    }
                } }
            }
        }
    }
}

private enum class Dir(val label: String) { OUT("Money out"), IN("Money in"), SELF("Self transfer") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteForm(t: Txn, custom: List<String>, isNew: Boolean, onCancel: () -> Unit, onDelete: () -> Unit, onSave: (Txn) -> Unit) {
    var amount by remember { mutableStateOf(if (isNew) "" else java.math.BigDecimal(t.amountPaisa).movePointLeft(2).stripTrailingZeros().toPlainString()) }
    var payee by remember { mutableStateOf(t.payee) }
    var note by remember { mutableStateOf(t.note) }
    var dir by remember { mutableStateOf(when { t.category == TRANSFER -> Dir.SELF; t.isCredit -> Dir.IN; else -> Dir.OUT }) }
    var cat by remember { mutableStateOf(t.category) }
    var newCat by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val paisa = parseAmount("Rs " + amount.trim())
    val options = when (dir) {
        Dir.OUT -> (DEFAULT_CATS.keys + custom).distinct()
        Dir.IN -> (INCOME_CATS + custom).distinct()
        Dir.SELF -> emptyList()
    }
    // Switching direction drops a category that doesn't belong there (e.g. "Salary" on money out).
    val chosen = when { dir == Dir.SELF -> TRANSFER; adding -> newCat.trim(); cat in options -> cat
        dir == Dir.IN -> OTHER_INCOME; else -> OTHER }
    val ok = chosen.isNotBlank() && paisa != null && paisa > 0

    Column(Modifier.background(Color.White).padding(24.dp).widthIn(min = 300.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (isNew) "New Entry" else "Edit", style = MaterialTheme.typography.headlineSmall)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Fill).padding(3.dp)) {
            Dir.entries.forEach { d ->
                Text(d.label, Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (d == dir) Color.White else Color.Transparent)
                    .clickable { dir = d; adding = false }.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium, color = Label, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Field(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, "Amount (Rs)",
            if (isNew) Modifier.focusRequester(focus) else Modifier, MaterialTheme.typography.headlineMedium, KeyboardType.Decimal)
        Field(payee, { payee = it }, when (dir) { Dir.OUT -> "Paid to (shop, person)"; Dir.IN -> "From (employer, person)"; Dir.SELF -> "Which account (optional)" })
        Field(note, { note = it }, if (dir == Dir.SELF) "Note (optional)" else "What was this for?", if (isNew) Modifier else Modifier.focusRequester(focus))
        if (dir == Dir.SELF) Text("Moving money between your own accounts. It won't count as spending or income.",
            style = MaterialTheme.typography.bodySmall, color = Secondary)
        else {
            Text("CATEGORY", style = MaterialTheme.typography.labelMedium, color = Secondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { c -> Pill(c, !adding && chosen == c) { cat = c; adding = false } }
                Pill("+ New", adding) { adding = true }
            }
            if (adding) Field(newCat, { newCat = it.take(24) }, "Category name, e.g. Gym")
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            if (!isNew) TextButton({ if (confirmDelete) onDelete() else confirmDelete = true }) {
                Text(if (confirmDelete) "Tap again to delete" else "Delete", color = Red)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onCancel) { Text(if (isNew) "Cancel" else "Later") }
            Button({ onSave(t.copy(note = note.trim(), category = chosen, payee = payee.trim(), amountPaisa = paisa!!,
                isCredit = dir == Dir.IN || (dir == Dir.SELF && t.isCredit))) },
                enabled = ok, shape = RoundedCornerShape(12.dp)) { Text("Save") }
        }
    }
}

@Composable
private fun Pill(text: String, on: Boolean, onClick: () -> Unit) =
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(if (on) Blue else Fill).clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp), color = if (on) Color.White else Label,
        style = MaterialTheme.typography.labelLarge)

@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier,
          style: TextStyle = MaterialTheme.typography.bodyLarge, keyboard: KeyboardType = KeyboardType.Text, secret: Boolean = false) =
    BasicTextField(value, onChange, singleLine = true, textStyle = style, cursorBrush = SolidColor(Blue),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Fill).padding(horizontal = 14.dp, vertical = 11.dp),
        decorationBox = { inner ->
            if (value.isEmpty()) Text(hint, style = style, color = Secondary)
            inner()
        })

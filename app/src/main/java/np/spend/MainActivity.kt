package np.spend

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        WeeklyWorker.schedule(this)
        Cloud.kick(this)
        setContent { KharchaTheme { App() } }
    }
}

private fun monthStart(offset: Int): Long = Calendar.getInstance().apply {
    set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); add(Calendar.MONTH, offset)
}.timeInMillis

private val monthName = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
private val day = SimpleDateFormat("d MMM", Locale.getDefault())
private val CardShape = RoundedCornerShape(14.dp)

@Composable
private fun App() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize()) {
        GlassBackground()
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
            when (tab) {
                0 -> Month(offset = 0, title = "This Month")
                1 -> History()
                else -> SettingsTab()
            }
        }
        if (tab == 0) Text("+", Modifier.align(Alignment.BottomEnd).navigationBarsPadding()
            .padding(end = 20.dp, bottom = 84.dp).size(56.dp).clip(CircleShape).background(Blue)
            .clickable { ctx.startActivity(NoteActivity.newEntry(ctx)) }.wrapContentHeight(),
            color = Color.White, fontSize = 30.sp, textAlign = TextAlign.Center)
        TabBar(tab, Modifier.align(Alignment.BottomCenter)) { tab = it }
    }
}

/** Floating glass capsule, like iOS 26's tab bar. */
@Composable
private fun TabBar(tab: Int, modifier: Modifier, onTab: (Int) -> Unit) {
    Row(modifier.navigationBarsPadding().padding(bottom = 10.dp).glass(30.dp, alpha = 0.92f).padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("Month", "History", "Settings").forEachIndexed { i, name ->
            val on = tab == i
            Text(name, Modifier.clip(RoundedCornerShape(25.dp))
                .background(if (on) Blue.copy(alpha = 0.12f) else Color.Transparent)
                .clickable { onTab(i) }.padding(horizontal = 22.dp, vertical = 11.dp),
                color = if (on) Blue else Label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun LargeTitle(title: String, subtitle: String? = null) = Column(Modifier.padding(top = 20.dp, bottom = 12.dp, start = 4.dp)) {
    subtitle?.let { Text(it.uppercase(), style = MaterialTheme.typography.labelMedium, color = Secondary) }
    Text(title, style = MaterialTheme.typography.headlineLarge)
}

@Composable
private fun SectionHeader(text: String) =
    Text(text.uppercase(), Modifier.padding(start = 16.dp, top = 22.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelMedium, color = Secondary)

@Composable
private fun Month(offset: Int, title: String?, query: String = "") {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    val from = monthStart(offset)
    val rows by remember(from) { db.txns().betweenFlow(from, monthStart(offset + 1)) }.collectAsState(emptyList())
    val cats by remember { db.cats().flow() }.collectAsState(emptyList())
    val custom = cats.associate { it.name to it.kind }
    val totals = spendTotals(rows)
    val inbox = title != null

    val needsNote = rows.filter { !it.reviewed && !it.unreadable }
    val unreadable = rows.filter { it.unreadable }
    val shown = rows.filter { !it.unreadable && (query.isBlank() ||
        it.note.contains(query, true) || it.payee.contains(query, true) || it.category.contains(query, true)) }
    var showRaw by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(bottom = 160.dp)) {
        if (title != null) item { LargeTitle(title, monthName.format(Date(from))) }
        if (inbox) item { SetupCard() }
        item { Summary(totals, custom, if (inbox) Goals.budget(ctx) else 0, Goals.targets(ctx), incomeTotal(rows), transferTotal(rows)) }
        if (inbox && needsNote.isNotEmpty()) {
            item { SectionHeader("Needs a note") }
            group(needsNote) { t, shape, last -> TxnRow(t, shape, last) }
        }
        if (inbox && unreadable.isNotEmpty()) {
            item { SectionHeader("Couldn't read") }
            item {
                Row(Modifier.fillMaxWidth().clip(CardShape).background(Color.White)
                    .clickable { showRaw = !showRaw }.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${unreadable.size} message${if (unreadable.size == 1) "" else "s"}", style = MaterialTheme.typography.bodyLarge)
                    Text(if (showRaw) "Hide" else "Show", style = MaterialTheme.typography.bodyLarge, color = Blue)
                }
            }
            if (showRaw) group(unreadable) { t, shape, last ->
                Column(Modifier.fillMaxWidth().padding(top = if (t == unreadable.first()) 8.dp else 0.dp)
                    .clip(shape).background(Color.White)) {
                    Text(t.raw, Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = Secondary)
                    if (!last) HorizontalDivider(Modifier.padding(start = 16.dp), 0.5.dp, Separator)
                }
            }
        }
        item { SectionHeader("Payments") }
        if (shown.isEmpty()) item {
            Text(if (query.isBlank()) "No payments yet. They'll show up as you pay, or tap + to add one." else "No matches.",
                Modifier.fillMaxWidth().clip(CardShape).background(Color.White).padding(16.dp),
                style = MaterialTheme.typography.bodyMedium, color = Secondary)
        }
        group(shown) { t, shape, last -> TxnRow(t, shape, last) }
    }
}

/** Emits [list] as one rounded white card, row by row. */
private fun <T> LazyListScope.group(list: List<T>, row: @Composable (T, Shape, Boolean) -> Unit) =
    itemsIndexed(list) { i, t -> row(t, groupShape(i, list.size), i == list.lastIndex) }

/** Glass card: total (vs budget), a stacked bar by category, each category's share, and Needs/Wants/Other vs goal. */
@Composable
private fun Summary(totals: Map<String, Long>, custom: Map<String, Kind>, budget: Long, targets: Map<Kind, Int>, income: Long, moved: Long) {
    val all = totals.values.sum()
    val sorted = totals.entries.filter { it.value > 0 }.sortedByDescending { it.value }
    val kinds = kindTotals(totals, custom)
    val over = overTarget(kinds, targets)
    Column(Modifier.fillMaxWidth().glass().padding(20.dp)) {
        Text("Spent", style = MaterialTheme.typography.bodySmall, color = Secondary)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(formatRs(all), style = MaterialTheme.typography.displayMedium)
            if (budget > 0) Text("  of ${formatRs(budget)}", Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium, color = if (all > budget) Red else Secondary)
        }
        if (budget > 0) Text(if (all > budget) "${formatRs(all - budget)} over budget" else "${formatRs(budget - all)} left this month",
            style = MaterialTheme.typography.bodySmall, color = if (all > budget) Red else Secondary)
        if (income > 0 || moved > 0) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Fill).padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                Flow("Money in", "+" + formatRs(income), Green)
                Flow("Spent", formatRs(all), Label)
                Flow(if (income >= all) "Saved" else "Overspent", formatRs(kotlin.math.abs(income - all)), if (income >= all) Green else Red)
            }
            if (moved > 0) Text("⇄ ${formatRs(moved)} moved between your own accounts (not counted)",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = Secondary)
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Fill),
            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            sorted.forEach { (cat, amt) -> Box(Modifier.weight(amt.toFloat()).fillMaxHeight().background(colorFor(cat))) }
        }
        Spacer(Modifier.height(10.dp))
        if (sorted.isEmpty()) Text("Your categories will appear here.", style = MaterialTheme.typography.bodySmall, color = Secondary)
        sorted.forEach { (cat, amt) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(colorFor(cat)))
                Spacer(Modifier.width(10.dp))
                Text(cat, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text("${amt * 100 / all}%", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodySmall, color = Secondary)
                Text(formatRs(amt), style = MaterialTheme.typography.titleSmall)
            }
        }
        if (all > 0) {
            HorizontalDivider(Modifier.padding(vertical = 10.dp), 0.5.dp, Separator)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Kind.entries.forEach { k ->
                    Column {
                        Text(kindName(k), style = MaterialTheme.typography.bodySmall, color = Secondary)
                        Text("${(kinds[k] ?: 0) * 100 / all}% / ${targets[k]}%", style = MaterialTheme.typography.titleSmall,
                            color = if (k in over) Red else Label)
                    }
                }
            }
        }
    }
}

@Composable
private fun Flow(label: String, value: String, color: Color) = Column {
    Text(label, style = MaterialTheme.typography.bodySmall, color = Secondary)
    Text(value, style = MaterialTheme.typography.titleSmall, color = color)
}

@Composable
private fun TxnRow(t: Txn, shape: Shape, last: Boolean) {
    val ctx = LocalContext.current
    val tint = colorFor(t.category)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color.White)
        .clickable { ctx.startActivity(NoteActivity.intent(ctx, t.id)) }) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Text(if (t.category == TRANSFER) "⇄" else t.category.take(1).uppercase(), style = MaterialTheme.typography.labelLarge, color = tint)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.payee.ifBlank { t.note.ifBlank { sourceName(t.source) } }, style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(day.format(Date(t.timeMs)), t.category, t.note.takeIf { t.payee.isNotBlank() } ?: "")
                    .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text((if (t.isCredit) "+" else "") + formatRs(t.amountPaisa), style = MaterialTheme.typography.titleMedium,
                color = when { t.category == TRANSFER -> Secondary; t.isCredit -> Green; else -> Label })
        }
        if (!last) HorizontalDivider(Modifier.padding(start = 64.dp), 0.5.dp, Separator)
    }
}

private fun sourceName(s: String) = when (s) {
    "esewa" -> "eSewa"; "khalti" -> "Khalti"; "globalime" -> "Global IME"; "garima" -> "Garima Bank"; "manual" -> "Cash"; else -> s
}

@Composable
private fun History() {
    var offset by remember { mutableIntStateOf(-1) }
    var query by remember { mutableStateOf("") }
    Column {
        LargeTitle("History")
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ offset-- }) { Text("‹ Previous", color = Blue) }
            Text(monthName.format(Date(monthStart(offset))), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center)
            TextButton({ offset++ }, enabled = offset < 0) { Text("Next ›", color = if (offset < 0) Blue else Secondary) }
        }
        Field(query, { query = it }, "Search notes, payees, categories")
        Spacer(Modifier.height(8.dp))
        Month(offset, title = null, query = query)
    }
}

/** Shown until the permissions automatic tracking needs are on. */
@Composable
private fun SetupCard() {
    val (granted, listenerOn, askPerms, openListener) = permissionState()
    if (granted && listenerOn) return
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(CardShape).background(Color.White).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Turn on automatic tracking", style = MaterialTheme.typography.titleMedium)
        Text("Kharcha reads your bank and wallet alerts on this phone to log payments for you.",
            style = MaterialTheme.typography.bodyMedium, color = Secondary)
        if (!granted) PrimaryButton("Allow SMS & Notifications", askPerms)
        if (!listenerOn) PrimaryButton("Allow Notification Access", openListener)
    }
}

private data class Perms(val granted: Boolean, val listenerOn: Boolean, val ask: () -> Unit, val openListener: () -> Unit)

@Composable
private fun permissionState(): Perms {
    val ctx = LocalContext.current
    val perms = remember { buildList {
        add(Manifest.permission.RECEIVE_SMS)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    } }
    var granted by remember { mutableStateOf(true) }
    var listenerOn by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        granted = perms.all { ctx.checkSelfPermission(it) == 0 }
        listenerOn = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
        onPauseOrDispose {}
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = perms.all { p -> ctx.checkSelfPermission(p) == 0 }
    }
    return Perms(granted, listenerOn, { launcher.launch(perms.toTypedArray()) },
        { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit, enabled: Boolean = true) =
    Button(onClick, Modifier.fillMaxWidth(), enabled = enabled, shape = RoundedCornerShape(12.dp)) { Text(text) }

@Composable
private fun SettingsTab() = Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 120.dp)) {
    LargeTitle("Settings")
    SectionHeader("Budget & goals")
    Card { GoalsScreen() }
    SectionHeader("Categories")
    Card { CategoriesScreen() }
    SectionHeader("Automatic tracking")
    Card { TrackingScreen() }
    SectionHeader("Cloud backup")
    Card { CloudScreen() }
    SectionHeader("AI backup reader")
    Card { AiSettingsScreen() }
    SectionHeader("About")
    Card { AboutScreen() }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(CardShape).background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)

@Composable
private fun Footnote(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = Secondary)

@Composable
private fun SettingRow(label: String, value: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        value()
    }

@Composable
private fun GoalsScreen() {
    val ctx = LocalContext.current
    var budget by remember { mutableStateOf(Goals.budget(ctx).takeIf { it > 0 }?.let { (it / 100).toString() } ?: "") }
    val pct = remember { Goals.targets(ctx).mapValues { mutableStateOf(it.value.toString()) } }
    var msg by remember { mutableStateOf("") }
    val nums = pct.mapValues { it.value.value.toIntOrNull() ?: -1 }
    val valid = nums.values.all { it in 0..100 } && nums.values.sum() == 100
    SettingRow("Monthly budget (Rs)") {
        Box(Modifier.width(140.dp)) { Field(budget, { budget = it.filter(Char::isDigit).take(9); msg = "" }, "None", keyboard = KeyboardType.Number) }
    }
    Kind.entries.forEach { k ->
        SettingRow("${kindName(k)} goal (%)") {
            Box(Modifier.width(80.dp)) { Field(pct.getValue(k).value, { pct.getValue(k).value = it.filter(Char::isDigit).take(3); msg = "" }, "0",
                keyboard = KeyboardType.Number) }
        }
    }
    PrimaryButton("Save", {
        Goals.save(ctx, (budget.toLongOrNull() ?: 0) * 100, nums)
        msg = "Saved."
    }, enabled = valid)
    Footnote(msg.ifBlank { if (valid) "Needs are rent, groceries, bills. Wants are food out, shopping, fun. A common habit is 50 / 30 / 20."
        else "The three goals must add up to 100%." })
}

@Composable
private fun CategoriesScreen() {
    val ctx = LocalContext.current
    val db = remember { AppDb.get(ctx) }
    val scope = rememberCoroutineScope()
    val custom by remember { db.cats().flow() }.collectAsState(emptyList())
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(Kind.WANT) }
    Footnote("Built in: " + DEFAULT_CATS.keys.joinToString(", "))
    custom.forEach { c ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(colorFor(c.name)))
            Spacer(Modifier.width(10.dp))
            Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            KindPicker(c.kind) { k -> scope.launch { db.cats().upsert(c.copy(kind = k)) } }
            TextButton({ scope.launch { db.cats().delete(c.name) } }) { Text("Remove", color = Red) }
        }
    }
    Field(name, { name = it.take(24) }, "New category, e.g. Gym")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Counts as", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        KindPicker(kind) { kind = it }
    }
    val n = name.trim()
    PrimaryButton("Add Category", {
        scope.launch { db.cats().upsert(Cat(n, kind)); name = "" }
    }, enabled = n.isNotEmpty() && n != TRANSFER && n !in DEFAULT_CATS && custom.none { it.name.equals(n, true) })
    Footnote("Removing a category keeps its payments; they still show under that name.")
}

/** iOS-style segmented control. */
@Composable
private fun KindPicker(kind: Kind, onPick: (Kind) -> Unit) =
    Row(Modifier.clip(RoundedCornerShape(9.dp)).background(Fill).padding(2.dp)) {
        Kind.entries.forEach { k ->
            Text(kindName(k), Modifier.clip(RoundedCornerShape(7.dp)).background(if (k == kind) Color.White else Color.Transparent)
                .clickable { onPick(k) }.padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelMedium, color = Label)
        }
    }

@Composable
private fun TrackingScreen() {
    val (granted, listenerOn, askPerms, openListener) = permissionState()
    SettingRow("Read bank SMS") { Text(if (granted) "On" else "Off", color = if (granted) Green else Secondary) }
    SettingRow("Read wallet notifications") { Text(if (listenerOn) "On" else "Off", color = if (listenerOn) Green else Secondary) }
    if (!granted) PrimaryButton("Allow SMS & Notifications", askPerms)
    if (!listenerOn) PrimaryButton("Allow Notification Access", openListener)
    Footnote("Reads Global IME (SMS and Global Smart Plus app) and Garima Bikas Bank SMS, and eSewa and Khalti notifications. Anything it can't read shows under Couldn't read.")
}

@Composable
private fun AboutScreen() {
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }
    SettingRow("Version") { Text(version ?: "?", color = Secondary) }
    SettingRow("License") { Text("GPL-3.0, open source", color = Secondary) }
    Footnote("Everything stays on this phone unless you turn on cloud backup or AI.")
}

@Composable
private fun AiSettingsScreen() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(AiSettings.on(ctx)) }
    var provider by remember { mutableStateOf(AiSettings.provider(ctx)) }
    var url by remember { mutableStateOf(AiSettings.baseUrl(ctx)) }
    var model by remember { mutableStateOf(AiSettings.model(ctx)) }
    var key by remember { mutableStateOf(AiSettings.key(ctx)) }
    var saved by remember { mutableStateOf(false) }
    val error = remember(saved) { AiSettings.lastError(ctx) }
    SettingRow("Read unknown messages with AI") {
        Switch(on, { on = it; saved = false }, colors = SwitchDefaults.colors(checkedTrackColor = Green,
            checkedThumbColor = Color.White, checkedBorderColor = Green))
    }
    Footnote("AI service")
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AI_PROVIDERS.forEach { p ->
            val sel = p.name == provider
            Text(p.name, Modifier.clip(RoundedCornerShape(10.dp)).background(if (sel) Blue else Fill)
                .clickable { provider = p.name; url = p.baseUrl; model = p.model; saved = false }
                .padding(horizontal = 12.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelMedium, color = if (sel) Color.White else Label)
        }
    }
    Field(url, { url = it; saved = false }, "API address (https://…/v1)")
    Field(model, { model = it; saved = false }, "Model name")
    Field(key, { key = it; saved = false }, "API key", secret = true)
    PrimaryButton("Save", {
        AiSettings.save(ctx, on, provider, url, model, key)
        if (AiSettings.enabled(ctx)) AiWorker.enqueue(ctx) // also retries messages already waiting
        saved = true
    })
    val keyPage = AI_PROVIDERS.firstOrNull { it.name == provider }?.keyPage ?: ""
    Footnote(when {
        error.isNotBlank() -> "Last try failed: $error. Check the key, model and address."
        saved && AiSettings.enabled(ctx) -> "AI backup is on with $provider."
        saved && on -> "Not on yet: add a key, a model and an https address."
        saved -> "AI backup is off."
        else -> "Optional and off by default. Use any AI you have a key for, free or paid (get one at $keyPage). " +
            "Only messages Kharcha couldn't read are sent, and every answer is checked against the message before it's saved."
    })
}

@Composable
private fun CloudScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var signedIn by remember { mutableStateOf(Cloud.signedIn(ctx)) }
    var email by remember { mutableStateOf(Cloud.email(ctx)) }
    var password by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    if (!Cloud.configured) { Footnote("Cloud backup isn't set up in this build. See README."); return }
    fun run(action: (Context) -> String?) = scope.launch {
        busy = true
        msg = withContext(Dispatchers.IO) { action(ctx) } ?: "Signed in. Syncing your payments."
        signedIn = Cloud.signedIn(ctx); password = ""; busy = false
    }
    if (signedIn) {
        SettingRow("Signed in") { Text(Cloud.email(ctx), color = Secondary) }
        PrimaryButton("Sync Now", { Cloud.kick(ctx); msg = "Syncing…" })
        TextButton({ Cloud.signOut(ctx); signedIn = false; msg = "Signed out. Data on this phone is kept." },
            Modifier.fillMaxWidth()) { Text("Sign Out", color = Red) }
        Footnote(msg.ifBlank { "Payments, notes and categories copy to your Supabase project when you're online. Only your login can read them." })
    } else {
        Field(email, { email = it }, "Email", keyboard = KeyboardType.Email)
        Field(password, { password = it }, "Password", secret = true)
        PrimaryButton("Sign In", { run { Cloud.signIn(it, email, password) } }, enabled = !busy)
        TextButton({ run { Cloud.signUp(it, email, password) } }, Modifier.fillMaxWidth(), enabled = !busy) {
            Text("Create Account", color = Blue)
        }
        Footnote(msg.ifBlank { "See your spending online. Kharcha keeps working offline and catches up later." })
    }
}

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
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.saveable.rememberSaveable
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


private val tabs = listOf("Home" to NavIcon.HOME, "Transactions" to NavIcon.LIST, "Analytics" to NavIcon.CHART,
    "Budgets" to NavIcon.BUDGET, "More" to NavIcon.MORE)

@Composable
private fun App() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var more by rememberSaveable { mutableStateOf<String?>(null) } // page opened from the More tab
    var detail by remember { mutableStateOf<Long?>(null) }
    BackHandler(tab != 0 || more != null) { if (more != null) more = null else tab = 0 }
    detail?.let { TxnDetailSheet(it) { detail = null } }
    CompositionLocalProvider(LocalOpenTxn provides { t: Txn -> detail = t.id }) {
    Column(Modifier.fillMaxSize().background(Grouped)) {
        AnimatedContent(tab, Modifier.weight(1f).statusBarsPadding(), label = "tab", transitionSpec = {
            // A short fade with a small slide toward the tab you picked.
            val dir = if (targetState > initialState) 1 else -1
            (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 * dir }) togetherWith fadeOut(tween(150))
        }) { t ->
            when (t) {
                0 -> HomeScreen(onSeeAll = { tab = 1 })
                1 -> TransactionsScreen()
                2 -> AnalyticsScreen()
                3 -> BudgetsScreen()
                else -> MoreTab(more) { more = it }
            }
        }
        BottomBar(tab) { if (it == tab && it == 4) more = null; tab = it }
    }
    }
}

private val MORE_PAGES = listOf(
    Triple("savings", "🎯", "Savings Goals" to "Save towards things you want"),
    Triple("wealth", "🏦", "My Wealth" to "Accounts, holdings and net worth"),
    Triple("calendar", "📅", "Calendar" to "Spending by day and upcoming bills"),
    Triple("assistant", "✨", "Assistant" to "Ask questions about your money"),
    Triple("settings", "⚙️", "Settings" to "Budget goals, categories, tracking, backup"),
)

@Composable
private fun MoreTab(page: String?, go: (String?) -> Unit) {
    AnimatedContent(page, label = "more", transitionSpec = {
        val forward = targetState != null
        (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { (if (forward) it else -it) / 8 }) togetherWith fadeOut(tween(150))
    }) { p ->
        val back = { go(null) }
        when (p) {
            "savings" -> SavingsScreen(back)
            "wealth" -> WealthScreen(back)
            "calendar" -> CalendarScreen(back)
            "assistant" -> AssistantScreen(back) { go("settings") }
            "settings" -> Column(Modifier.padding(horizontal = Sp.l)) { BackRow(back); SettingsTab() }
            else -> Column(Modifier.fillMaxSize().padding(horizontal = Sp.l)) {
                ScreenTitle("More")
                KCard(padding = 0.dp) {
                    MORE_PAGES.forEachIndexed { i, (key, icon, text) ->
                        Row(Modifier.fillMaxWidth().tap { go(key) }.padding(horizontal = Sp.l, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).clip(TileShape).background(Fill), contentAlignment = Alignment.Center) {
                                Text(icon, style = MaterialTheme.typography.titleLarge)
                            }
                            Spacer(Modifier.width(Sp.m))
                            Column(Modifier.weight(1f)) {
                                Text(text.first, style = MaterialTheme.typography.titleMedium, color = Label)
                                Text(text.second, style = MaterialTheme.typography.bodySmall, color = Secondary)
                            }
                            Text("›", style = MaterialTheme.typography.headlineSmall, color = Secondary)
                        }
                        if (i < MORE_PAGES.lastIndex) Divider(start = 68.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomBar(tab: Int, onTab: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Surface)) {
        HorizontalDivider(thickness = 0.5.dp, color = Separator)
        Row(Modifier.navigationBarsPadding().padding(top = 6.dp, bottom = 4.dp)) {
            tabs.forEachIndexed { i, (name, icon) ->
                val c by animateColorAsState(if (i == tab) Blue else Secondary, tween(200), label = "nav")
                Column(Modifier.weight(1f).tap { onTab(i) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    NavGlyph(icon, c)
                    Spacer(Modifier.height(3.dp))
                    Text(name, style = MaterialTheme.typography.labelSmall, color = c, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) =
    Text(text.uppercase(), Modifier.padding(start = 16.dp, top = 22.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelMedium, color = Secondary)

/** Shown until the permissions automatic tracking needs are on. */
@Composable
fun SetupCard() {
    val (granted, listenerOn, askPerms, openListener) = permissionState()
    if (granted && listenerOn) return
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(CardShape).background(Surface).padding(18.dp),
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
private fun SettingsTab() = Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
    ScreenTitle("Settings")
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
    Column(Modifier.fillMaxWidth().clip(CardShape).background(Surface).padding(16.dp),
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
            Text(kindName(k), Modifier.clip(RoundedCornerShape(7.dp)).background(if (k == kind) Surface else Color.Transparent)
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

package np.spend

import java.math.BigDecimal

// All money decisions live here as plain functions, so they're unit-tested without a phone.

/** Which part of the 50/30/20 habit a category counts toward. */
enum class Kind { NEED, WANT, OTHER }

const val TRANSFER = "Transfer" // money between your own accounts: never counted as spending
const val OTHER = "Other"

/** Built-in categories. Users add their own (stored in the Cat table) on top of these. */
val DEFAULT_CATS: Map<String, Kind> = linkedMapOf(
    "Rent" to Kind.NEED, "Groceries" to Kind.NEED, "Bills" to Kind.NEED,
    "Transport" to Kind.NEED, "Health" to Kind.NEED, "Education" to Kind.NEED,
    "Food" to Kind.WANT, "Subscriptions" to Kind.WANT, "Shopping" to Kind.WANT, "Fun" to Kind.WANT,
    OTHER to Kind.OTHER,
)

/** Categories for money coming in. Income never counts toward spending or the 50/30/20 goal. */
const val OTHER_INCOME = "Other income"
val INCOME_CATS = listOf("Salary", "Business", "Freelance", "Gift", "Refund", "Interest", OTHER_INCOME)

/** Rule key for a payee. Money in and out learn separately, so getting paid by RAM never turns into "Food" because you once bought him lunch. */
fun ruleKey(payee: String, isCredit: Boolean) = (if (isCredit) "in:" else "") + normalizePayee(payee)

/** Category for money coming in: what you chose for this sender before, else "Other income". */
fun categorizeIncome(payee: String, learned: Map<String, String>): String =
    learned[ruleKey(payee, true)] ?: OTHER_INCOME

fun kindOf(cat: String, custom: Map<String, Kind>): Kind = DEFAULT_CATS[cat] ?: custom[cat] ?: Kind.OTHER

data class Parsed(val amountPaisa: Long, val payee: String, val isCredit: Boolean, val isTransfer: Boolean)

data class Event(val source: String, val amountPaisa: Long, val isCredit: Boolean, val timeMs: Long)

/** Percent of the month's spending per group. */
val DEFAULT_TARGETS = mapOf(Kind.NEED to 50, Kind.WANT to 30, Kind.OTHER to 20)

private val AMOUNT = Regex("""(?i)(?:rs\.?|npr)\s*([\d,]+(?:\.\d{1,2})?)""")

/** First "Rs"/"NPR" amount in paisa. BigDecimal, so Rs 0.10 never turns into 9 paisa. */
fun parseAmount(s: String): Long? =
    AMOUNT.find(s)?.groupValues?.get(1)?.replace(",", "")
        ?.let { BigDecimal(it).movePointRight(2).toLong() }

fun normalizePayee(p: String): String = p.trim().lowercase().replace(Regex("""\s+"""), " ")

/**
 * Keyword → category, checked with "payee contains keyword" after normalizePayee.
 * Shared with everyone who uses the app (it's open source), so only public
 * businesses go here — never a landlord's or friend's name. Those are learned per phone.
 */
val SEED_RULES: List<Pair<String, String>> = listOf(
    "bhatbhateni" to "Groceries",
    "big mart" to "Groceries",
    "salesberry" to "Groceries",
    "electricity" to "Bills",
    "khanepani" to "Bills",      // water bill
    "nepal telecom" to "Bills",  // not "ntc": too short, matches inside other names
    "ncell" to "Bills",
    "worldlink" to "Bills",
    "vianet" to "Bills",
    "pharmacy" to "Health",
    "foodmandu" to "Food",
    "pathao" to "Transport",
    "indrive" to "Transport",
    "daraz" to "Shopping",
    "netflix" to "Subscriptions",
    // No Rent keyword: rent goes to a person (the landlord), learned from your first popup answer.
    // "rent" alone would also match "parent", "current", "torrent".
)

fun categorize(payee: String, learned: Map<String, String>): String {
    val key = normalizePayee(payee)
    learned[key]?.let { return it }
    return SEED_RULES.firstOrNull { key.contains(it.first) }?.second ?: OTHER
}

private const val FIVE_MIN = 5 * 60_000L
private const val TEN_MIN = 10 * 60_000L

/** Same payment reported twice (SMS + notification, or a reposted notification). */
fun isDuplicate(e: Event, recent: List<Event>): Boolean = recent.any {
    it.source == e.source && it.amountPaisa == e.amountPaisa &&
        it.isCredit == e.isCredit && kotlin.math.abs(it.timeMs - e.timeMs) <= FIVE_MIN
}

/** Money leaving one of your accounts and arriving in another: returns the other half. */
fun isOwnTransfer(e: Event, recent: List<Event>): Event? = recent.firstOrNull {
    it.source != e.source && it.amountPaisa == e.amountPaisa &&
        it.isCredit != e.isCredit && kotlin.math.abs(it.timeMs - e.timeMs) <= TEN_MIN
}

fun monthTotals(rows: List<Pair<String, Long>>): Map<String, Long> =
    rows.filter { it.first != TRANSFER }
        .groupBy({ it.first }, { it.second })
        .mapValues { it.value.sum() }

fun kindTotals(totals: Map<String, Long>, custom: Map<String, Kind>): Map<Kind, Long> =
    totals.entries.groupBy({ kindOf(it.key, custom) }, { it.value }).mapValues { it.value.sum() }

/** Groups over their share of total spending. */
fun overTarget(kinds: Map<Kind, Long>, targets: Map<Kind, Int>): Set<Kind> {
    val all = kinds.values.sum()
    if (all == 0L) return emptySet()
    return targets.filter { (k, pct) -> (kinds[k] ?: 0) * 100 > all * pct }.keys
}

/** "Rs 1,25,000.50": Nepali grouping (last 3 digits, then pairs). Paise shown only when non-zero. */
fun formatRs(paisa: Long): String {
    val sign = if (paisa < 0) "-" else ""
    val rupees = (kotlin.math.abs(paisa) / 100).toString()
    val p = kotlin.math.abs(paisa) % 100
    val head = rupees.dropLast(3)
    val grouped = if (head.isEmpty()) rupees
        else head.reversed().chunked(2).joinToString(",").reversed() + "," + rupees.takeLast(3)
    return "Rs $sign$grouped" + if (p != 0L) ".%02d".format(p) else ""
}

/** Every "Rs"/"NPR" amount in the text, in paisa. */
fun amountsIn(text: String): List<Long> =
    AMOUNT.findAll(text).map { BigDecimal(it.groupValues[1].replace(",", "")).movePointRight(2).toLong() }.toList()

/**
 * Trust check on what the AI returned, before it can touch your totals.
 * Returns a Parsed to save, or null to leave the message in "Couldn't read".
 */
fun acceptAi(text: String, r: AiResult): Parsed? {
    if (!r.isPayment) return null
    val amount = parseAmount(r.amountText) ?: return null
    // The number must really be in the message: blocks an AI that "remembers" or miscalculates an amount.
    if (amount <= 0 || amount !in amountsIn(text)) return null
    // Blank payee is fine (bank SMS often omit it); the popup asks you anyway. Cap length so junk can't flood the UI.
    return Parsed(amount, r.payee.trim().take(60), r.isCredit, r.isOwnTransfer)
}

/** What the AI extracts from one message. Checked by acceptAi() before anything is saved. */
data class AiResult(
    val isPayment: Boolean = false,
    val amountText: String = "",
    val payee: String = "",
    val isCredit: Boolean = false,
    val isOwnTransfer: Boolean = false,
)

/**
 * Reads the AI's reply. Models from different providers wrap JSON differently
 * (bare, in ```json fences, or with a sentence around it), so take the outermost {...}.
 * Null if there's no usable JSON: the message stays in "Couldn't read".
 */
fun parseAiReply(reply: String): AiResult? {
    val start = reply.indexOf('{'); val end = reply.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val j = try { org.json.JSONObject(reply.substring(start, end + 1)) } catch (e: org.json.JSONException) { return null }
    return AiResult(j.optBoolean("is_payment"), j.optString("amount_text"), j.optString("payee"),
        j.optBoolean("is_credit"), j.optBoolean("is_own_transfer"))
}

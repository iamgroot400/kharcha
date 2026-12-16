package np.spend

import java.util.Calendar

// Numbers behind the charts. Plain functions over Txn rows, unit-tested.

fun Txn.isSpend() = !isCredit && !unreadable && category != TRANSFER
fun Txn.isIncome() = isCredit && !unreadable && category != TRANSFER

/** Sum per time bucket. bounds are sorted bucket edges (n+1 edges → n buckets); rows outside are ignored. */
fun bucketTotals(rows: List<Txn>, bounds: List<Long>, pick: (Txn) -> Boolean): List<Long> {
    val out = LongArray(maxOf(bounds.size - 1, 0))
    rows.filter(pick).forEach { t ->
        val i = bounds.indexOfLast { it <= t.timeMs }
        if (i in out.indices && t.timeMs < bounds[i + 1]) out[i] += t.amountPaisa
    }
    return out.toList()
}

/** Percent change from before to now, rounded; null when there's nothing to compare against. */
fun pctChange(now: Long, before: Long): Int? = if (before <= 0) null else Math.round((now - before) * 100.0 / before).toInt()

/** Start of the month [offset] months from the one containing [now]. */
fun monthStartOf(offset: Int, now: Long = System.currentTimeMillis()): Long = Calendar.getInstance().apply {
    timeInMillis = now
    set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); add(Calendar.MONTH, offset)
}.timeInMillis

/** Day edges from [from] for [days] days (days+1 edges), DST-safe. */
fun dayBounds(from: Long, days: Int): List<Long> = (0..days).map { d ->
    Calendar.getInstance().apply { timeInMillis = from; add(Calendar.DAY_OF_YEAR, d) }.timeInMillis
}

/** Month edges for the last [n] months, ending with the current month (n+1 edges). */
fun monthBounds(n: Int, now: Long = System.currentTimeMillis()): List<Long> = (-(n - 1)..1).map { monthStartOf(it, now) }

/** Spending per category for budget rows: how much of each limit is used. */
data class BudgetUse(val category: String, val spent: Long, val limit: Long) {
    val fraction: Float get() = if (limit <= 0) 0f else spent.toFloat() / limit
    val left: Long get() = limit - spent
}

fun budgetUses(totals: Map<String, Long>, limits: Map<String, Long>): List<BudgetUse> =
    limits.map { (c, l) -> BudgetUse(c, totals[c] ?: 0, l) }.sortedByDescending { it.fraction }

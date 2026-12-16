package np.spend

import org.junit.Assert.*
import org.junit.Test

class StatsTest {
    private fun t(time: Long, amt: Long, credit: Boolean = false, cat: String = "Food") =
        Txn(source = "x", timeMs = time, amountPaisa = amt, payee = "", isCredit = credit, category = cat, raw = "")

    @Test fun bucketsSumInsideEdgesOnly() {
        val rows = listOf(t(5, 100), t(10, 50), t(15, 25), t(25, 999), t(-1, 999), t(12, 70, credit = true))
        assertEquals(listOf(100L, 75L), bucketTotals(rows, listOf(0, 10, 20)) { it.isSpend() })
        assertEquals(listOf(0L, 70L), bucketTotals(rows, listOf(0, 10, 20)) { it.isIncome() })
    }

    @Test fun transfersAreNeitherSpendNorIncome() {
        assertFalse(t(0, 1, cat = TRANSFER).isSpend()); assertFalse(t(0, 1, credit = true, cat = TRANSFER).isIncome())
    }

    @Test fun pctChangeRounds() = assertEquals(10, pctChange(110, 100))
    @Test fun pctChangeNoBaseline() = assertNull(pctChange(110, 0))

    @Test fun monthBoundsAreMonotonic() {
        val b = monthBounds(6)
        assertEquals(7, b.size); assertTrue(b.zipWithNext().all { (a, c) -> a < c })
    }

    @Test fun dayBoundsCount() = assertEquals(31, dayBounds(monthStartOf(0), 30).size)

    @Test fun budgetUseSortsMostUsedFirst() {
        val u = budgetUses(mapOf("Food" to 900L, "Bills" to 100L), mapOf("Bills" to 1000L, "Food" to 1000L, "Fun" to 500L))
        assertEquals(listOf("Food", "Bills", "Fun"), u.map { it.category })
        assertEquals(0.9f, u[0].fraction, 0.001f); assertEquals(500L, u[2].left)
    }

    private val day = 86_400_000L
    private fun pay(daysAgo: Int, amt: Long, payee: String, now: Long) =
        Txn(source = "x", timeMs = now - daysAgo * day, amountPaisa = amt, payee = payee, isCredit = false, category = "Bills", raw = "")

    @Test fun monthlyBillIsRecurring() {
        val now = monthStartOf(0) + 20 * day
        val r = findRecurring(listOf(pay(5, 1800, "NEA", now), pay(35, 1700, "NEA", now), pay(66, 1900, "NEA", now)), now)
        assertEquals(1, r.size); assertEquals(1800L, r[0].amountPaisa); assertTrue(r[0].nextMs > now - 5 * day)
    }

    @Test fun oneMonthOnlyIsNot() {
        val now = monthStartOf(0) + 20 * day
        assertTrue(findRecurring(listOf(pay(2, 500, "Bhatbhateni", now), pay(4, 500, "Bhatbhateni", now)), now).isEmpty())
    }

    @Test fun wildlyDifferentAmountsAreNot() {
        val now = monthStartOf(0) + 20 * day
        assertTrue(findRecurring(listOf(pay(5, 500, "Daraz", now), pay(35, 9000, "Daraz", now)), now).isEmpty())
    }

    @Test fun stoppedPaymentIsNot() {
        val now = monthStartOf(0) + 20 * day
        assertTrue(findRecurring(listOf(pay(60, 540, "Netflix", now), pay(90, 540, "Netflix", now)), now).isEmpty())
    }

    @Test fun netWorthSubtractsDebts() = assertEquals(700L, netWorth(listOf(
        Asset(name = "a", kind = "Bank", valuePaisa = 1000, updatedMs = 0), Asset(name = "b", kind = "Loan", valuePaisa = 300, updatedMs = 0))))

    @Test fun monthsLeftAtLeastOne() {
        assertEquals(0, monthsLeft(0)); assertEquals(1, monthsLeft(System.currentTimeMillis() + 86_400_000))
    }

    @Test fun shortAmounts() {
        assertEquals("950", shortNpr(95_000)); assertEquals("2.1k", shortNpr(210_000)); assertEquals("12k", shortNpr(1_200_000))
        assertEquals("1L", shortNpr(10_000_000))
    }

    @Test fun assistantContextHasTotalsAndPayments() {
        val now = monthStartOf(0) + 10 * day
        val c = financeContext(listOf(pay(1, 50_000, "Foodmandu", now).copy(category = "Food")), emptyList(), emptyList(), emptyList(), now)
        assertTrue(c.contains("Food Rs 500")); assertTrue(c.contains("| out | Rs 500 | Foodmandu | Food |"))
    }
}

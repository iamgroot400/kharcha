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
}

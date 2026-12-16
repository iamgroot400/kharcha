package np.spend

import org.junit.Assert.*
import org.junit.Test

class MoneyFlowTest {
    private fun t(amt: Long, credit: Boolean, cat: String, unreadable: Boolean = false) =
        Txn(source = "x", timeMs = 0, amountPaisa = amt, payee = "", isCredit = credit, category = cat, raw = "", unreadable = unreadable)

    private val month = listOf(
        t(50_000_00, true, "Salary"),
        t(10_000_00, false, "Rent"),
        t(5_000_00, false, TRANSFER), t(5_000_00, true, TRANSFER), // bank → own eSewa: both halves
        t(300_00, true, "Refund"),
        t(999_00, true, OTHER_INCOME, unreadable = true),
    )

    @Test fun incomeSkipsTransfersAndUnreadable() = assertEquals(50_300_00L, incomeTotal(month))
    @Test fun spendingSkipsTransfersAndIncome() = assertEquals(mapOf("Rent" to 10_000_00L), spendTotals(month))
    @Test fun transferCountedOnce() = assertEquals(5_000_00L, transferTotal(month))

    @Test fun incomeDefaultsToOtherIncome() = assertEquals(OTHER_INCOME, categorizeIncome("RAM", emptyMap()))
    @Test fun incomeLearnsSeparatelyFromSpending() {
        val learned = mapOf(ruleKey("RAM", false) to "Food", ruleKey("RAM", true) to "Gift")
        assertEquals("Gift", categorizeIncome("ram ", learned))
        assertEquals("Food", categorize("RAM", learned))
    }
}

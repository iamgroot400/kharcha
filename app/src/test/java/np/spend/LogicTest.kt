package np.spend

import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @Test fun parseAmount_nepaliGrouping() = assertEquals(12500050L, parseAmount("Rs. 1,25,000.50 debited"))
    @Test fun parseAmount_npr() = assertEquals(50000L, parseAmount("NPR 500 paid"))
    @Test fun parseAmount_none() = assertNull(parseAmount("no money here"))

    @Test fun normalizePayee_collapses() = assertEquals("bhatbhateni store", normalizePayee("  BHATBHATENI   Store "))

    @Test fun categorize_seed() = assertEquals("Groceries", categorize("Bhatbhateni Store", emptyMap()))
    @Test fun categorize_learnedWins() =
        assertEquals("Gym", categorize("BHATBHATENI  store", mapOf("bhatbhateni store" to "Gym")))
    @Test fun categorize_unknown() = assertEquals(OTHER, categorize("Ram Shrestha", emptyMap()))

    @Test fun duplicate_within5min() =
        assertTrue(isDuplicate(Event("esewa", 100, false, 0), listOf(Event("esewa", 100, false, 60_000))))
    @Test fun duplicate_tooLate() =
        assertFalse(isDuplicate(Event("esewa", 100, false, 0), listOf(Event("esewa", 100, false, 400_000))))
    @Test fun duplicate_otherAmount() =
        assertFalse(isDuplicate(Event("esewa", 100, false, 0), listOf(Event("esewa", 200, false, 0))))

    @Test fun transfer_pairsAcrossSources() {
        val bank = Event("globalime", 5000, false, 120_000)
        assertEquals(bank, isOwnTransfer(Event("esewa", 5000, true, 0), listOf(bank)))
    }
    @Test fun transfer_sameSourceIsNot() =
        assertNull(isOwnTransfer(Event("esewa", 5000, true, 0), listOf(Event("esewa", 5000, false, 0))))

    @Test fun monthTotals_skipsTransfer() =
        assertEquals(mapOf("Food" to 150L), monthTotals(listOf("Food" to 100L, TRANSFER to 999L, "Food" to 50L)))

    @Test fun overTarget_flagsWants() =
        assertEquals(setOf(Kind.WANT), overTarget(mapOf(Kind.WANT to 60L, Kind.NEED to 40L), DEFAULT_TARGETS))
    @Test fun overTarget_emptyIsFine() = assertEquals(emptySet<Kind>(), overTarget(emptyMap(), DEFAULT_TARGETS))

    // Custom categories count toward the group the user picked; unknown names fall back to Other.
    @Test fun kindTotals_usesCustomGroups() = assertEquals(
        mapOf(Kind.NEED to 300L, Kind.WANT to 50L, Kind.OTHER to 7L),
        kindTotals(mapOf("Rent" to 100L, "Gym" to 200L, "Food" to 50L, "Mystery" to 7L), mapOf("Gym" to Kind.NEED)))
    @Test fun defaultsAddUpTo100() = assertEquals(100, DEFAULT_TARGETS.values.sum())

    @Test fun formatRs_lakh() = assertEquals("Rs 1,25,000.50", formatRs(12500050))
    @Test fun formatRs_small() = assertEquals("Rs 500", formatRs(50000))
    @Test fun formatRs_crore() = assertEquals("Rs 1,00,00,000", formatRs(10_000_000_00))
}

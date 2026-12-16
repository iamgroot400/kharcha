package np.spend

import org.junit.Assert.*
import org.junit.Test

// eSewa and Khalti don't publish their notification wording, so these cover the common phrasings
// a wallet uses (paid / sent / received / top-up / load) and the lookalikes that must be ignored.
class WalletParserTest {
    private fun e(t: String) = Parsers.parse("esewa", t)
    private fun k(t: String) = Parsers.parse("khalti", t)

    @Test fun paidTo() = assertEquals(Parsed(45000, "Himalayan Java", false, false), e("Paid Rs. 450 to Himalayan Java via eSewa. Txn ID: ESW123."))
    @Test fun paymentFor() = assertEquals(Parsed(80000, "NEA Electricity", false, false), e("Payment of Rs. 800 for NEA Electricity successful."))
    @Test fun sentIgnoresBalance() = assertEquals(Parsed(20000, "SITA", false, false), e("Rs 200 sent to SITA. Balance Rs 9,000"))
    @Test fun received() = assertEquals(Parsed(150000, "RAM BAHADUR", true, false),
        e("You have received NPR 1,500.00 from RAM BAHADUR. Your eSewa balance is NPR 2,000.00"))
    @Test fun topUpIsSpending() = assertEquals(Parsed(10000, "98XXXXXXXX", false, false), e("Top-up of Rs 100 to 98XXXXXXXX successful"))
    @Test fun walletLoadIsTransfer() = assertEquals(true, e("Rs. 5,000 loaded to your eSewa from Global IME Bank")?.isTransfer)
    @Test fun khaltiPaidFor() = assertEquals(Parsed(140000, "Worldlink bill", false, false),
        k("Khalti: Payment of Rs. 1400 paid for Worldlink bill successfully. TxnID: KHL776655."))
    @Test fun khaltiReceived() = assertEquals(Parsed(25000, "HARI", true, false), k("You received Rs 250 from HARI via Khalti"))
    @Test fun cashbackIsIncome() = assertEquals(true, k("Cashback of Rs 10 received")?.isCredit)

    @Test fun offerIgnored() = assertNull(e("Get up to Rs 500 cashback on your first payment!"))
    @Test fun failedIgnored() = assertNull(e("Your payment of Rs 300 to Foodmandu failed."))
    @Test fun pendingIgnored() = assertNull(k("Rs 300 transfer to RAM is pending"))
    @Test fun requestIgnored() = assertNull(k("RAM requested Rs 500 from you"))
    @Test fun noDirectionIgnored() = assertNull(e("Your eSewa balance is Rs 2,000"))
}

package np.spend

import org.junit.Assert.*
import org.junit.Test

// Real message formats with personal details replaced (names, account numbers, phone numbers, balances).
class ParsersTest {
    // Garima Bikas Bank, sender GBBL_ALERT
    private val gbblDebit = "Dear XXX, NPR 800.00 withdrawn from A/C #00000 15/12/2026 18:35 9800000000 Av Bal:1000.00. GBBL"
    private val gbblDebitBig = "Dear XXX, NPR 2,300.00 withdrawn from A/C #00000 15/12/2026 16:18 9800000000 Av Bal:1000.00. GBBL"
    private val gbblCredit = "Dear XXX, NPR 5,000.00 deposited to A/C #00000 15/12/2026 10:00 9800000000 Av Bal:1000.00. GBBL"

    // Global IME Bank, sender GBIME_ALERT
    private val gbimeTransfer = "Withdrawn Rs 20,000.00 From A/C:###0000 To A/C:###1111 with Remarks:MOS/Trf to RAM from XXX/Education charge:0 Txn ID:ABC123"
    private val gbimeOwn = "Withdrawn Rs 5,000.00 From A/C:###0000 To A/C:###1111 with Remarks:MOS/Trf to XXX from XXX/Saving charge:0 Txn ID:ABC124"
    private val gbimeCard = "Withdrawn Rs 1,450.00 From A/C:###0000 from:POS/Cloudflare +100000000"
    private val gbimeCredit = "Deposited Rs 30,000.00 To A/C:###0000 with Remarks:Salary Txn ID:ABC125"

    @Test fun gbbl_debit() = assertEquals(Parsed(80000, "", isCredit = false, isTransfer = false), Parsers.parse("garima", gbblDebit))
    @Test fun gbbl_ignoresBalance() = assertEquals(230000L, Parsers.parse("garima", gbblDebitBig)?.amountPaisa)
    @Test fun gbbl_credit() = assertEquals(true, Parsers.parse("garima", gbblCredit)?.isCredit)

    @Test fun gbime_transferToPerson() =
        assertEquals(Parsed(2000000, "RAM", isCredit = false, isTransfer = false), Parsers.parse("globalime", gbimeTransfer))
    @Test fun gbime_toYourself_isTransfer() = assertEquals(true, Parsers.parse("globalime", gbimeOwn)?.isTransfer)
    @Test fun gbime_cardPayment() = assertEquals(Parsed(145000, "Cloudflare", false, false), Parsers.parse("globalime", gbimeCard))
    @Test fun gbime_credit() = assertEquals(true, Parsers.parse("globalime", gbimeCredit)?.isCredit)

    @Test fun otpIsNotAPayment() = assertNull(Parsers.parse("globalime", "Your OTP is 123456. Do not share."))
    @Test fun walletLoadIsTransfer() = assertEquals(true,
        Parsers.parse("globalime", "Withdrawn Rs 1,000.00 From A/C:###0000 with Remarks:eSewa load XXX Txn ID:ABC126")?.isTransfer)

    // Global Smart Plus app notifications (title + text, as NotifListener joins them)
    private val appReceive = "Internal Bank Transfer- RECEIVE Deposited 30.00 from A/C:###0000 on 12/16/2026, 11:10:27 AM. TX ID: ABC127"
    private val appSend = "Internal Bank Transfer- SEND Your A/C is Debited By NPR 30.00 On 12/16/2026, 11:09:58 AM from A/C ###1111 " +
        "to A/C ###0000 with Remarks MOS/Trf to RAM from XXX/Beauty and Fashion TXN ID:ABC128"

    @Test fun gbimeApp_receiveWithoutCurrency() = assertEquals(Parsed(3000, "", isCredit = true, isTransfer = false), Parsers.parse("globalime", appReceive))
    @Test fun gbimeApp_send() = assertEquals(Parsed(3000, "RAM", isCredit = false, isTransfer = false), Parsers.parse("globalime", appSend))
    @Test fun bareNumberWithoutMoneyWordIgnored() = assertNull(Parsers.parse("globalime", "Your login on 12/16/2026 at 11:10 from new device"))

    @Test fun senders() {
        assertEquals("garima", Sources.match("GBBL_ALERT"))
        assertEquals("globalime", Sources.match("GBIME_ALERT"))
        assertEquals("globalime", Sources.match("AD-GBIME_ALERT")) // some networks prefix the sender id
        assertEquals("globalime", Sources.match("com.swifttechnology.globalsmart")) // Global Smart Plus app
    }
}

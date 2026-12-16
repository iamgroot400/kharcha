package np.spend

import org.junit.Assert.*
import org.junit.Test

class AcceptAiTest {
    private val sms = "Rs 450.00 paid to FOODMANDU from your eSewa. Balance Rs XXX"

    @Test fun acceptsGoodAnswer() = assertEquals(
        Parsed(45000, "FOODMANDU", isCredit = false, isTransfer = false),
        acceptAi(sms, AiResult(isPayment = true, amountText = "Rs 450.00", payee = "FOODMANDU")))

    @Test fun rejectsNotAPayment() =
        assertNull(acceptAi("Your OTP is 1234. Rs 0 charged", AiResult(isPayment = false, amountText = "Rs 0")))

    @Test fun rejectsAmountNotInMessage() =   // the AI "remembered" a number that isn't there
        assertNull(acceptAi(sms, AiResult(isPayment = true, amountText = "Rs 4,500", payee = "FOODMANDU")))

    @Test fun rejectsUnreadableAmount() =
        assertNull(acceptAi(sms, AiResult(isPayment = true, amountText = "four fifty", payee = "FOODMANDU")))

    @Test fun keepsTransferFlag() = assertEquals(true,
        acceptAi("Rs 5,000 loaded to eSewa from Global IME", AiResult(true, "Rs 5,000", "eSewa", isCredit = true, isOwnTransfer = true))?.isTransfer)
}

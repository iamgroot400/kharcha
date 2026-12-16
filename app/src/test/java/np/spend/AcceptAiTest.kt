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

class ParseAiReplyTest {
    private val json = """{"is_payment": true, "amount_text": "Rs 450.00", "payee": "FOODMANDU", "is_credit": false, "is_own_transfer": false}"""

    @Test fun bareJson() = assertEquals(AiResult(true, "Rs 450.00", "FOODMANDU"), parseAiReply(json))
    @Test fun fencedJson() = assertEquals("Rs 450.00", parseAiReply("```json\n$json\n```")?.amountText)
    @Test fun jsonWithChatter() = assertEquals(true, parseAiReply("Sure! Here it is: $json Hope that helps.")?.isPayment)
    @Test fun noJson() = assertNull(parseAiReply("I can't help with that."))
    @Test fun brokenJson() = assertNull(parseAiReply("{\"is_payment\": tru"))
    @Test fun missingKeysAreSafeDefaults() = assertEquals(false, parseAiReply("{}")?.isPayment)
}

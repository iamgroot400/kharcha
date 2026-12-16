package np.spend

/** One reader per source, written against real (redacted) messages; see ParsersTest. Null = couldn't read it. */
object Parsers {
    private val DEBIT = Regex("""(?i)\b(withdrawn|debited|paid|sent|purchased?)\b""")
    private val CREDIT = Regex("""(?i)\b(deposited|credited|received)\b""")
    private val TRF = Regex("""(?i)trf to\s+(.+?)\s+from\s+([^/\s]+)""")  // "Trf to RAM from XXX/Education"
    private val POS = Regex("""(?i)POS/(.+?)\s*(?:\+|$)""")              // "from:POS/Cloudflare +1888..."
    // Global Smart Plus writes "Deposited 30.00 from ..." with no Rs/NPR: accept a number only right after a money verb.
    private val BARE = Regex("""(?i)\b(?:deposited|credited|debited|withdrawn|paid|received)(?:\s+by)?\s+([\d,]+\.\d{2})\b""")
    private fun bareAmount(t: String) = BARE.find(t)?.groupValues?.get(1)?.replace(",", "")?.let { java.math.BigDecimal(it).movePointRight(2).toLong() }
    private val WALLET = Regex("""(?i)\b(esewa|khalti)\b""")             // bank → own wallet load

    fun parse(source: String, text: String): Parsed? {
        val amount = parseAmount(text) ?: bareAmount(text) ?: return null
        if (source == "esewa" || source == "khalti") return wallet(text, amount)
        // Direction = whichever word comes first, so "withdrawn ... remarks: received" stays a debit.
        val d = DEBIT.find(text)?.range?.first ?: Int.MAX_VALUE
        val c = CREDIT.find(text)?.range?.first ?: Int.MAX_VALUE
        if (d == Int.MAX_VALUE && c == Int.MAX_VALUE) return null
        val credit = c < d
        return when (source) {
            // GBBL alerts never name the other side; the payment popup asks you.
            "garima" -> Parsed(amount, "", credit, isTransfer = false)
            "globalime" -> globalIme(text, amount, credit)
            else -> null // unknown source → AI backup or "Couldn't read"
        }
    }

    private fun globalIme(text: String, amount: Long, credit: Boolean): Parsed {
        val trf = TRF.find(text)
        val payee = trf?.groupValues?.get(1)?.trim() ?: POS.find(text)?.groupValues?.get(1)?.trim() ?: ""
        val toYourself = trf != null && normalizePayee(trf.groupValues[1]) == normalizePayee(trf.groupValues[2])
        val walletLoad = !credit && WALLET.containsMatchIn(text)
        return Parsed(amount, payee, credit, isTransfer = toYourself || walletLoad)
    }

    // Wallets don't publish their wording, so read the phrasing every payment notification shares.
    private val NOT_DONE = Regex("""(?i)\b(otp|failed|unsuccessful|declined|pending|cancel+ed|reversed|requested|request|offer|up to|win|chance|expires?)\b""")
    private val W_OUT = Regex("""(?i)\b(paid|sent|payment|top-?up|purchased?|transferred|debited|withdrawn)\b""")
    private val W_IN = Regex("""(?i)\b(received|credited|deposited|refund(ed)?|cashback)\b""")
    private val LOAD = Regex("""(?i)\bload(ed)?\b""")
    private const val END = """(?=\s+(?:via|on|using|from|is|has|was|successful(?:ly)?|txn|ref)\b|[.,;!]|$)"""
    private val TO = Regex("""(?i)\b(?:to|for|at)\s+(.+?)$END""")
    private val FROM = Regex("""(?i)\bfrom\s+(.+?)$END""")

    private fun wallet(text: String, amount: Long): Parsed? {
        if (NOT_DONE.containsMatchIn(text)) return null
        // Bank → own wallet: the bank SMS shows the other half, and the pair is matched as a transfer.
        if (LOAD.containsMatchIn(text)) return Parsed(amount, "", isCredit = true, isTransfer = true)
        val credit = W_IN.containsMatchIn(text) && !Regex("""(?i)\b(paid|sent|top-?up|purchased?)\b""").containsMatchIn(text)
        if (!credit && !W_OUT.containsMatchIn(text)) return null // e.g. a balance alert
        val payee = (if (credit) FROM else TO).find(text)?.groupValues?.get(1)?.trim()?.take(60) ?: ""
        return Parsed(amount, payee, credit, isTransfer = false)
    }
}

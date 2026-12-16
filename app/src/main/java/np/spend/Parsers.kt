package np.spend

/** One reader per source, written against real (redacted) messages; see ParsersTest. Null = couldn't read it. */
object Parsers {
    private val DEBIT = Regex("""(?i)\b(withdrawn|debited|paid|sent|purchased?)\b""")
    private val CREDIT = Regex("""(?i)\b(deposited|credited|received)\b""")
    private val TRF = Regex("""(?i)trf to\s+(.+?)\s+from\s+([^/\s]+)""")  // "Trf to RAM from XXX/Education"
    private val POS = Regex("""(?i)POS/(.+?)\s*(?:\+|$)""")              // "from:POS/Cloudflare +1888..."
    private val WALLET = Regex("""(?i)\b(esewa|khalti)\b""")             // bank → own wallet load

    fun parse(source: String, text: String): Parsed? {
        val amount = parseAmount(text) ?: return null
        // Direction = whichever word comes first, so "withdrawn ... remarks: received" stays a debit.
        val d = DEBIT.find(text)?.range?.first ?: Int.MAX_VALUE
        val c = CREDIT.find(text)?.range?.first ?: Int.MAX_VALUE
        if (d == Int.MAX_VALUE && c == Int.MAX_VALUE) return null
        val credit = c < d
        return when (source) {
            // GBBL alerts never name the other side; the payment popup asks you.
            "garima" -> Parsed(amount, "", credit, isTransfer = false)
            "globalime" -> globalIme(text, amount, credit)
            else -> null // eSewa / Khalti: formats not seen yet → AI backup or "Couldn't read"
        }
    }

    private fun globalIme(text: String, amount: Long, credit: Boolean): Parsed {
        val trf = TRF.find(text)
        val payee = trf?.groupValues?.get(1)?.trim() ?: POS.find(text)?.groupValues?.get(1)?.trim() ?: ""
        val toYourself = trf != null && normalizePayee(trf.groupValues[1]) == normalizePayee(trf.groupValues[2])
        val walletLoad = !credit && WALLET.containsMatchIn(text)
        return Parsed(amount, payee, credit, isTransfer = toYourself || walletLoad)
    }
}

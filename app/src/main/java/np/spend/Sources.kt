package np.spend

/** Which bank or wallet a message came from, by SMS sender id or app package. Unknown → ignored. */
object Sources {
    private val ids = listOf(
        "gbbl_alert" to "garima",       // Garima Bikas Bank SMS
        "gbime_alert" to "globalime",   // Global IME Bank SMS
        "com.swifttechnology.globalsmart" to "globalime", // Global Smart Plus app; same source as the SMS so the pair dedupes
        "com.f1soft.esewa" to "esewa",  // eSewa app notifications
        "com.khalti" to "khalti",       // Khalti app notifications
    )

    // "contains" because some networks prefix sender ids (e.g. "AD-GBIME_ALERT").
    fun match(senderOrPackage: String): String? {
        val s = senderOrPackage.trim().lowercase()
        return ids.firstOrNull { s.contains(it.first) }?.second
    }
}

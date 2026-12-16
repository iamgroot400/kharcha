package np.spend

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object Ingest {
    // SMS and notification for one payment arrive together; serialize so dedupe sees both.
    val lock = Mutex()

    /** Stores the message as a Txn. Returns it when it's a new payment the user should be asked about. */
    suspend fun handle(ctx: Context, source: String, text: String, timeMs: Long): Txn? = lock.withLock {
        val db = AppDb.get(ctx)
        val p = Parsers.parse(source, text)
        if (p == null) {
            // Promos and OTPs from bank apps have no amount: skip them. With an amount but unparseable: keep for the user.
            val amount = parseAmount(text) ?: return null
            db.txns().insert(Txn(source = source, timeMs = timeMs, amountPaisa = amount, payee = "",
                isCredit = false, category = OTHER, unreadable = true, raw = text))
            if (AiSettings.enabled(ctx)) AiWorker.enqueue(ctx)
            return null
        }
        place(db, source, text, timeMs, p, replaceId = null)
    }

    /**
     * Dedupe, pair transfers, categorize, save. Caller holds [lock].
     * replaceId: an unreadable row being upgraded after the AI read it (deleted if it turns out to be a duplicate).
     */
    suspend fun place(db: Db, source: String, text: String, timeMs: Long, p: Parsed, replaceId: Long?): Txn? {
        val dao = db.txns()
        val recent = dao.recent(timeMs - 10 * 60_000L).filter { it.id != replaceId }
        val e = Event(source, p.amountPaisa, p.isCredit, timeMs)
        if (isDuplicate(e, recent.map { it.event() })) {
            replaceId?.let { dao.delete(it) }
            return null
        }

        val partner = isOwnTransfer(e, recent.map { it.event() })?.let { pe -> recent.first { it.event() == pe } }
        if (partner != null && partner.category != TRANSFER)
            dao.update(partner.copy(category = TRANSFER, reviewed = true))

        val transfer = p.isTransfer || partner != null
        val learned = db.rules().all().associate { it.payeeKey to it.category }
        val cat = if (transfer) TRANSFER else if (p.isCredit) categorizeIncome(p.payee, learned) else categorize(p.payee, learned)
        val t = Txn(id = replaceId ?: 0, source = source, timeMs = timeMs, amountPaisa = p.amountPaisa, payee = p.payee,
            isCredit = p.isCredit, category = cat, raw = text, reviewed = cat == TRANSFER || p.isCredit, aiTried = replaceId != null)
        val saved = if (replaceId != null) t.also { dao.update(it) } else t.copy(id = dao.insert(t))
        return if (saved.reviewed) null else saved
    }

    /** Entry point for SMS and notifications: store, then ask the user about a new payment. */
    suspend fun receive(ctx: Context, source: String, text: String, timeMs: Long) {
        handle(ctx, source, text, timeMs)?.let { PaymentPrompt.show(ctx, it) }
        Cloud.kick(ctx)
    }
}

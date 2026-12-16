package np.spend

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val first = parts.firstOrNull() ?: return
        val source = Sources.match(first.originatingAddress ?: return) ?: return
        val body = parts.joinToString("") { it.messageBody ?: "" } // long SMS arrive in parts
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { Ingest.receive(ctx.applicationContext, source, body, first.timestampMillis) } finally { pending.finish() }
        }
    }
}

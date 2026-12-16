package np.spend

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.*

class NotifListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val source = Sources.match(sbn.packageName) ?: return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return // "3 new messages" summaries repeat the children
        val ex = n.extras
        val body = ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT)
        val text = listOfNotNull(ex.getCharSequence(Notification.EXTRA_TITLE), body).joinToString(" ")
        if (text.isBlank()) return
        scope.launch { Ingest.receive(applicationContext, source, text, sbn.postTime) }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

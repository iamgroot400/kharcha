package np.spend

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Once a week: "This week Rs X; Me Rs Y (+30% vs last week)". */
class WeeklyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val now = System.currentTimeMillis()
        val week = TimeUnit.DAYS.toMillis(7)
        val dao = AppDb.get(applicationContext).txns()
        val thisWeek = spendTotals(dao.between(now - week, now))
        val lastWeek = spendTotals(dao.between(now - 2 * week, now - week))
        val total = thisWeek.values.sum()
        if (total == 0L) return Result.success()
        val (top, amt) = thisWeek.maxBy { it.value }
        val before = lastWeek[top] ?: 0
        val change = if (before > 0) " (%+d%% vs last week)".format((amt - before) * 100 / before) else ""
        notify("This week: ${formatRs(total)} spent", "Most on $top: ${formatRs(amt)}$change")
        return Result.success()
    }

    private fun notify(title: String, text: String) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("weekly", "Weekly summary", NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(-1, Notification.Builder(ctx, "weekly").setSmallIcon(R.drawable.ic_logo_mono)
            .setContentTitle(title).setContentText(text).setAutoCancel(true).build())
    }

    companion object {
        fun schedule(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "weekly", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<WeeklyWorker>(7, TimeUnit.DAYS).build())
    }
}

/** Spending only: no credits, no unreadable rows, no transfers. */
fun spendTotals(rows: List<Txn>): Map<String, Long> =
    monthTotals(rows.filter { !it.isCredit && !it.unreadable }.map { it.category to it.amountPaisa })

/** Money in, not counting transfers between your own accounts. */
fun incomeTotal(rows: List<Txn>): Long = rows.filter { it.isCredit && !it.unreadable && it.category != TRANSFER }.sumOf { it.amountPaisa }

/** Money moved between your own accounts this month (shown, never counted). Each transfer has two halves; count the money once. */
fun transferTotal(rows: List<Txn>): Long = rows.filter { !it.isCredit && !it.unreadable && it.category == TRANSFER }.sumOf { it.amountPaisa }

package np.spend

import android.content.Context

/** Monthly budget and the Need/Want/Other split, kept on this phone. */
object Goals {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("goals", Context.MODE_PRIVATE)

    /** 0 = no budget set. */
    fun budget(ctx: Context): Long = prefs(ctx).getLong("budget", 0)
    fun targets(ctx: Context): Map<Kind, Int> =
        Kind.entries.associateWith { prefs(ctx).getInt(it.name, DEFAULT_TARGETS.getValue(it)) }

    fun save(ctx: Context, budgetPaisa: Long, targets: Map<Kind, Int>) = prefs(ctx).edit().apply {
        putLong("budget", budgetPaisa)
        targets.forEach { (k, v) -> putInt(k.name, v) }
    }.apply()
}

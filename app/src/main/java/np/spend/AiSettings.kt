package np.spend

import android.content.Context

/** Opt-in AI backup. Off until the user turns it on and pastes their own key. Stored only in this app's private storage. */
object AiSettings {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ai", Context.MODE_PRIVATE)
    fun key(ctx: Context): String = prefs(ctx).getString("key", "") ?: ""
    fun on(ctx: Context): Boolean = prefs(ctx).getBoolean("on", false)
    fun enabled(ctx: Context) = on(ctx) && key(ctx).isNotBlank()
    fun save(ctx: Context, on: Boolean, key: String) = prefs(ctx).edit().putBoolean("on", on).putString("key", key.trim()).apply()
}

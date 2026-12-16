package np.spend

import android.content.Context
import androidx.work.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Supabase sign-in and the push from phone to cloud. The phone stays the source of truth. */
object Cloud {
    // Each builder brings their own Supabase project (see README). A publishable key is safe in an APK:
    // row-level security, not secrecy of the key, protects the data.
    private val URL_BASE = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val KEY = BuildConfig.SUPABASE_KEY
    /** False in builds made without supabase.url / supabase.key: cloud backup is then off entirely. */
    val configured = URL_BASE.isNotBlank() && KEY.isNotBlank()
    private const val NOT_SET_UP = "Cloud backup isn't set up in this build. See README."

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("cloud", Context.MODE_PRIVATE)
    fun email(ctx: Context): String = prefs(ctx).getString("email", "") ?: ""
    fun signedIn(ctx: Context) = configured && !prefs(ctx).getString("refresh", null).isNullOrBlank()

    /** Returns an error message, or null on success. Blocking: call off the main thread. */
    fun signIn(ctx: Context, email: String, password: String): String? {
        if (!configured) return NOT_SET_UP
        val (code, body) = http("POST", "/auth/v1/token?grant_type=password", null,
            JSONObject().put("email", email.trim()).put("password", password).toString())
        if (code !in 200..299) return errorText(body)
        save(ctx, JSONObject(body), email.trim()); kick(ctx); return null
    }

    fun signUp(ctx: Context, email: String, password: String): String? {
        if (!configured) return NOT_SET_UP
        val (code, body) = http("POST", "/auth/v1/signup", null,
            JSONObject().put("email", email.trim()).put("password", password).toString())
        if (code !in 200..299) return errorText(body)
        val j = JSONObject(body)
        if (!j.has("access_token")) return "Account created. Open the confirmation email, then tap Sign in."
        save(ctx, j, email.trim()); kick(ctx); return null
    }

    fun signOut(ctx: Context) = prefs(ctx).edit().clear().apply()

    private fun save(ctx: Context, j: JSONObject, email: String) {
        val expires = j.optLong("expires_at", 0).takeIf { it > 0 }
            ?: (System.currentTimeMillis() / 1000 + j.optLong("expires_in", 3600))
        prefs(ctx).edit().putString("email", email).putString("access", j.getString("access_token"))
            .putString("refresh", j.getString("refresh_token")).putLong("expires", expires).apply()
    }

    /** A valid access token, refreshed when it's about to expire. Null = signed out or offline. */
    fun token(ctx: Context): String? {
        val p = prefs(ctx)
        val refresh = p.getString("refresh", null) ?: return null
        if (p.getLong("expires", 0) - 60 > System.currentTimeMillis() / 1000) return p.getString("access", null)
        val (code, body) = http("POST", "/auth/v1/token?grant_type=refresh_token", null,
            JSONObject().put("refresh_token", refresh).toString())
        if (code in 400..499) { signOut(ctx); return null } // refresh token revoked: sign in again
        if (code !in 200..299) return null
        save(ctx, JSONObject(body), email(ctx))
        return p.getString("access", null)
    }

    fun http(method: String, path: String, token: String?, body: String?, prefer: String? = null): Pair<Int, String> =
        try {
            val c = URL(URL_BASE + path).openConnection() as HttpURLConnection
            c.requestMethod = method
            c.connectTimeout = 15_000; c.readTimeout = 30_000
            c.setRequestProperty("apikey", KEY)
            c.setRequestProperty("Content-Type", "application/json")
            token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            prefer?.let { c.setRequestProperty("Prefer", it) }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            code to text
        } catch (e: java.io.IOException) { -1 to (e.message ?: "offline") }

    private fun errorText(body: String) = try {
        JSONObject(body).let { it.optString("msg").ifBlank { it.optString("error_description") }.ifBlank { it.optString("message") } }
            .ifBlank { "Couldn't reach Supabase" }
    } catch (e: Exception) { "Couldn't reach Supabase" }

    /** Push soon (after any change), plus an hourly catch-up. */
    fun kick(ctx: Context) {
        if (!signedIn(ctx)) return
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val wm = WorkManager.getInstance(ctx)
        wm.enqueueUniqueWork("sync", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(net).build())
        wm.enqueueUniquePeriodicWork("sync-hourly", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).setConstraints(net).build())
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!Cloud.signedIn(ctx)) return Result.success()
        val token = Cloud.token(ctx) ?: return if (Cloud.signedIn(ctx)) Result.retry() else Result.success()
        val db = AppDb.get(ctx)
        val dao = db.txns()

        repeat(20) { // bounded: edits made during a push are picked up by the next round
            val rows = dao.unsynced()
            if (rows.isEmpty()) return@repeat
            val arr = JSONArray()
            rows.forEach { arr.put(toJson(it)) }
            val (code, _) = Cloud.http("POST", "/rest/v1/txns?on_conflict=user_id,local_id", token, arr.toString(),
                "resolution=merge-duplicates,return=minimal")
            if (code !in 200..299) return Result.retry()
            rows.forEach { dao.markSyncedIf(it.id, it.note, it.category, it.payee, it.reviewed, it.unreadable, it.amountPaisa) }
        }

        val gone = dao.tombstones()
        if (gone.isNotEmpty()) {
            val (code, _) = Cloud.http("DELETE", "/rest/v1/txns?local_id=in.(${gone.joinToString(",")})", token, null)
            if (code !in 200..299) return Result.retry()
            dao.clearTombstones(gone)
        }

        val rules = JSONArray()
        db.rules().all().forEach { rules.put(JSONObject().put("payee_key", it.payeeKey).put("category", it.category)) }
        if (rules.length() > 0) {
            val (code, _) = Cloud.http("POST", "/rest/v1/rules?on_conflict=user_id,payee_key", token, rules.toString(),
                "resolution=merge-duplicates,return=minimal")
            if (code !in 200..299) return Result.retry()
        }
        return Result.success()
    }

    // user_id is filled in by Supabase from the login (default auth.uid()), never sent by the phone.
    private fun toJson(t: Txn) = JSONObject()
        .put("local_id", t.id).put("source", t.source).put("time", Instant.ofEpochMilli(t.timeMs).toString())
        .put("amount_paisa", t.amountPaisa).put("payee", t.payee).put("is_credit", t.isCredit)
        .put("category", t.category).put("unreadable", t.unreadable).put("raw", t.raw)
        .put("note", t.note).put("reviewed", t.reviewed)
}

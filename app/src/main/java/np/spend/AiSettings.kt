package np.spend

import android.content.Context

/** An AI service the user can pick. Every one except Anthropic speaks the OpenAI-style /chat/completions API. */
data class AiProvider(val name: String, val baseUrl: String, val model: String, val keyPage: String)

// Model names are only defaults; the user can type any model their key allows.
val AI_PROVIDERS = listOf(
    AiProvider("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", "console.groq.com/keys"),
    AiProvider("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash", "aistudio.google.com/apikey"),
    AiProvider("OpenRouter", "https://openrouter.ai/api/v1", "meta-llama/llama-3.3-70b-instruct:free", "openrouter.ai/keys"),
    AiProvider("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", "platform.openai.com/api-keys"),
    AiProvider("Anthropic Claude", "https://api.anthropic.com/v1", "claude-opus-5-5", "console.anthropic.com"),
    AiProvider("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", "platform.deepseek.com"),
    AiProvider("Mistral", "https://api.mistral.ai/v1", "mistral-small-latest", "console.mistral.ai"),
    AiProvider("Other (OpenAI-compatible)", "", "", "your provider's dashboard"),
)

/** Opt-in AI backup. Off until the user turns it on and adds their own key. Stored only in this app's private storage. */
object AiSettings {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ai", Context.MODE_PRIVATE)
    private fun get(ctx: Context, k: String) = prefs(ctx).getString(k, "") ?: ""
    fun key(ctx: Context) = get(ctx, "key")
    fun provider(ctx: Context) = get(ctx, "provider").ifBlank { AI_PROVIDERS.first().name }
    fun baseUrl(ctx: Context) = get(ctx, "baseUrl").ifBlank { AI_PROVIDERS.first().baseUrl }
    fun model(ctx: Context) = get(ctx, "model").ifBlank { AI_PROVIDERS.first().model }
    fun on(ctx: Context): Boolean = prefs(ctx).getBoolean("on", false)
    /** Last setup problem (bad key, wrong model), shown in Settings so the user can fix it. */
    fun lastError(ctx: Context) = get(ctx, "error")
    fun setError(ctx: Context, e: String) = prefs(ctx).edit().putString("error", e).apply()
    fun enabled(ctx: Context) = on(ctx) && key(ctx).isNotBlank() && baseUrl(ctx).startsWith("https://") && model(ctx).isNotBlank()
    fun save(ctx: Context, on: Boolean, provider: String, baseUrl: String, model: String, key: String) = prefs(ctx).edit()
        .putBoolean("on", on).putString("provider", provider).putString("baseUrl", baseUrl.trim().trimEnd('/'))
        .putString("model", model.trim()).putString("key", key.trim()).putString("error", "").apply()
}

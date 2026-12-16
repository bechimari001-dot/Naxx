package com.example

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object ApiKeyStore {
    private const val PREFS_NAME = "zoya_api_key_prefs"
    private const val KEY_CUSTOM_GEMINI_API_KEY = "custom_gemini_api_key"
    private const val PLACEHOLDER_KEY = "MY_GEMINI_API_KEY"

    private val verifyClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    fun getCustomApiKey(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CUSTOM_GEMINI_API_KEY, "")?.trim().orEmpty()
    }

    fun getBuildConfigApiKey(): String {
        val raw = BuildConfig.GEMINI_API_KEY.trim()
        return if (raw.isBlank() || raw == PLACEHOLDER_KEY) "" else raw
    }

    fun getEffectiveApiKey(context: Context): String {
        val custom = getCustomApiKey(context)
        if (custom.isNotBlank()) return custom
        return getBuildConfigApiKey()
    }

    fun hasCustomApiKey(context: Context): Boolean = getCustomApiKey(context).isNotBlank()

    fun hasAnyApiKey(context: Context): Boolean = getEffectiveApiKey(context).isNotBlank()

    fun saveCustomApiKey(context: Context, apiKey: String) {
        val cleaned = apiKey.trim()
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CUSTOM_GEMINI_API_KEY, cleaned).apply()
        ZoyaStateManager.refreshApiKeyStatus(context)
    }

    fun clearCustomApiKey(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_CUSTOM_GEMINI_API_KEY).apply()
        ZoyaStateManager.refreshApiKeyStatus(context)
    }

    fun maskKey(key: String): String {
        val k = key.trim()
        if (k.length <= 10) return if (k.isEmpty()) "" else "••••••••"
        return "${k.take(6)}••••${k.takeLast(4)}"
    }

    sealed class VerifyResult {
        data object Valid : VerifyResult()
        data class Invalid(val reason: String) : VerifyResult()
        data class NetworkWarning(val reason: String) : VerifyResult()
    }

    /**
     * Performs a lightweight Gemini API check against the models endpoint.
     * Must be called off the main thread.
     */
    fun verifyGeminiApiKey(apiKey: String): VerifyResult {
        val trimmed = apiKey.trim()
        if (trimmed.isBlank() || trimmed == PLACEHOLDER_KEY) {
            return VerifyResult.Invalid("API key khali ya placeholder hai.")
        }
        return try {
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1&key=$trimmed")
                .get()
                .build()
            verifyClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    VerifyResult.Valid
                } else {
                    val body = response.body?.string().orEmpty()
                    val apiMessage = try {
                        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    val detail = apiMessage.ifBlank { "HTTP ${response.code} ${response.message}" }
                    if (response.code in 400..499) {
                        VerifyResult.Invalid(detail)
                    } else {
                        VerifyResult.NetworkWarning(detail)
                    }
                }
            }
        } catch (e: Exception) {
            VerifyResult.NetworkWarning(e.message ?: "Network unreachable")
        }
    }
}

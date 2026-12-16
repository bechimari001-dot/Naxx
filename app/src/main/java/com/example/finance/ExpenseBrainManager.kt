package com.example.finance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.ApiKeyStore
import com.example.data.MaxRepository
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object ExpenseBrainManager {
    private const val TAG = "ExpenseBrain"
    private val recentAlerts = ConcurrentHashMap<String, Long>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val paymentPackages = setOf(
        "com.phonepe.app",
        "com.google.android.apps.nbu.paisa.user",
        "net.one97.paytm",
        "in.org.npci.upiapp",
        "com.dreamplug.androidapp",
        "in.amazon.mShop.android.shopping"
    )

    fun tryCaptureFromNotification(
        context: Context,
        pkg: String,
        title: String,
        text: String
    ) {
        val combined = "$title $text"
        val lower = combined.lowercase(Locale.US)

        val isPaymentSource = pkg in paymentPackages ||
            lower.contains("debited") ||
            lower.contains("paid to") ||
            lower.contains("sent rs") ||
            lower.contains("upi") ||
            lower.contains("spent")

        if (!isPaymentSource) return
        // Ignore credited/received/OTP notifications
        if (lower.contains("credited") || lower.contains("received") || lower.contains("otp")) return

        val amountMatch = Regex("(?:rs\\.?|inr|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)", RegexOption.IGNORE_CASE)
            .find(combined) ?: return
        val amount = amountMatch.groupValues[1].replace(",", "").toDoubleOrNull() ?: return
        if (amount <= 0.0 || amount > 10_000_000.0) return

        val now = System.currentTimeMillis()
        val dedupeKey = "$amount|${title.take(30)}"
        if (now - (recentAlerts[dedupeKey] ?: 0L) < 60_000L) return
        recentAlerts[dedupeKey] = now

        val merchant = extractMerchant(title, text)
        val category = inferCategory("$merchant $combined")
        MaxRepository.addExpenseAsync(
            context = context,
            merchant = merchant,
            amount = amount,
            category = category,
            note = text.take(160)
        )
    }

    private fun extractMerchant(title: String, text: String): String {
        val paidTo = Regex("(?:paid to|to|at)\\s+([A-Za-z0-9 &._-]{2,32})", RegexOption.IGNORE_CASE)
            .find("$title $text")
            ?.groupValues?.getOrNull(1)
            ?.trim()
        return paidTo?.takeIf { it.isNotBlank() }
            ?: title.takeIf { it.isNotBlank() && !it.contains("UPI", ignoreCase = true) }
            ?: "UPI Payment"
    }

    fun inferCategory(text: String): String {
        val l = text.lowercase(Locale.US)
        return when {
            l.contains("swiggy") || l.contains("zomato") || l.contains("food") ||
                l.contains("cafe") || l.contains("tea") || l.contains("chai") ||
                l.contains("restaurant") || l.contains("hotel") -> "Food"
            l.contains("uber") || l.contains("ola") || l.contains("rapido") ||
                l.contains("petrol") || l.contains("fuel") || l.contains("metro") ||
                l.contains("irctc") -> "Travel"
            l.contains("amazon") || l.contains("flipkart") || l.contains("myntra") ||
                l.contains("mart") || l.contains("store") -> "Shopping"
            l.contains("electricity") || l.contains("recharge") || l.contains("jio") ||
                l.contains("airtel") || l.contains("bill") || l.contains("wifi") -> "Bills"
            else -> "General"
        }
    }

    fun extractExpenseFromImageUri(context: Context, uri: Uri): String {
        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) {
            return "Bill scan ke liye Gemini API key chahiye, Sir."
        }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1280) sample *= 2
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return "Receipt image read nahi ho paayi, Sir."

            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
            bmp.recycle()
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

            val prompt = "Extract total expense from this receipt or UPI payment screenshot. Return strictly JSON only: " +
                "{\"merchant\":\"string\",\"amount\":number,\"category\":\"Food|Travel|Shopping|Bills|General\",\"note\":\"short detail\"}"

            val body = JSONObject().apply {
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.1)
                    put("maxOutputTokens", 180)
                    put("responseMimeType", "application/json")
                })
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply { put("text", prompt) })
                            put(JSONObject().apply {
                                put("inlineData", JSONObject().apply {
                                    put("mimeType", "image/jpeg")
                                    put("data", b64)
                                })
                            })
                        })
                    })
                })
            }

            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return "Bill scan failed (${resp.code}), Sir."
                val raw = JSONObject(resp.body?.string().orEmpty())
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                    ?.optJSONObject(0)?.optString("text").orEmpty()
                val parsed = JSONObject(raw)
                val merchant = parsed.optString("merchant", "Receipt").ifBlank { "Receipt" }
                val amount = parsed.optDouble("amount", 0.0)
                val cat = parsed.optString("category", "General").ifBlank { "General" }
                val note = parsed.optString("note", "Scanned bill")
                if (amount <= 0.0) return "Receipt me valid amount nahi mila, Sir."
                MaxRepository.addExpenseAsync(context, merchant, amount, cat, note)
                "Bill scan save ho gaya Sir: Rs.${amount.toInt()} at $merchant ($cat)."
            }
        } catch (e: Exception) {
            Log.w(TAG, "Receipt scan error: ${e.message}")
            "Receipt scan error: ${e.message}"
        }
    }

    fun querySpendingSummary(context: Context, filterQuery: String = ""): String {
        val list = runBlocking { MaxRepository.getExpensesSnapshot(context) }
        if (list.isEmpty()) {
            return "Abhi koi expense record nahi hua hai, Sir."
        }

        val lower = filterQuery.lowercase(Locale.US)
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        val todayStart = cal.timeInMillis

        val monthStart = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
        }.timeInMillis

        val scoped = when {
            lower.contains("aaj") || lower.contains("today") -> list.filter { it.timestamp >= todayStart }
            lower.contains("month") || lower.contains("mahina") -> list.filter { it.timestamp >= monthStart }
            lower.contains("food") -> list.filter { it.category.equals("Food", true) }
            lower.contains("travel") -> list.filter { it.category.equals("Travel", true) }
            lower.contains("shopping") -> list.filter { it.category.equals("Shopping", true) }
            lower.contains("bill") -> list.filter { it.category.equals("Bills", true) }
            else -> list
        }

        val total = scoped.sumOf { it.amount }
        val latest = scoped.take(3).joinToString(", ") { "${it.merchant} Rs.${it.amount.toInt()}" }
        return "Total kharch Rs.${total.toInt()} (${scoped.size} entries), Sir. Recent: $latest."
    }
}

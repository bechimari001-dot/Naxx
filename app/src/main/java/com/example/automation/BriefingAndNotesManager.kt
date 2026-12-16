package com.example.automation

import android.content.Context
import android.util.Log
import com.example.ApiKeyStore
import com.example.DeviceTelemetryHelper
import com.example.HinglishTransliterator
import com.example.ZoyaStateManager
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import com.example.security.ScamGuardManager
import com.example.weather.WeatherRepository
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class ExtractedWorkNotesResult(
    val summary: String,
    val extractedTasks: List<String>
)

object BriefingAndNotesManager {
    private const val TAG = "BriefingAndNotes"
    private const val PREFS_NAME = "max_briefing_prefs"
    private const val KEY_LAST_MORNING_DATE = "last_morning_briefing_date"
    private const val KEY_LAST_NIGHT_DATE = "last_night_briefing_date"

    private val executor = Executors.newSingleThreadExecutor()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun buildDailyBriefing(context: Context, speakAloud: Boolean = true): String {
        val snap = DeviceTelemetryHelper.captureNow(context)
        val cal = Calendar.getInstance(TimeZone.getDefault())
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 4..11 -> "Good morning, Sir"
            in 12..16 -> "Good afternoon, Sir"
            in 17..20 -> "Good evening, Sir"
            else -> "Good night, Sir"
        }

        val weather = try {
            WeatherRepository.fetchCurrentWeather(context)
        } catch (_: Exception) {
            null
        }
        val weatherPart = if (weather?.temperatureC != null) {
            "${weather.locationLabel} me mausam ${weather.conditionLabel} aur ${weather.temperatureC} degree Celsius hai."
        } else {
            ""
        }

        val tasks = runBlocking { MaxRepository.getTasksSnapshot(context) }
        val pending = tasks.filter { it.status == "PENDING" }
        val taskPart = if (pending.isEmpty()) {
            "Aaj koi pending task baki nahi hai."
        } else {
            val top = pending.take(2).joinToString(", ") { it.summary.take(35) }
            "${pending.size} kaam pending hain: $top."
        }

        val expenses = runBlocking { MaxRepository.getExpensesSnapshot(context) }
        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }.timeInMillis
        val todaySpend = expenses.filter { it.timestamp >= todayStart }.sumOf { it.amount }.toInt()
        val expensePart = if (todaySpend > 0) "Aaj ka kharch Rs.$todaySpend record hua hai." else ""

        val scamCount = ScamGuardManager.alerts.value.size
        val secPart = if (scamCount > 0) "Savdhani: $scamCount scam alert detect hue hain." else ""

        val batPart = if (snap.batteryPercent >= 0) {
            "Mobile ${snap.batteryPercent}% charge hai (${if (snap.isCharging) "charging par hai" else "charging off"})."
        } else ""

        val fullBriefing = listOf(
            "$greeting! Abhi ${snap.formattedTime} baj rahe hain, aaj ${snap.formattedDate} hai.",
            batPart,
            weatherPart,
            taskPart,
            expensePart,
            secPart
        ).filter { it.isNotBlank() }.joinToString(" ")

        ZoyaStateManager.updateTranscript(fullBriefing)
        if (speakAloud) {
            ZoyaStateManager.backgroundService?.speakAloud(fullBriefing)
        }
        MaxRepository.logActivityAsync(context, "Daily Voice Briefing", fullBriefing.take(150), "UI")
        return fullBriefing
    }

    fun maybeTriggerUnlockBriefing(context: Context) {
        if (!UserPrefsStore.isMorningNightBriefingEnabled(context)) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val cal = Calendar.getInstance(TimeZone.getDefault())
        val hour = cal.get(Calendar.HOUR_OF_DAY)

        val shouldSpeakMorning = hour in 5..11 && prefs.getString(KEY_LAST_MORNING_DATE, "") != today
        val shouldSpeakNight = hour in 21..23 && prefs.getString(KEY_LAST_NIGHT_DATE, "") != today

        if (shouldSpeakMorning) {
            prefs.edit().putString(KEY_LAST_MORNING_DATE, today).apply()
            executor.execute { buildDailyBriefing(context, speakAloud = true) }
        } else if (shouldSpeakNight) {
            prefs.edit().putString(KEY_LAST_NIGHT_DATE, today).apply()
            executor.execute { buildDailyBriefing(context, speakAloud = true) }
        }
    }

    fun summarizeNotesAndExtractTasks(context: Context, transcript: String): ExtractedWorkNotesResult {
        val clean = transcript.trim()
        if (clean.length < 6) {
            return ExtractedWorkNotesResult("Pehle kuch bolkar ya likhkar kaam/meeting notes record karein, Sir.", emptyList())
        }

        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) {
            val savedTask = TaskTrackerManager.addManualTask(context, clean.take(100))
            return ExtractedWorkNotesResult("Offline note saved as task, Sir: $savedTask", listOf(clean.take(100)))
        }

        return try {
            val prompt = """
                You are Max, assisting Sir (who manages majduri / kaam work and daily chores).
                Summarize these spoken notes cleanly in concise Hinglish bullets (addressing Sir), AND extract clear actionable pending tasks or deadlines into an array.
                Notes:
                "$clean"

                Return ONLY JSON:
                {"summary":"short Hinglish bullet summary for Sir","actionItems":["task 1","task 2"]}
            """.trimIndent()

            val body = JSONObject().apply {
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.25)
                    put("maxOutputTokens", 320)
                    put("responseMimeType", "application/json")
                    put("thinkingConfig", JSONObject().apply { put("thinkingBudget", 0) })
                })
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply { put("text", prompt) })
                        })
                    })
                })
            }

            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val fallback = "Notes save ho gaye, Sir: ${clean.take(120)}"
                    MaxRepository.saveMemoryAsync(context, clean.take(240), "WorkNotes")
                    return ExtractedWorkNotesResult(fallback, emptyList())
                }
                val outText = JSONObject(raw)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                    ?.optJSONObject(0)?.optString("text")
                    ?.trim()
                    .orEmpty()
                val json = JSONObject(outText)
                val summary = HinglishTransliterator.toHinglish(json.optString("summary", clean.take(140))).trim()
                val arr = json.optJSONArray("actionItems") ?: JSONArray()
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val t = HinglishTransliterator.toHinglish(arr.optString(i, "")).trim()
                        if (t.isNotBlank()) add(t)
                    }
                }

                MaxRepository.saveMemoryAsync(context, "Work/Meeting Notes: $summary", "WorkNotes")
                items.forEach { taskTitle ->
                    TaskTrackerManager.addManualTask(context, taskTitle)
                }
                MaxRepository.logActivityAsync(
                    context,
                    "Notes Summarized (${items.size} Tasks)",
                    summary.take(150),
                    "Memory"
                )
                val finalMsg = "$summary (${items.size} action tasks save ho gaye hain, Sir.)"
                ZoyaStateManager.updateTranscript(finalMsg)
                ZoyaStateManager.backgroundService?.speakAloud(finalMsg)
                ExtractedWorkNotesResult(summary, items)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Notes summary failed: ${e.message}")
            MaxRepository.saveMemoryAsync(context, clean.take(220), "WorkNotes")
            ExtractedWorkNotesResult("Notes memory me save kar liye hain, Sir.", emptyList())
        }
    }
}

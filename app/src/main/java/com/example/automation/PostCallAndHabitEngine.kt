package com.example.automation

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.ZoyaStateManager
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.Executors

data class HabitInsight(
    val appPackage: String,
    val hourBucket: Int,
    val count: Int,
    val suggestion: String
)

object PostCallAndHabitEngine {
    private const val TAG = "PostCallHabitEngine"
    private const val PREFS_NAME = "max_habit_engine_prefs"
    private const val KEY_HABIT_MAP = "habit_counts_json"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var isStarted = false
    @Volatile
    private var wasInPhoneCall = false
    @Volatile
    private var callStartedAt = 0L

    private var lastSuggestedKey = ""

    private val _insights = MutableStateFlow<List<HabitInsight>>(emptyList())
    val insights: StateFlow<List<HabitInsight>> = _insights

    private val callMonitorRunnable = object : Runnable {
        override fun run() {
            val ctx = appContext
            if (isStarted && ctx != null) {
                checkCallTransition(ctx)
                mainHandler.postDelayed(this, 2000L)
            }
        }
    }

    fun start(context: Context) {
        if (isStarted) return
        appContext = context.applicationContext
        isStarted = true
        refreshInsights(context.applicationContext)
        mainHandler.removeCallbacks(callMonitorRunnable)
        mainHandler.postDelayed(callMonitorRunnable, 2500L)
    }

    fun stop() {
        isStarted = false
        mainHandler.removeCallbacks(callMonitorRunnable)
    }

    private fun checkCallTransition(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val mode = try { am.mode } catch (_: Exception) { AudioManager.MODE_NORMAL }
        val inCallNow = mode == AudioManager.MODE_IN_CALL
        if (inCallNow && !wasInPhoneCall) {
            wasInPhoneCall = true
            callStartedAt = System.currentTimeMillis()
        } else if (!inCallNow && wasInPhoneCall) {
            wasInPhoneCall = false
            val durationSec = ((System.currentTimeMillis() - callStartedAt) / 1000L).coerceAtLeast(0L)
            if (durationSec >= 8L && UserPrefsStore.isPostCallMemoryEnabled(context)) {
                onPhoneCallEnded(context, durationSec)
            }
        }
    }

    private fun onPhoneCallEnded(context: Context, durationSec: Long) {
        val msg = "Sir, ${durationSec}s ki call khatam ho gayi — koi follow-up ya task note karun?"
        MaxRepository.logActivityAsync(
            context,
            "Post-Call Follow-Up Ready",
            "Call ended (${durationSec}s) — ready to note action items",
            "Call"
        )
        MaxRepository.recordTaskAsync(
            context,
            "Post-call follow-up (${durationSec}s call)",
            "Call finished (${durationSec}s) — ask Max to save notes or WhatsApp follow-up",
            "PENDING",
            "Waiting for Sir's follow-up instruction"
        )
        ZoyaStateManager.updateTranscript(msg)
        ZoyaStateManager.backgroundService?.speakAloud(msg)
    }

    fun onForegroundAppChanged(context: Context, pkg: String) {
        if (pkg.isBlank() || pkg == context.packageName || pkg.contains("launcher") || pkg.contains("systemui")) return
        if (!UserPrefsStore.isProactiveHabitEnabled(context)) return

        executor.execute {
            try {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val map = JSONObject(prefs.getString(KEY_HABIT_MAP, "{}").orEmpty())
                val key = "$pkg|$hour"
                val newCount = map.optInt(key, 0) + 1
                map.put(key, newCount)
                prefs.edit().putString(KEY_HABIT_MAP, map.toString()).apply()

                refreshInsights(context)

                // Proactive contextual hint once a habit crosses threshold (every 5 launches, not repetitive)
                if (newCount >= 4 && newCount % 5 == 0 && lastSuggestedKey != key) {
                    lastSuggestedKey = key
                    val appLabel = pkg.substringAfterLast('.')
                    val suggestion = buildHabitSuggestion(appLabel, hour)
                    MaxRepository.logActivityAsync(context, "Habit Pattern Learned", "$appLabel at $hour:00 — $suggestion", "UI")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Habit track error: ${e.message}")
            }
        }
    }

    private fun buildHabitSuggestion(appLabel: String, hour: Int): String {
        return when {
            appLabel.contains("spotify", true) || appLabel.contains("youtube", true) ->
                "Sir aksar $hour baje $appLabel chalate hain — 1-tap macro set kar sakte hain."
            appLabel.contains("maps", true) ->
                "Aap aksar is waqt Maps use karte hain — Driving Mode macro ready hai."
            hour >= 22 || hour <= 5 ->
                "Late night usage ($appLabel) — Night Mode enable karne ke liye bolein."
            else ->
                "Is time ($hour:00) par $appLabel routine habit me add ho gaya hai."
        }
    }

    fun refreshInsights(context: Context): List<HabitInsight> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val map = try { JSONObject(prefs.getString(KEY_HABIT_MAP, "{}").orEmpty()) } catch (_: Exception) { JSONObject() }
        val list = mutableListOf<HabitInsight>()
        val keys = map.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val count = map.optInt(k, 0)
            if (count >= 2) {
                val parts = k.split("|")
                val pkg = parts.getOrNull(0).orEmpty()
                val hr = parts.getOrNull(1)?.toIntOrNull() ?: 12
                list.add(
                    HabitInsight(
                        appPackage = pkg.substringAfterLast('.'),
                        hourBucket = hr,
                        count = count,
                        suggestion = buildHabitSuggestion(pkg.substringAfterLast('.'), hr)
                    )
                )
            }
        }
        val sorted = list.sortedByDescending { it.count }.take(12)
        _insights.value = sorted
        return sorted
    }
}

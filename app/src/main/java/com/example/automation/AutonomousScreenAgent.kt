package com.example.automation

import android.content.Context
import android.util.Log
import com.example.ApiKeyStore
import com.example.HinglishTransliterator
import com.example.ToolExecutionEngine
import com.example.ZoyaStateManager
import com.example.accessibility.MaxAccessibilityService
import com.example.data.MaxRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class AutonomousAgentUiState(
    val isRunning: Boolean = false,
    val currentGoal: String = "",
    val statusLog: String = "Ready — Sir koi bhi multi-step phone kaam dein.",
    val pendingConfirmationLabel: String? = null,
    val pendingGoalToResume: String? = null
)

object AutonomousScreenAgent {
    private const val TAG = "AutonomousScreenAgent"
    private const val MAX_STEPS = 6

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val executor = Executors.newSingleThreadExecutor()
    private val cancelFlag = AtomicBoolean(false)

    private val _uiState = MutableStateFlow(AutonomousAgentUiState())
    val uiState: StateFlow<AutonomousAgentUiState> = _uiState

    private val sensitiveKeywords = listOf(
        "pay", "pay now", "proceed to pay", "buy now", "checkout",
        "place order", "send money", "confirm payment", "transfer",
        "delete account", "remove account", "upi pin"
    )

    fun startAsync(context: Context, goal: String) {
        executor.execute {
            runTask(context, goal, allowSensitiveStep = false)
        }
    }

    fun confirmAndResume(context: Context) {
        val pendingGoal = _uiState.value.pendingGoalToResume ?: _uiState.value.currentGoal
        if (pendingGoal.isBlank()) return
        executor.execute {
            runTask(context, pendingGoal, allowSensitiveStep = true)
        }
    }

    fun stop() {
        cancelFlag.set(true)
        _uiState.value = _uiState.value.copy(
            isRunning = false,
            pendingConfirmationLabel = null,
            pendingGoalToResume = null,
            statusLog = "Auto-Pilot ruk gaya, Sir."
        )
    }

    fun runTask(context: Context, rawGoal: String, allowSensitiveStep: Boolean = false): String {
        val goal = rawGoal.trim()
        if (goal.isBlank()) return "Kya kaam screen par karna hai woh batayein, Sir."

        val svc = MaxAccessibilityService.instance
        if (svc == null) {
            MaxAccessibilityService.openAccessibilitySettings(context)
            val msg = "Auto-Pilot ke liye Accessibility Service ON karein, Sir."
            _uiState.value = AutonomousAgentUiState(isRunning = false, currentGoal = goal, statusLog = msg)
            return msg
        }

        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) {
            val msg = "Auto-Pilot ke liye Gemini API key dalein, Sir."
            _uiState.value = AutonomousAgentUiState(isRunning = false, currentGoal = goal, statusLog = msg)
            return msg
        }

        cancelFlag.set(false)
        val taskId = TaskTrackerManager.recordStart(context, "Auto-Pilot: $goal")
        _uiState.value = AutonomousAgentUiState(
            isRunning = true,
            currentGoal = goal,
            statusLog = "Screen padh kar steps chalu kar raha hoon, Sir...",
            pendingConfirmationLabel = null,
            pendingGoalToResume = null
        )

        val history = mutableListOf<String>()
        var sensitiveConsumed = allowSensitiveStep

        try {
            for (step in 1..MAX_STEPS) {
                if (cancelFlag.get()) {
                    TaskTrackerManager.markFailed(context, taskId, "Stopped by Sir")
                    return "Auto-Pilot rok diya gaya, Sir."
                }

                val screenDump = svc.describeDetailedScreenForAgent()
                val decision = askNextStep(apiKey, goal, screenDump, history)
                if (decision == null) {
                    val fail = "Step $step par screen decision nahi mil paaya, Sir."
                    _uiState.value = _uiState.value.copy(isRunning = false, statusLog = fail)
                    TaskTrackerManager.markFailed(context, taskId, fail)
                    return fail
                }

                val action = decision.optString("action", "done").lowercase().trim()
                val target = decision.optString("target", "").trim()
                val textInput = decision.optString("text", "").trim()
                val reason = HinglishTransliterator.toHinglish(decision.optString("reason", "")).trim()

                Log.d(TAG, "Step $step -> action=$action target=$target text=$textInput reason=$reason")

                val targetLower = "$target $reason".lowercase()
                val isSensitiveTarget = sensitiveKeywords.any { targetLower.contains(it) }
                if ((action == "confirm_sensitive" || isSensitiveTarget) && !sensitiveConsumed) {
                    val label = target.ifBlank { reason.ifBlank { "Payment / Sensitive Action" } }
                    val pauseMsg = "Sir, '$label' sensitive step (payment/delete) par Auto-Pilot ruka hai — aage badhne ke liye Confirm dabayein."
                    _uiState.value = _uiState.value.copy(
                        isRunning = false,
                        statusLog = pauseMsg,
                        pendingConfirmationLabel = label,
                        pendingGoalToResume = goal
                    )
                    ZoyaStateManager.updateTranscript(pauseMsg)
                    ZoyaStateManager.backgroundService?.speakAloud(pauseMsg)
                    return pauseMsg
                }
                if (isSensitiveTarget && sensitiveConsumed) {
                    sensitiveConsumed = false
                }

                if (action == "done") {
                    val doneMsg = reason.ifBlank { "'$goal' task poora ho gaya hai, Sir." }
                    _uiState.value = _uiState.value.copy(isRunning = false, statusLog = doneMsg)
                    MaxRepository.logActivityAsync(context, "Auto-Pilot Completed", "$goal -> $doneMsg", "UI")
                    TaskTrackerManager.markCompleted(context, taskId, doneMsg)
                    ZoyaStateManager.updateTranscript(doneMsg)
                    ZoyaStateManager.backgroundService?.speakAloud(doneMsg)
                    return doneMsg
                }

                _uiState.value = _uiState.value.copy(
                    statusLog = "Step $step/$MAX_STEPS: ${reason.ifBlank { "$action $target" }}"
                )

                val ok = when (action) {
                    "open_app" -> {
                        ToolExecutionEngine.openApp(context, target)
                        true
                    }
                    "click" -> svc.clickElementByText(target)
                    "type" -> {
                        if (target.isNotBlank()) {
                            svc.clickElementByText(target)
                            Thread.sleep(350L)
                        }
                        svc.typeTextInFocusedOrEditField(textInput)
                    }
                    "scroll_down", "swipe_up" -> svc.scrollScreen(forward = true)
                    "scroll_up", "swipe_down" -> svc.scrollScreen(forward = false)
                    "back" -> svc.performBackAction()
                    "home" -> svc.performHomeAction()
                    else -> false
                }

                history.add("Step $step: $action('$target', '$textInput') -> ok=$ok")
                Thread.sleep(950L)
            }

            val summary = "Sir, $MAX_STEPS steps chala diye hain — screen check kar lein."
            _uiState.value = _uiState.value.copy(isRunning = false, statusLog = summary)
            MaxRepository.logActivityAsync(context, "Auto-Pilot Finished", "$goal ($MAX_STEPS steps)", "UI")
            TaskTrackerManager.markCompleted(context, taskId, summary)
            ZoyaStateManager.updateTranscript(summary)
            ZoyaStateManager.backgroundService?.speakAloud(summary)
            return summary
        } catch (e: Exception) {
            val err = "Auto-Pilot error: ${e.message ?: "failed"}, Sir."
            _uiState.value = _uiState.value.copy(isRunning = false, statusLog = err)
            TaskTrackerManager.markFailed(context, taskId, err)
            return err
        }
    }

    private fun askNextStep(
        apiKey: String,
        goal: String,
        screenDump: String,
        history: List<String>
    ): JSONObject? {
        return try {
            val historyText = if (history.isEmpty()) "None" else history.joinToString("\n")
            val prompt = """
                You are an Android Accessibility Auto-Pilot agent controlling the phone screen step-by-step for Sir.
                Goal: "$goal"
                Previous Steps:
                $historyText

                Current Live Screen UI:
                $screenDump

                Decide the SINGLE NEXT JSON action. Allowed actions:
                - "open_app" (put app name in "target")
                - "click" (put exact visible button/item text from Screen UI in "target")
                - "type" (put optional field hint in "target" and exact text to type in "text")
                - "scroll_down" or "scroll_up"
                - "back" or "home"
                - "confirm_sensitive" (MANDATORY before clicking any Pay, Buy Now, Checkout, Place Order, Send Money, UPI, or Delete Account button)
                - "done" (when the goal is completely finished, explain result in "reason" in short Hinglish addressing Sir)

                Respond ONLY with raw JSON:
                {"action":"click","target":"...","text":"","reason":"short Hinglish reason"}
            """.trimIndent()

            val body = JSONObject().apply {
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.15)
                    put("maxOutputTokens", 180)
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
                if (!resp.isSuccessful) return null
                val raw = JSONObject(resp.body?.string().orEmpty())
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                    ?.optJSONObject(0)?.optString("text")
                    ?.trim()
                    .orEmpty()
                if (raw.isBlank()) return null
                JSONObject(raw)
            }
        } catch (e: Exception) {
            Log.w(TAG, "askNextStep failed: ${e.message}")
            null
        }
    }
}

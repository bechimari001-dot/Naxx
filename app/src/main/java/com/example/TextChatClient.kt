package com.example

import android.content.Context
import android.util.Base64
import com.example.automation.TaskTrackerManager
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import com.example.offline.OfflineAiBrain
import com.example.screen.ScreenShareManager
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Handles typed Chat tab & routine commands seamlessly:
 * - Routes into active Live WebSocket session if open.
 * - Executes ultra-fast local commands in <30ms & tracks task completion status.
 * - Falls back cleanly to OfflineAiBrain when internet is off or key is missing.
 * - Uses Gemini REST generateContent (gemini-2.5-flash) with full toolset & natural TTS option.
 */
object TextChatClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun sendUserText(context: Context, userText: String, speakReply: Boolean = false): String {
        val cleaned = userText.trim()
        if (cleaned.isEmpty()) return ""

        // If a live voice session is active, send into it directly
        val activeLive = ZoyaStateManager.backgroundService?.sendTextToLiveSession(cleaned) == true
        if (activeLive) {
            return "Sent to active live session."
        }

        // Ultra-fast <30ms local dispatch for instant hardware/gesture/media/macro commands
        FastLocalCommandRouter.tryExecuteInstant(context, cleaned)?.let { instantResult ->
            MaxRepository.logChatAsync(context, "user", cleaned)
            ZoyaStateManager.updateUserTranscript(cleaned)
            val reply = HinglishTransliterator.toHinglish(instantResult)
            ZoyaStateManager.updateTranscript(reply)
            MaxRepository.logChatAsync(context, "assistant", reply)
            if (!cleaned.contains("pichli", true) && !cleaned.contains("kya kaha", true)) {
                MaxRepository.recordTaskAsync(context, cleaned, cleaned.take(120), "COMPLETED", reply)
            }
            if (speakReply) {
                ZoyaStateManager.backgroundService?.speakAloud(reply)
            }
            return reply
        }

        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        val hasNet = OfflineAiBrain.isInternetAvailable(context)
        if (!hasNet || apiKey.isBlank()) {
            MaxRepository.logChatAsync(context, "user", cleaned)
            ZoyaStateManager.updateUserTranscript(cleaned)
            val offlineReply = HinglishTransliterator.toHinglish(OfflineAiBrain.handleOfflineQuery(context, cleaned))
            ZoyaStateManager.updateTranscript(offlineReply)
            MaxRepository.logChatAsync(context, "assistant", offlineReply)
            MaxRepository.recordTaskAsync(context, cleaned, cleaned.take(120), "COMPLETED", offlineReply)
            if (speakReply) {
                ZoyaStateManager.backgroundService?.speakAloud(offlineReply)
            }
            return offlineReply
        }

        MaxRepository.logChatAsync(context, "user", cleaned)
        ZoyaStateManager.updateUserTranscript(cleaned)
        ZoyaStateManager.updateTranscript("Max kar raha hai...")

        val taskId = if (!cleaned.contains("pichli", true) && !cleaned.contains("kya kaha", true)) {
            TaskTrackerManager.recordStart(context, cleaned)
        } else {
            -1L
        }

        return try {
            val language = UserPrefsStore.getLanguage(context)
            val memories = runBlocking { MaxRepository.getMemoriesSnapshot(context) }
            val memoryNote = if (memories.isEmpty()) "" else {
                " Saved user memories: " + memories.take(10).joinToString("; ") { "[${it.category}] ${it.content}" }
            }
            val screenNote = try {
                com.example.accessibility.MaxAccessibilityService.instance?.describeVisibleScreen()?.let {
                    " Live Screen Context: $it."
                }.orEmpty()
            } catch (_: Exception) { "" }

            val telemetryNote = DeviceTelemetryHelper.formatPromptContext(context)
            val sysText = "You are Max, an ultra-fast (0.5s action speed), loyal Jarvis-class male AI assistant helping the user (who works on majduri/kaam field work—never assume gym). " +
                "CREATOR IDENTITY RULE: If anyone asks who built/created/developed you ('tumko kisne banaya'), ALWAYS answer proudly: 'Mujhe AI Programming Developer SULTAN Ji ne banaya hai, Sir.' " +
                "ALWAYS address the user respectfully as 'Sir' in every single reply (never Boss or buddy). " +
                "DIRECT ANSWER & QUIET RULE: Give a straight, accurate answer or execute the matching tool IMMEDIATELY, report exact real-time completion AFTER the action finishes, and NEVER ask follow-up filler questions like 'Kya main aur kuch karun?'. " +
                "$telemetryNote Never guess time, date, or battery—use the live telemetry or getRealTimeClockAndTelemetry tool. " +
                "Reply in ${language.instructionHint} " +
                "You HAVE full working Android tools for calls, YouTube/Spotify, WhatsApp/SMS/Email, WhatsApp Auto-Reply + Custom Introduction (configureWhatsAppAutoReply), Power Macros & App Tap Recorder (runPowerOrAppMacro, startAppTapRecorder), Multi-Step Autonomous Screen Agent (runAutonomousScreenTask), Daily Morning/Night Briefing (getDailyBriefing), Expense Brain (queryOrAddExpense), Task Status & Recall 'pichli bar kya kaha tha / kya hua / kya baki hai' (manageTaskTracker), Cross-Device Cloud Sync Ping (sendCrossDeviceCloudPing), Maps navigation & parking, Flashlight/Volume/Brightness/Wi-Fi/Bluetooth/DND, Alarm/Timer, Camera, Live Camera Vision, Smart Routines, Safe File Vault, Screenshot, Lock Screen, Swipe (up/down/left/right), Battery/Time/Date, Clipboard, Play Store/Uninstall, Wikipedia/Web Summary, Mini Website Builder, Notifications, Emergency SOS, and Screen UI automation.$memoryNote$screenNote"

            val userParts = JSONArray().apply {
                put(JSONObject().apply { put("text", cleaned) })
                ScreenShareManager.latestJpegBytes?.let { jpeg ->
                    put(JSONObject().apply {
                        put("inlineData", JSONObject().apply {
                            put("mimeType", "image/jpeg")
                            put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
                        })
                    })
                }
            }

            val contents = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", userParts)
                })
            }

            var finalReply = executeRestLoop(context, apiKey, sysText, contents, depth = 0)
            finalReply = HinglishTransliterator.toHinglish(finalReply).trim()
                .ifBlank { "Done, Sir!" }

            ZoyaStateManager.updateTranscript(finalReply)
            MaxRepository.logChatAsync(context, "assistant", finalReply)
            TaskTrackerManager.markCompleted(context, taskId, finalReply)
            if (speakReply) {
                ZoyaStateManager.backgroundService?.speakAloud(finalReply)
            }
            finalReply
        } catch (e: Exception) {
            val err = "Max text error: ${e.message ?: "Network failure"}"
            ZoyaStateManager.updateTranscript(err)
            MaxRepository.logChatAsync(context, "assistant", err)
            TaskTrackerManager.markFailed(context, taskId, err)
            err
        }
    }

    private fun executeRestLoop(
        context: Context,
        apiKey: String,
        sysText: String,
        contents: JSONArray,
        depth: Int
    ): String {
        if (depth > 3) return "Task complete, Sir."

        val bodyJson = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply { put(JSONObject().apply { put("text", sysText) }) })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.35)
                put("maxOutputTokens", 240)
                put("thinkingConfig", JSONObject().apply {
                    put("thinkingBudget", 0)
                })
            })
            put("contents", contents)
            put("tools", JSONArray().apply {
                put(JSONObject().apply {
                    put("functionDeclarations", LiveSessionManager.buildToolDeclarations())
                })
            })
        }

        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = try {
                    JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                } catch (_: Exception) { "" }
                return msg.ifBlank { "API Error (${resp.code})" }
            }

            val json = JSONObject(raw)
            val candidate = json.optJSONArray("candidates")?.optJSONObject(0) ?: return "No response."
            val modelContent = candidate.optJSONObject("content") ?: return "No content."
            val parts = modelContent.optJSONArray("parts") ?: return "Empty reply."

            val functionCalls = mutableListOf<Pair<String, JSONObject>>()
            val textParts = mutableListOf<String>()

            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (part.has("functionCall")) {
                    val fc = part.getJSONObject("functionCall")
                    val name = fc.getString("name")
                    val args = fc.optJSONObject("args") ?: JSONObject()
                    functionCalls.add(name to args)
                } else if (part.has("text")) {
                    textParts.add(part.getString("text"))
                }
            }

            if (functionCalls.isEmpty()) {
                return textParts.joinToString("\n").trim()
            }

            contents.put(modelContent)
            val toolResponseParts = JSONArray()
            for ((fnName, fnArgs) in functionCalls) {
                val result = LiveSessionManager.executeToolByName(context, fnName, fnArgs)
                toolResponseParts.put(JSONObject().apply {
                    put("functionResponse", JSONObject().apply {
                        put("name", fnName)
                        put("response", JSONObject().apply { put("result", result) })
                    })
                })
            }
            contents.put(JSONObject().apply {
                put("role", "user")
                put("parts", toolResponseParts)
            })

            return executeRestLoop(context, apiKey, sysText, contents, depth + 1)
        }
    }
}

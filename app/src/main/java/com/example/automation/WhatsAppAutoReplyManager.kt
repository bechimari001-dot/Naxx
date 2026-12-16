package com.example.automation

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.ApiKeyStore
import com.example.HinglishTransliterator
import com.example.ZoyaStateManager
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class AutoReplyEvent(
    val id: Long = System.currentTimeMillis(),
    val appLabel: String,
    val sender: String,
    val incomingText: String,
    val sentReply: String,
    val timestamp: Long = System.currentTimeMillis()
)

object WhatsAppAutoReplyManager {
    private const val TAG = "WhatsAppAutoReply"

    private val supportedPackages = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.instagram.android",
        "org.telegram.messenger"
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val lastReplyTimes = ConcurrentHashMap<String, Long>()
    private val recentProcessedMessages = ConcurrentHashMap<String, Long>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val _recentReplies = MutableStateFlow<List<AutoReplyEvent>>(emptyList())
    val recentReplies: StateFlow<List<AutoReplyEvent>> = _recentReplies

    fun handleIncomingNotification(context: Context, sbn: StatusBarNotification) {
        val pkg = sbn.packageName?.lowercase().orEmpty()
        if (pkg !in supportedPackages) return
        if (!UserPrefsStore.isWhatsAppAutoReplyEnabled(context)) return

        val notif = sbn.notification ?: return
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notif.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        var msgText = (extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()).orEmpty().trim()
        @Suppress("DEPRECATION")
        val msgArray = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if ((msgText.isBlank() || Regex("^\\d+\\s+new messages?$").matches(msgText.lowercase())) &&
            msgArray != null && msgArray.isNotEmpty()
        ) {
            val lastBundle = msgArray.lastOrNull() as? Bundle
            val bundleText = lastBundle?.getCharSequence("text")?.toString()?.trim().orEmpty()
            if (bundleText.isNotBlank()) {
                msgText = bundleText
            }
        }

        if (sender.isBlank() || msgText.isBlank()) return
        if (sender.equals("You", ignoreCase = true) || sender.equals("WhatsApp", ignoreCase = true)) return

        val lowerMsg = msgText.lowercase()
        // Never auto-reply to OTPs, bank codes, or aggregate notification summaries
        if (lowerMsg.contains("otp") ||
            lowerMsg.contains("verification code") ||
            Regex("^\\d+\\s+new messages?$").matches(lowerMsg) ||
            lowerMsg.contains("checking for new messages")
        ) {
            return
        }

        // Find a Notification.Action with RemoteInput so we can reply directly without any restricted SMS permission
        val replyAction = notif.actions?.firstOrNull { act ->
            act.remoteInputs?.isNotEmpty() == true && act.actionIntent != null
        } ?: return

        val isGroupChat = sender.contains(":") && pkg.contains("whatsapp")
        val importantKeywords = listOf(
            "urgent", "important", "call", "meeting", "asap", "emergency",
            "sir", "kab", "kahan", "where", "when", "payment", "help", "?"
        )
        val isImportant = importantKeywords.any { lowerMsg.contains(it) } || !isGroupChat

        if (UserPrefsStore.isWhatsAppImportantOnly(context) && !isImportant) {
            return
        }

        val now = System.currentTimeMillis()
        val dedupeKey = "$pkg|$sender|$msgText"
        val lastMsgTime = recentProcessedMessages[dedupeKey] ?: 0L
        if (now - lastMsgTime < 60_000L) return
        recentProcessedMessages[dedupeKey] = now

        val convKey = "$pkg|$sender"
        val lastConvReply = lastReplyTimes[convKey] ?: 0L
        if (now - lastConvReply < 30_000L) {
            Log.d(TAG, "Skipping rapid auto-reply for $sender (cooldown)")
            return
        }
        lastReplyTimes[convKey] = now

        val appLabel = when {
            pkg.contains("w4b") -> "WhatsApp Business"
            pkg.contains("whatsapp") -> "WhatsApp"
            pkg.contains("instagram") -> "Instagram"
            pkg.contains("telegram") -> "Telegram"
            else -> "Messages"
        }

        executor.execute {
            try {
                val replyText = buildContextualAutoReply(context, sender, msgText, appLabel)
                sendRemoteInputReply(context, replyAction, replyText)

                val event = AutoReplyEvent(
                    appLabel = appLabel,
                    sender = sender,
                    incomingText = msgText,
                    sentReply = replyText,
                    timestamp = System.currentTimeMillis()
                )
                _recentReplies.value = (listOf(event) + _recentReplies.value).take(30)

                MaxRepository.logActivityAsync(
                    context,
                    "$appLabel Auto-Reply -> $sender",
                    "Msg: '$msgText' | Reply: '$replyText'",
                    "Message"
                )
                MaxRepository.recordTaskAsync(
                    context,
                    "Auto-reply $appLabel message from $sender",
                    "Auto-replied to $sender on $appLabel",
                    "COMPLETED",
                    "Incoming: $msgText | Replied: $replyText"
                )

                val spokenSummary = "Sir, $appLabel par $sender ka message aaya tha, maine aapke introduction ke saath auto-reply bhej diya hai."
                ZoyaStateManager.updateTranscript(spokenSummary)
            } catch (e: Exception) {
                Log.w(TAG, "Auto-reply failed for $sender: ${e.message}")
            }
        }
    }

    private fun buildContextualAutoReply(
        context: Context,
        sender: String,
        incomingMsg: String,
        appLabel: String
    ): String {
        val intro = UserPrefsStore.getUserIntroduction(context)
        val owner = UserPrefsStore.getUserName(context)
        val apiKey = ApiKeyStore.getEffectiveApiKey(context)
        if (apiKey.isBlank()) {
            return intro
        }

        return try {
            val prompt = """
                You are Max, the personal AI assistant of $owner.
                Your owner's custom introduction is: "$intro"
                Someone named "$sender" just sent a $appLabel message: "$incomingMsg"
                Write ONE concise, natural, polite reply (1-2 sentences max) in the same language/style as the incoming message (Hinglish/English/Hindi).
                Include your owner's introduction context naturally, acknowledge what $sender asked or said, and assure them $owner will follow up soon. Output ONLY the message text to send.
            """.trimIndent()

            val body = JSONObject().apply {
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.4)
                    put("maxOutputTokens", 120)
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
                if (!resp.isSuccessful) return intro
                val out = JSONObject(resp.body?.string().orEmpty())
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                    ?.optJSONObject(0)?.optString("text")
                    ?.trim()
                    .orEmpty()
                HinglishTransliterator.toHinglish(out).ifBlank { intro }.take(280)
            }
        } catch (_: Exception) {
            intro
        }
    }

    private fun sendRemoteInputReply(
        context: Context,
        action: Notification.Action,
        replyText: String
    ) {
        val remoteInputs = action.remoteInputs ?: return
        val replyIntent = Intent()
        val bundle = Bundle()
        for (ri in remoteInputs) {
            bundle.putCharSequence(ri.resultKey, replyText)
        }
        RemoteInput.addResultsToIntent(remoteInputs, replyIntent, bundle)
        action.actionIntent.send(context, 0, replyIntent)
    }
}

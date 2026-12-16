package com.example.security

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ZoyaStateManager
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap

data class ScamAlertItem(
    val id: Long = System.currentTimeMillis(),
    val appLabel: String,
    val sender: String,
    val reason: String,
    val messagePreview: String,
    val timestamp: Long = System.currentTimeMillis()
)

object ScamGuardManager {
    private const val CHANNEL_ID = "max_scam_guard_channel"
    private const val ALERT_NOTIFICATION_ID = 4422

    private val recentAlertKeys = ConcurrentHashMap<String, Long>()

    private val _alerts = MutableStateFlow<List<ScamAlertItem>>(emptyList())
    val alerts: StateFlow<List<ScamAlertItem>> = _alerts

    private val suspiciousUrlDomains = listOf(
        "bit.ly/", "tinyurl.com/", "t.co/", "ngrok", "rb.gy/", "cutt.ly/",
        "is.gd/", ".apk", "http://"
    )

    private val highRiskScamPatterns = listOf(
        "kyc update", "kyc suspend", "account will be blocked", "account blocked",
        "pan card update", "aadhaar update", "electricity will be disconnected",
        "power will be cut", "bijli bill", "lottery winner", "you won", "claim prize",
        "win cash", "enter upi pin to receive", "receive money via upi",
        "credit card reward expire", "redeem points now", "loan pre-approved click",
        "apk download", "install update.apk"
    )

    fun inspectNotification(
        context: Context,
        pkg: String,
        appLabel: String,
        sender: String,
        messageText: String
    ) {
        if (!UserPrefsStore.isScamGuardEnabled(context)) return
        val combined = "$sender $messageText".trim()
        if (combined.length < 10) return

        val lower = combined.lowercase()
        // Ignore routine real transaction confirmations or plain personal chat without links/threats
        val hasUrl = lower.contains("http://") || lower.contains("https://") ||
            Regex("\\b[a-z0-9-]+\\.(xyz|top|tk|ml|ga|cf|apk|club|buzz|click)\\b").containsMatchIn(lower)
        val hasShortOrApkUrl = suspiciousUrlDomains.any { lower.contains(it) } ||
            Regex("\\bhttps?://\\d{1,3}(\\.\\d{1,3}){3}").containsMatchIn(lower)
        val matchedPattern = highRiskScamPatterns.firstOrNull { lower.contains(it) }

        val reason = when {
            lower.contains(".apk") && (hasUrl || lower.contains("download") || lower.contains("install")) ->
                "Suspicious APK Sideload Link"
            matchedPattern != null && (hasUrl || lower.contains("click") || lower.contains("call") || lower.contains("pin")) ->
                "Phishing / Fake Scam Pattern ($matchedPattern)"
            hasShortOrApkUrl && (lower.contains("bank") || lower.contains("kyc") || lower.contains("upi") || lower.contains("reward") || lower.contains("offer") || lower.contains("bill")) ->
                "Suspicious Shortened Phishing Link"
            else -> null
        } ?: return

        val now = System.currentTimeMillis()
        val dedupeKey = "$pkg|$sender|$reason"
        val prev = recentAlertKeys[dedupeKey] ?: 0L
        if (now - prev < 120_000L) return
        recentAlertKeys[dedupeKey] = now

        val item = ScamAlertItem(
            appLabel = appLabel,
            sender = sender.ifBlank { appLabel },
            reason = reason,
            messagePreview = messageText.take(140),
            timestamp = now
        )
        _alerts.value = (listOf(item) + _alerts.value).take(25)

        MaxRepository.logActivityAsync(
            context,
            "Scam Guard Alert ($appLabel)",
            "${item.sender}: $reason",
            "Security"
        )

        val alertSpeech = "Savdhan Sir! $appLabel par ${item.sender} se ek khatarnak phishing ya scam link aaya hai ($reason). Is par click bilkul na karein."
        ZoyaStateManager.updateTranscript(alertSpeech)
        ZoyaStateManager.backgroundService?.speakAloud(alertSpeech)
        postSecurityNotification(context, item)
    }

    fun clearAlerts() {
        _alerts.value = emptyList()
    }

    private fun postSecurityNotification(context: Context, alert: ScamAlertItem) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Max Scam & Phishing Guard",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Instant red alerts when suspicious phishing or APK scam links arrive"
            }
            nm.createNotificationChannel(ch)
        }
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_zoya_tile)
            .setContentTitle("Scam Guard Alert: ${alert.sender}")
            .setContentText("${alert.reason} — Click mat karein, Sir!")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${alert.reason}\nPreview: ${alert.messagePreview}"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(ALERT_NOTIFICATION_ID, notif)
    }
}

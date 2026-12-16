package com.example.accessibility

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils

data class CapturedNotification(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val timestamp: Long,
    val isOtpOrPassword: Boolean
)

class MaxNotificationListenerService : NotificationListenerService() {

    private var lastAnnouncedCallKey = ""
    private var lastAnnouncedCallTime = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null || sbn.packageName == packageName) return
        val notif = sbn.notification ?: return
        val pkg = sbn.packageName.lowercase()

        // 1. WhatsApp & Important Message Auto-Reply Automation
        com.example.automation.WhatsAppAutoReplyManager.handleIncomingNotification(applicationContext, sbn)

        // 2. Smart UPI & Bank Payment Expense Extraction + Scam & Phishing Guard
        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()).orEmpty().trim()
        if (title.isNotBlank() || text.isNotBlank()) {
            val appLabel = try {
                val ai = packageManager.getApplicationInfo(sbn.packageName, 0)
                packageManager.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                pkg.substringAfterLast('.')
            }
            com.example.security.ScamGuardManager.inspectNotification(
                applicationContext,
                pkg,
                appLabel,
                title,
                text
            )
            com.example.finance.ExpenseBrainManager.tryCaptureFromNotification(applicationContext, pkg, title, text)
        }

        // 3. Incoming Caller-Name Announcer
        val isCallNotif = notif.category == Notification.CATEGORY_CALL ||
            (pkg.contains("dialer") || pkg.contains("telecom") || pkg.contains("incallui"))
        if (!isCallNotif) return
        if (!com.example.data.UserPrefsStore.isCallerAnnouncerEnabled(applicationContext)) return
        if (title.isBlank()) return
        val combined = "$title $text".lowercase()
        if (combined.contains("missed") || combined.contains("ongoing")) return

        val now = System.currentTimeMillis()
        if (title == lastAnnouncedCallKey && (now - lastAnnouncedCallTime) < 8000L) return
        lastAnnouncedCallKey = title
        lastAnnouncedCallTime = now

        val msg = "Sir, $title ka call aa raha hai — uthau ya cut karun?"
        com.example.ZoyaStateManager.updateTranscript(msg)
        com.example.ZoyaStateManager.backgroundService?.speakAloud(msg)
    }

    override fun onListenerDisconnected() {
        instance = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun getRecentNotifications(includeOtp: Boolean = false): List<CapturedNotification> {
        val list = activeNotifications ?: return emptyList()
        val pm = packageManager
        val out = mutableListOf<CapturedNotification>()
        for (sbn: StatusBarNotification in list) {
            if (sbn.packageName == packageName) continue
            val extras = sbn.notification?.extras ?: continue
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
                ?: ""
            if (title.isBlank() && text.isBlank()) continue

            val combined = "$title $text".lowercase()
            val isSensitive = combined.contains("otp") ||
                combined.contains("verification code") ||
                combined.contains("passcode") ||
                combined.contains("password") ||
                combined.contains("pin ") ||
                Regex("\\b\\d{4,8}\\b").containsMatchIn(combined) &&
                (combined.contains("code") || combined.contains("verify") || combined.contains("login"))

            if (isSensitive && !includeOtp) {
                continue
            }

            val appName = try {
                val ai = pm.getApplicationInfo(sbn.packageName, 0)
                pm.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                sbn.packageName.substringAfterLast('.')
            }

            out.add(
                CapturedNotification(
                    packageName = sbn.packageName,
                    appLabel = appName,
                    title = title,
                    text = text,
                    timestamp = sbn.postTime,
                    isOtpOrPassword = isSensitive
                )
            )
        }
        return out.sortedByDescending { it.timestamp }
    }

    fun clearAllSafeNotifications(): Int {
        val list = activeNotifications ?: return 0
        var cleared = 0
        for (sbn in list) {
            if (sbn.packageName == packageName) continue
            if (!sbn.isOngoing) {
                try {
                    cancelNotification(sbn.key)
                    cleared++
                } catch (_: Exception) {}
            }
        }
        return cleared
    }

    companion object {
        @Volatile
        var instance: MaxNotificationListenerService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val pkgName = context.packageName
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(flat)
            while (splitter.hasNext()) {
                val cn = ComponentName.unflattenFromString(splitter.next())
                if (cn != null && cn.packageName == pkgName) {
                    return true
                }
            }
            return false
        }

        fun openNotificationAccessSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

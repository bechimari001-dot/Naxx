package com.example

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Geocoder
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.ActivityCompat
import com.example.accessibility.MaxAccessibilityService
import com.example.accessibility.MaxNotificationListenerService
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

object SystemControlTools {
    private const val TAG = "SystemControlTools"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .build()

    fun controlFlashlight(context: Context, turnOn: Boolean): String {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return "Camera service unavailable, Sir."
            val backId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "Is device mein flashlight hardware nahi mila, Sir."

            cm.setTorchMode(backId, turnOn)
            val status = if (turnOn) "ON" else "OFF"
            MaxRepository.logActivityAsync(context, "Flashlight $status", "Torch turned $status", "UI")
            "Flashlight $status kar diya hai, Sir."
        } catch (e: Exception) {
            Log.e(TAG, "Flashlight error", e)
            "Flashlight control error: ${e.message}"
        }
    }

    fun controlVolume(context: Context, action: String, levelPercent: Int = -1): String {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return "Audio service unavailable, Sir."
            when (action.lowercase()) {
                "up", "increase", "badhao" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    "Volume badha diya hai, Sir."
                }
                "down", "decrease", "kam" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    "Volume kam kar diya hai, Sir."
                }
                "mute", "silent" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    try { am.ringerMode = AudioManager.RINGER_MODE_SILENT } catch (_: Exception) {}
                    "Phone mute/silent kar diya hai, Sir."
                }
                "vibrate" -> {
                    try { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE } catch (_: Exception) {}
                    "Phone vibrate mode par set hai, Sir."
                }
                "normal", "unmute" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    try { am.ringerMode = AudioManager.RINGER_MODE_NORMAL } catch (_: Exception) {}
                    "Sound normal kar diya hai, Sir."
                }
                "set" -> {
                    val pct = levelPercent.coerceIn(0, 100)
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val target = ((max * pct) / 100f).toInt().coerceIn(0, max)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                    "Volume $pct% par set kar diya hai, Sir."
                }
                else -> "Volume adjusted, Sir."
            }.also {
                MaxRepository.logActivityAsync(context, "Volume Control", it, "UI")
            }
        } catch (e: Exception) {
            "Volume control failed: ${e.message}"
        }
    }

    fun controlBrightness(context: Context, action: String, levelPercent: Int = -1): String {
        return try {
            val canWrite = Settings.System.canWrite(context)
            if (canWrite) {
                val cr = context.contentResolver
                if (action.equals("auto", ignoreCase = true)) {
                    Settings.System.putInt(
                        cr,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    )
                    return "Auto brightness on kar diya hai, Sir."
                }
                Settings.System.putInt(
                    cr,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                val current = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
                val nextVal = when (action.lowercase()) {
                    "up", "increase", "badhao", "max" -> if (action == "max") 255 else (current + 55).coerceAtMost(255)
                    "down", "decrease", "kam", "min" -> if (action == "min") 20 else (current - 55).coerceAtLeast(15)
                    "set" -> ((levelPercent.coerceIn(5, 100) * 255) / 100)
                    else -> current
                }
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, nextVal)
                MaxRepository.logActivityAsync(context, "Brightness Adjusted", "Level ${(nextVal * 100) / 255}%", "UI")
                "Brightness ${(nextVal * 100) / 255}% kar diya hai, Sir."
            } else {
                // Open Quick Settings / Display settings cleanly so user can grant once or slide immediately
                MaxAccessibilityService.instance?.openQuickSettingsPanel()
                val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                "Display brightness settings khol diya hai, Sir."
            }
        } catch (e: Exception) {
            "Brightness change error: ${e.message}"
        }
    }

    fun controlConnectivity(context: Context, target: String, state: String): String {
        val cleanTarget = target.lowercase().trim()
        val cleanState = state.lowercase().trim()

        if (cleanTarget.contains("dnd") || cleanTarget.contains("do not disturb")) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null && nm.isNotificationPolicyAccessGranted) {
                val filter = if (cleanState == "off" || cleanState == "disable") {
                    NotificationManager.INTERRUPTION_FILTER_ALL
                } else {
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
                }
                nm.setInterruptionFilter(filter)
                val label = if (filter == NotificationManager.INTERRUPTION_FILTER_ALL) "OFF" else "ON"
                MaxRepository.logActivityAsync(context, "Do Not Disturb $label", "DND set to $label", "UI")
                return "Do Not Disturb $label kar diya hai, Sir."
            } else {
                val svc = MaxAccessibilityService.instance
                if (svc != null) {
                    svc.openQuickSettingsPanel()
                    svc.runWithRetries(listOf(450L, 900L)) {
                        svc.clickElementByText("Do Not Disturb")
                    }
                    return "Quick Settings me Do Not Disturb toggle kar raha hoon, Sir."
                }
                val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return "DND permission settings khola hai, Sir."
            }
        }

        if (cleanTarget.contains("wifi") || cleanTarget.contains("wi-fi")) {
            val svc = MaxAccessibilityService.instance
            if (svc != null) {
                svc.openQuickSettingsPanel()
                svc.runWithRetries(listOf(450L, 900L, 1400L)) {
                    svc.clickElementByText("Internet") || svc.clickElementByText("Wi-Fi")
                }
                MaxRepository.logActivityAsync(context, "Wi-Fi Panel", "Toggled Wi-Fi ($cleanState)", "UI")
                return "Wi-Fi control open kar diya hai, Sir."
            }
            val panelAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_WIFI
            } else {
                Settings.ACTION_WIFI_SETTINGS
            }
            context.startActivity(Intent(panelAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Wi-Fi settings khol diya hai, Sir."
        }

        if (cleanTarget.contains("bluetooth")) {
            val svc = MaxAccessibilityService.instance
            if (svc != null) {
                svc.openQuickSettingsPanel()
                svc.runWithRetries(listOf(450L, 900L, 1400L)) {
                    svc.clickElementByText("Bluetooth")
                }
                MaxRepository.logActivityAsync(context, "Bluetooth Toggle", "Bluetooth $cleanState", "UI")
                return "Bluetooth toggle kar diya hai, Sir."
            }
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Bluetooth settings khol diya hai, Sir."
        }

        if (cleanTarget.contains("data") || cleanTarget.contains("mobile data")) {
            val svc = MaxAccessibilityService.instance
            if (svc != null) {
                svc.openQuickSettingsPanel()
                svc.runWithRetries(listOf(450L, 900L, 1400L)) {
                    svc.clickElementByText("Mobile data") || svc.clickElementByText("Internet")
                }
                return "Mobile Data control khol diya hai, Sir."
            }
            val panelAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            } else {
                Settings.ACTION_WIRELESS_SETTINGS
            }
            context.startActivity(Intent(panelAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Internet settings khol diya hai, Sir."
        }

        MaxAccessibilityService.instance?.openQuickSettingsPanel()
        return "Control Center khol diya hai, Sir."
    }

    fun setAlarm(context: Context, hour: Int, minute: Int, label: String): String {
        return try {
            val h = hour.coerceIn(0, 23)
            val m = minute.coerceIn(0, 59)
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, h)
                putExtra(AlarmClock.EXTRA_MINUTES, m)
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Max Alarm" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val timeFormatted = String.format(Locale.US, "%02d:%02d", h, m)
            MaxRepository.logActivityAsync(context, "Alarm Set", "$timeFormatted - $label", "UI")
            "$timeFormatted par alarm set kar diya hai, Sir."
        } catch (e: Exception) {
            "Alarm set nahi ho paya: ${e.message}"
        }
    }

    fun setTimer(context: Context, seconds: Int, label: String): String {
        return try {
            val secs = seconds.coerceAtLeast(1)
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, secs)
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Max Timer" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            MaxRepository.logActivityAsync(context, "Timer Started", "$secs seconds", "UI")
            "$secs second ka timer start kar diya hai, Sir."
        } catch (e: Exception) {
            "Timer set nahi ho paya: ${e.message}"
        }
    }

    fun takePhoto(context: Context, lens: String = "back"): String {
        return try {
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (lens.contains("front", ignoreCase = true) || lens.contains("selfie", ignoreCase = true)) {
                    putExtra("android.intent.extras.CAMERA_FACING", 1)
                    putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                    putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                }
            }
            context.startActivity(intent)
            MaxRepository.logActivityAsync(context, "Camera Opened", "Lens: $lens", "App")
            "Camera open kar diya hai, Sir."
        } catch (e: Exception) {
            "Camera open karne me dikkat aayi: ${e.message}"
        }
    }

    fun controlMediaPlayback(context: Context, action: String): String {
        val act = action.lowercase().trim()
        val svc = MaxAccessibilityService.instance

        if (act in listOf("like", "dislike", "subscribe", "skip_ad", "close_ad")) {
            if (svc != null && svc.performYouTubeAction(act)) {
                MaxRepository.logActivityAsync(context, "YouTube $act", "Executed YouTube $act", "UI")
                return "YouTube par $act kar diya hai, Sir."
            }
            return "YouTube screen par '$act' button abhi visible nahi hai, Sir."
        }

        val keyCode = when (act) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause", "stop" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "toggle", "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }

        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return "Audio service unavailable."
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            MaxRepository.logActivityAsync(context, "Media Control", "Action: $act", "Music")
            "Media $act kar diya hai, Sir."
        } catch (e: Exception) {
            "Media control failed: ${e.message}"
        }
    }

    fun getBatteryStatus(context: Context): String {
        val snap = DeviceTelemetryHelper.captureNow(context)
        if (snap.batteryPercent < 0) {
            return "Battery info abhi unavailable hai, Sir."
        }
        val chargeText = if (snap.isCharging) "charging ho raha hai" else "charging par nahi hai"
        return "Battery ${snap.batteryPercent}% hai aur phone abhi $chargeText (Temp ${snap.temperatureC}°C), Sir."
    }

    @SuppressLint("MissingPermission")
    fun getCurrentLocationOrParking(context: Context, findParking: Boolean = false): String {
        if (findParking) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=parking+near+me")).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(intent)
                MaxRepository.logActivityAsync(context, "Parking Finder", "Opened nearby parking in Maps", "Navigation")
                "Aas-paas ki parking Maps par khol diya hai, Sir."
            } catch (e: Exception) {
                ToolExecutionEngine.searchWebOrOrder(context, "parking near me", "google")
            }
        }

        val hasLoc = ActivityCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasLoc) return "Location permission allow karein tabhi live location bata sakta hoon, Sir."

        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val loc = lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            if (loc == null) {
                val city = UserPrefsStore.getManualCity(context).ifBlank { "India" }
                return "Live GPS fix abhi pending hai, saved location: $city, Sir."
            }
            var area = "${String.format(Locale.US, "%.4f", loc.latitude)}, ${String.format(Locale.US, "%.4f", loc.longitude)}"
            try {
                @Suppress("DEPRECATION")
                val list = Geocoder(context, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)
                val addr = list?.firstOrNull()
                if (addr != null) {
                    val parts = listOfNotNull(addr.subLocality, addr.locality, addr.adminArea).distinct()
                    if (parts.isNotEmpty()) area = parts.joinToString(", ")
                }
            } catch (_: Exception) {}
            "Aap abhi $area ke paas hain, Sir."
        } catch (e: Exception) {
            "Location error: ${e.message}"
        }
    }

    fun triggerEmergencySos(context: Context): String {
        val (c1, c2) = UserPrefsStore.getSosContacts(context)
        val contacts = listOf(c1, c2).filter { it.isNotBlank() }
        if (contacts.isEmpty()) {
            return "Koi Emergency SOS contact set nahi hai, Sir. Settings mein 2 SOS contacts save karein."
        }
        val locationNote = getCurrentLocationOrParking(context, findParking = false)
        val sosMessage = "EMERGENCY SOS! Mujhe turant madad chahiye. Location: $locationNote"

        val results = mutableListOf<String>()
        for (target in contacts) {
            results.add(ToolExecutionEngine.sendWhatsAppMessage(context, target, sosMessage))
        }
        MaxRepository.logActivityAsync(context, "Emergency SOS Sent", "Alert sent to ${contacts.joinToString()}", "Call")
        return "Emergency SOS alert ${contacts.joinToString(" aur ")} ko bhej diya gaya hai, Sir!"
    }

    fun manageClipboard(context: Context, action: String, text: String = ""): String {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return "Clipboard unavailable."
            if (action.equals("copy", ignoreCase = true) || action.equals("set", ignoreCase = true)) {
                cm.setPrimaryClip(ClipData.newPlainText("Max Clipboard", text))
                "Clipboard mein copy kar diya hai, Sir."
            } else {
                val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                if (clip.isBlank()) "Clipboard abhi khali hai, Sir." else "Clipboard text: $clip"
            }
        } catch (e: Exception) {
            "Clipboard error: ${e.message}"
        }
    }

    fun appStoreOrUninstall(context: Context, action: String, appName: String): String {
        val clean = appName.trim()
        if (clean.isEmpty()) return "App ka naam batayein, Sir."
        return try {
            if (action.equals("uninstall", ignoreCase = true) || action.equals("delete", ignoreCase = true)) {
                val pm = context.packageManager
                val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val match = pm.queryIntentActivities(mainIntent, 0).firstOrNull {
                    it.loadLabel(pm).toString().contains(clean, ignoreCase = true) ||
                        it.activityInfo.packageName.contains(clean, ignoreCase = true)
                } ?: return "'$clean' app phone mein nahi mila, Sir."
                val pkg = match.activityInfo.packageName
                val delIntent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(delIntent)
                MaxRepository.logActivityAsync(context, "Uninstall App", "Prompted uninstall for $clean", "App")
                "'$clean' uninstall karne ka option khol diya hai, Sir."
            } else {
                val storeIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("market://search?q=${Uri.encode(clean)}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(storeIntent)
                MaxRepository.logActivityAsync(context, "Play Store Search", clean, "App")
                "Play Store par '$clean' search khol diya hai, Sir."
            }
        } catch (e: Exception) {
            "App action error: ${e.message}"
        }
    }

    fun fetchWikipediaOrWebSummary(context: Context, queryOrUrl: String): String {
        val clean = queryOrUrl.trim()
        if (clean.isEmpty()) return "Kya search karun, Sir?"
        return try {
            val targetUrl = if (clean.startsWith("http://") || clean.startsWith("https://")) {
                clean
            } else {
                "https://en.wikipedia.org/api/rest_v1/page/summary/${Uri.encode(clean.replace(" ", "_"))}"
            }
            val req = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "MaxVoiceAssistant/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return ToolExecutionEngine.searchWebOrOrder(context, clean, "google")
                }
                if (!clean.startsWith("http")) {
                    val json = JSONObject(raw)
                    val extract = json.optString("extract", "").trim()
                    if (extract.isNotEmpty()) {
                        MaxRepository.logActivityAsync(context, "Wikipedia Summary", clean, "App")
                        return extract.take(450)
                    }
                } else {
                    val plain = raw.replace(Regex("<script[^>]*>[\\s\\S]*?</script>"), " ")
                        .replace(Regex("<style[^>]*>[\\s\\S]*?</style>"), " ")
                        .replace(Regex("<[^>]+>"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    if (plain.isNotEmpty()) {
                        return plain.take(450)
                    }
                }
                ToolExecutionEngine.searchWebOrOrder(context, clean, "google")
            }
        } catch (_: Exception) {
            ToolExecutionEngine.searchWebOrOrder(context, clean, "google")
        }
    }

    fun createMiniWebsite(context: Context, title: String, htmlContent: String): String {
        return try {
            val dir = File(context.filesDir, "websites").apply { mkdirs() }
            val safeTitle = title.ifBlank { "Max_Site" }
                .replace(Regex("[^A-Za-z0-9_-]"), "_")
                .take(32)
            val file = File(dir, "$safeTitle.html")
            val finalHtml = if (htmlContent.contains("<html", ignoreCase = true)) {
                htmlContent
            } else {
                """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>$title</title>
                  <style>
                    body { font-family: system-ui, sans-serif; background: #0f172a; color: #f8fafc; margin: 0; padding: 32px; }
                    .card { max-width: 720px; margin: auto; background: #1e293b; border-radius: 18px; padding: 28px; box-shadow: 0 20px 40px rgba(0,0,0,0.4); }
                    h1 { color: #38bdf8; margin-top: 0; }
                  </style>
                </head>
                <body>
                  <div class="card">
                    <h1>$title</h1>
                    <p>${htmlContent.replace("\n", "<br/>")}</p>
                  </div>
                </body>
                </html>
                """.trimIndent()
            }
            file.writeText(finalHtml)
            ZoyaStateManager.updateLatestGeneratedWebsite(title, finalHtml, file.absolutePath)
            MaxRepository.logActivityAsync(context, "Website Created", "${file.name} saved locally", "App")
            "Responsive website '$title' create aur save ho gayi hai, Sir! App ke Tools/Preview mein dekh sakte hain."
        } catch (e: Exception) {
            "Website create nahi ho payi: ${e.message}"
        }
    }

    fun readOrClearNotifications(context: Context, action: String, allowOtp: Boolean = false): String {
        val listener = MaxNotificationListenerService.instance
        if (listener == null) {
            MaxNotificationListenerService.openNotificationAccessSettings(context)
            return "Notification Access ON karne ke liye Settings khol diya hai, Sir."
        }
        return when (action.lowercase()) {
            "clear", "clear_all" -> {
                val count = listener.clearAllSafeNotifications()
                MaxRepository.logActivityAsync(context, "Notifications Cleared", "Cleared $count notifications", "UI")
                "$count notifications clear kar diye hain, Sir."
            }
            "missed_calls" -> {
                val missed = listener.getRecentNotifications(includeOtp = false)
                    .filter {
                        it.title.contains("missed", ignoreCase = true) ||
                            it.text.contains("missed call", ignoreCase = true)
                    }
                if (missed.isEmpty()) "Abhi koi missed call notification nahi hai, Sir."
                else missed.take(5).joinToString(" | ") { "${it.title}: ${it.text}" }
            }
            else -> {
                val list = listener.getRecentNotifications(includeOtp = allowOtp)
                if (list.isEmpty()) "Abhi koi naya notification nahi hai, Sir."
                else list.take(5).joinToString(" | ") { "[${it.appLabel}] ${it.title}: ${it.text}" }
            }
        }
    }

    fun rejectIncomingCall(context: Context): String {
        val svc = MaxAccessibilityService.instance
        if (svc != null) {
            val clicked = svc.clickElementByText("Decline") ||
                svc.clickElementByText("Reject") ||
                svc.clickElementByText("Dismiss")
            if (clicked) {
                MaxRepository.logActivityAsync(context, "Call Rejected", "Declined incoming call", "Call")
                return "Incoming call reject kar diya hai, Sir."
            }
        }
        return "Call reject button screen par nahi mila, Sir."
    }
}

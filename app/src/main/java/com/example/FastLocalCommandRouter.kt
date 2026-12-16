package com.example

import android.content.Context
import java.util.Locale

/**
 * Deterministic <30ms ultra-fast local command dispatcher.
 * Handles crisp hardware/navigation/gesture/media commands instantaneously (well under 0.5s)
 * without waiting for cloud roundtrips.
 */
object FastLocalCommandRouter {

    /**
     * Returns non-null confirmation string if handled locally in <30ms,
     * or null if the command requires Gemini NLU / multi-argument extraction.
     */
    fun tryExecuteInstant(context: Context, rawText: String): String? {
        val text = HinglishTransliterator.toHinglish(rawText).lowercase(Locale.US).trim()
        if (text.isEmpty() || text.length > 84) return null

        // 0. Creator Attribution ("tumko kisne banaya", "developer kaun hai")
        if ((text.contains("kisne") && (text.contains("banaya") || text.contains("bnaya") || text.contains("create") || text.contains("made"))) ||
            text.contains("who created you") || text.contains("who made you") ||
            text.contains("your creator") || text.contains("developer kaun") || text.contains("who built you")
        ) {
            return "Mujhe AI Programming Developer SULTAN Ji ne banaya hai, Sir."
        }

        // 1. Flashlight
        if (text.contains("flashlight") || text.contains("torch") || text.contains("flash light")) {
            return when {
                text.contains("off") || text.contains("band") || text.contains("close") ->
                    SystemControlTools.controlFlashlight(context, false)
                text.contains("on") || text.contains("jala") || text.contains("open") || text.contains("start") ->
                    SystemControlTools.controlFlashlight(context, true)
                else -> null
            }
        }

        // 2. Screenshot
        if (text.contains("screenshot") || text.contains("screen shot") || text.contains("screen capture")) {
            return ToolExecutionEngine.automateScreenUi(context, "screenshot")
        }

        // 3. Lock Screen
        if (text == "lock" || text.contains("lock screen") || text.contains("phone lock") || text.contains("screen lock")) {
            return ToolExecutionEngine.automateScreenUi(context, "lock_screen")
        }

        // 4. Directional Reels/Feed Swipes (Upar / Niche / Left / Right)
        when {
            text.contains("upar karo") || text.contains("next reel") || text.contains("agle reel") ||
                text.contains("scroll down") || text == "upar" || text == "next" ->
                return ToolExecutionEngine.automateScreenUi(context, "swipe_up")
            text.contains("niche karo") || text.contains("pichle reel") || text.contains("previous reel") ||
                text.contains("scroll up") || text == "niche" ->
                return ToolExecutionEngine.automateScreenUi(context, "swipe_down")
            text.contains("left slide") || text.contains("left karo") || text.contains("swipe left") ->
                return ToolExecutionEngine.automateScreenUi(context, "swipe_left")
            text.contains("right slide") || text.contains("right karo") || text.contains("swipe right") ->
                return ToolExecutionEngine.automateScreenUi(context, "swipe_right")
        }

        // 5. YouTube & Media Instant Controls
        when {
            text.contains("skip ad") || text.contains("ad skip") || text.contains("close ad") ->
                return SystemControlTools.controlMediaPlayback(context, "skip_ad")
            text.contains("like video") || text == "like karo" ->
                return SystemControlTools.controlMediaPlayback(context, "like")
            text.contains("dislike video") || text == "dislike karo" ->
                return SystemControlTools.controlMediaPlayback(context, "dislike")
            text.contains("subscribe") ->
                return SystemControlTools.controlMediaPlayback(context, "subscribe")
            text == "pause" || text.contains("gaana roko") || text.contains("pause song") || text.contains("pause video") ->
                return SystemControlTools.controlMediaPlayback(context, "pause")
            text == "next song" || text.contains("agla gaana") ->
                return SystemControlTools.controlMediaPlayback(context, "next")
            text == "previous song" || text.contains("pichla gaana") ->
                return SystemControlTools.controlMediaPlayback(context, "previous")
        }

        // 6. Volume
        if (text.contains("volume") || text.contains("awaz") || text.contains("sound")) {
            return when {
                text.contains("up") || text.contains("badha") || text.contains("tez") || text.contains("increase") ->
                    SystemControlTools.controlVolume(context, "up")
                text.contains("down") || text.contains("kam") || text.contains("ghata") || text.contains("decrease") ->
                    SystemControlTools.controlVolume(context, "down")
                text.contains("mute") || text.contains("band") || text.contains("silent") ->
                    SystemControlTools.controlVolume(context, "mute")
                text.contains("vibrate") ->
                    SystemControlTools.controlVolume(context, "vibrate")
                text.contains("unmute") || text.contains("normal") ->
                    SystemControlTools.controlVolume(context, "normal")
                else -> null
            }
        }

        // 7. Brightness
        if (text.contains("brightness") || text.contains("roshni")) {
            return when {
                text.contains("auto") -> SystemControlTools.controlBrightness(context, "auto")
                text.contains("up") || text.contains("badha") || text.contains("max") || text.contains("jyada") ->
                    SystemControlTools.controlBrightness(context, "up")
                text.contains("down") || text.contains("kam") || text.contains("min") ->
                    SystemControlTools.controlBrightness(context, "down")
                else -> null
            }
        }

        // 8. Real-Time Battery / Charge % Info
        if ((text.contains("battery") || text.contains("charge") || text.contains("charging") || text.contains("percent")) &&
            (text.contains("kitni") || text.contains("kitna") || text.contains("check") || text.contains("batao") ||
                text.contains("status") || text == "battery" || text.contains("hai"))
        ) {
            return SystemControlTools.getBatteryStatus(context)
        }

        // 9. Control Center / Wi-Fi / Bluetooth / DND
        when {
            text.contains("control center") || text.contains("quick settings") ->
                return ToolExecutionEngine.automateScreenUi(context, "quick_settings")
            text.contains("wi-fi") || text.contains("wifi") ->
                return SystemControlTools.controlConnectivity(context, "wifi", if (text.contains("off")) "off" else "on")
            text.contains("bluetooth") ->
                return SystemControlTools.controlConnectivity(context, "bluetooth", if (text.contains("off")) "off" else "on")
            text.contains("mobile data") ->
                return SystemControlTools.controlConnectivity(context, "mobile_data", if (text.contains("off")) "off" else "on")
            text.contains("do not disturb") || text == "dnd on" || text == "dnd off" ->
                return SystemControlTools.controlConnectivity(context, "dnd", if (text.contains("off")) "off" else "on")
        }

        // 10. Emergency SOS
        if (text.contains("emergency sos") || text == "sos" || text.contains("sos bhejo")) {
            return SystemControlTools.triggerEmergencySos(context)
        }

        // 11. Notifications
        if (text.contains("clear notification")) {
            return SystemControlTools.readOrClearNotifications(context, "clear")
        }
        if (text.contains("read notification") || text.contains("notification padho")) {
            return SystemControlTools.readOrClearNotifications(context, "read")
        }

        // 11b. Instant Quiet / Stop Speaking
        if (text == "chup ho jao" || text == "chup raho" || text == "stop speaking" ||
            text == "silent max" || text == "shant raho" || text == "be quiet"
        ) {
            ZoyaStateManager.backgroundService?.stopAllVoiceOutput()
            return "Ji Sir, chup hoon — boliye."
        }

        // 12. Global Navigation
        when {
            text == "back" || text == "go back" || text == "back jao" ->
                return ToolExecutionEngine.automateScreenUi(context, "back")
            text == "home" || text == "go home" || text == "home screen" ->
                return ToolExecutionEngine.automateScreenUi(context, "home")
        }

        // 13. Live Camera Vision (CameraX + Gemini Live)
        if (text.contains("live camera") || text.contains("camera vision") ||
            text.contains("mera samne kya") || text.contains("mere samne kya") ||
            text.contains("dekh ke batao") || text.contains("front camera vision")
        ) {
            val front = text.contains("front") || text.contains("selfie")
            ZoyaStateManager.openLiveCameraVision(front)
            return if (front) {
                "Front Live Camera Vision chalu kar diya hai, Sir!"
            } else {
                "Live Camera Vision chalu kar diya hai, Sir!"
            }
        }

        // 14. Safe File Vault Quick Actions
        when {
            text.contains("zip") && (text.contains("file") || text.contains("vault")) -> {
                val zip = com.example.vault.SafeFileVaultManager.zipAllVaultFiles(context)
                return if (zip != null) {
                    "Sabhi vault files '${zip.name}' me zip kar di hain, Sir."
                } else {
                    "Safe Vault me abhi koi file nahi hai, Sir."
                }
            }
            text.contains("vault") && (text.contains("padho") || text.contains("read")) -> {
                return com.example.vault.SafeFileVaultManager.readAloudOrSummarizeFile(context, "")
            }
        }

        // 15. Offline Real-Time Time, Date, Day & Combined Status (<5ms)
        if ((text.contains("time") && text.contains("date")) || text.contains("time date battery")) {
            return DeviceTelemetryHelper.formatFullStatusSpeech(context)
        }
        if (text.contains("time") && (text.contains("kya") || text.contains("kitna") || text.contains("batao") || text == "time") ||
            text.contains("kitna baja") || text.contains("kitne baje")
        ) {
            val snap = DeviceTelemetryHelper.captureNow(context)
            return "Abhi ${snap.formattedTime} baj rahe hain, Sir."
        }
        if (text.contains("date") || text.contains("tarikh") || text.contains("taarikh") ||
            text.contains("kaun sa din") || text.contains("aaj din")
        ) {
            val snap = DeviceTelemetryHelper.captureNow(context)
            return "Aaj ${snap.formattedDate} hai, Sir."
        }
        if (text.contains("morning briefing") || text.contains("night briefing") || text.contains("daily briefing")) {
            return com.example.automation.BriefingAndNotesManager.buildDailyBriefing(context)
        }

        // 16b. Task Status & Recall ("pichli bar kya kaha tha", "kya baki hai")
        if (text.contains("pichli") || text.contains("kya kaha") || text.contains("kya baki") ||
            text.contains("kitna baki") || text.contains("task status") || text.contains("pending task")
        ) {
            return com.example.automation.TaskTrackerManager.buildRecallReport(context)
        }

        // 16c. Expense Brain Quick Summary
        if (text.contains("kharch") || text.contains("expense") || text.contains("spent") || text.contains("hisab")) {
            return com.example.finance.ExpenseBrainManager.querySpendingSummary(context, text)
        }

        // 16d. WhatsApp Auto-Reply Quick Toggle
        if (text.contains("auto reply") || text.contains("autoreply")) {
            val enable = !text.contains("off") && !text.contains("band")
            com.example.data.UserPrefsStore.setWhatsAppAutoReplyEnabled(context, enable)
            return if (enable) "WhatsApp & Message Auto-Reply ON kar diya hai, Sir." else "Auto-Reply OFF kar diya hai, Sir."
        }

        // 16e. 1-Word Power Macros & Custom App Macros
        val matchingMacro = com.example.automation.AppMacroEngine.load(context).firstOrNull { m ->
            val mName = m.name.lowercase(Locale.US)
            text == mName || text.contains(mName)
        }
        if (matchingMacro != null) {
            com.example.automation.AppMacroEngine.runMacro(context, matchingMacro)
            return "${matchingMacro.name} chalu kar diya hai, Sir!"
        }

        // 16. Offline Basic Math Calculator
        tryEvaluateOfflineMath(text)?.let { mathReply ->
            return mathReply
        }

        return null
    }

    private fun tryEvaluateOfflineMath(raw: String): String? {
        val cleaned = raw
            .replace("plus", "+")
            .replace("jod", "+")
            .replace("minus", "-")
            .replace("ghata", "-")
            .replace("multiply by", "*")
            .replace("multiplied by", "*")
            .replace("guna", "*")
            .replace("into", "*")
            .replace("divided by", "/")
            .replace("divide by", "/")
            .replace("divide", "/")
            .replace("bhag", "/")
            .replace("kitna hota hai", "")
            .replace("kya hota hai", "")
            .replace("equals", "")
            .replace("=", "")
            .trim()

        val match = Regex("(-?\\d+(?:\\.\\d+)?)\\s*([+\\-*/xX])\\s*(-?\\d+(?:\\.\\d+)?)")
            .find(cleaned) ?: return null

        val a = match.groupValues[1].toDoubleOrNull() ?: return null
        val op = match.groupValues[2]
        val b = match.groupValues[3].toDoubleOrNull() ?: return null

        val res = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*", "x", "X" -> a * b
            "/" -> if (b == 0.0) return "Zero se divide nahi kar sakte, Sir." else a / b
            else -> return null
        }

        val formatted = if (res % 1.0 == 0.0) {
            res.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", res)
        }
        return "Iska jawab $formatted hota hai, Sir."
    }
}

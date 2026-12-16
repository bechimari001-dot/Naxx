package com.example.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.HinglishTransliterator
import com.example.SystemControlTools
import com.example.ToolExecutionEngine
import com.example.automation.AppMacroEngine
import com.example.automation.TaskTrackerManager
import com.example.data.MaxRepository
import com.example.finance.ExpenseBrainManager
import kotlinx.coroutines.runBlocking
import java.util.Locale

object OfflineAiBrain {

    fun isInternetAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    fun handleOfflineQuery(context: Context, rawText: String): String {
        val text = HinglishTransliterator.toHinglish(rawText).lowercase(Locale.US).trim()
        if (text.isEmpty()) return "Boliye Sir, offline mode ready hai."

        // 1. Task Recall ("pichli bar kya kaha tha", "kya baki hai")
        if (text.contains("pichli") || text.contains("kya kaha") || text.contains("baki") ||
            text.contains("pending") || text.contains("task status") || text.contains("kya kya hua")
        ) {
            return TaskTrackerManager.buildRecallReport(context)
        }

        // 2. Expense Summary offline from Room
        if (text.contains("kharch") || text.contains("expense") || text.contains("spent") || text.contains("hisab")) {
            return ExpenseBrainManager.querySpendingSummary(context, text)
        }

        // 3. Saved Memories / Notes search offline
        if (text.contains("yaad") || text.contains("memory") || text.contains("memories") || text.contains("note")) {
            val memories = runBlocking { MaxRepository.getMemoriesSnapshot(context) }
            if (memories.isEmpty()) return "Offline Memory Vault khali hai, Sir."
            return "Saved Memories: " + memories.take(5).joinToString(" | ") { "[${it.category}] ${it.content}" }
        }

        // 4. Unit Conversions offline
        tryUnitConvert(text)?.let { return it }

        // 5. Offline Message Draft templates
        if (text.contains("draft") || text.contains("message likho") || text.contains("leave application")) {
            return when {
                text.contains("leave") || text.contains("chutti") ->
                    "Offline Draft: 'Sir, aaj tabiyat/personal kaam ki wajah se main upasthit nahi ho paunga. Kripya 1 din ki chutti approve karein. Dhanyawad.'"
                text.contains("busy") || text.contains("meeting") ->
                    "Offline Draft: 'Hi, main abhi ek important kaam/meeting me hoon, free hote hi aapko call back karta hoon.'"
                else ->
                    "Offline Draft ready hai Sir: 'Namaste, urgent kaam ke liye kripya call ya message karein, jald reply milega.'"
            }
        }

        // 6. Power Macros offline
        AppMacroEngine.load(context).firstOrNull { m ->
            text.contains(m.name.lowercase(Locale.US))
        }?.let { macro ->
            AppMacroEngine.runMacro(context, macro)
            return "${macro.name} offline start kar diya hai, Sir."
        }

        // 7. Offline App Launch if user asks to open any app
        if (text.startsWith("open ") || text.contains("kholo")) {
            val target = text.removePrefix("open ").replace("kholo", "").trim()
            if (target.isNotBlank()) return ToolExecutionEngine.openApp(context, target)
        }

        // 8. Offline General FAQ Knowledge
        offlineKnowledgeAnswer(context, text)?.let { return it }

        // 9. Fallback summary
        return "Sir, abhi internet off hai (Offline AI Mode). Offline me main Alarms, Torch, Calls, Volume, Macros, Notes, Expenses aur Task Status turant handle kar sakta hoon."
    }

    private fun tryUnitConvert(text: String): String? {
        val numMatch = Regex("(\\d+(?:\\.\\d+)?)").find(text) ?: return null
        val value = numMatch.groupValues[1].toDoubleOrNull() ?: return null
        return when {
            text.contains("km") && text.contains("mile") ->
                "${value} km = ${String.format(Locale.US, "%.2f", value * 0.621371)} miles, Sir."
            text.contains("kg") && (text.contains("pound") || text.contains("lbs")) ->
                "${value} kg = ${String.format(Locale.US, "%.2f", value * 2.20462)} lbs, Sir."
            text.contains("celsius") || text.contains("fahrenheit") || text.contains("temp") -> {
                val f = (value * 9.0 / 5.0) + 32.0
                "${value}°C = ${String.format(Locale.US, "%.1f", f)}°F, Sir."
            }
            text.contains("dollar") || text.contains("usd") ->
                "$value USD lagbhag Rs.${(value * 84.5).toInt()} hote hain, Sir (offline estimate)."
            else -> null
        }
    }

    private fun offlineKnowledgeAnswer(context: Context, text: String): String? {
        return when {
            (text.contains("kisne") && (text.contains("banaya") || text.contains("bnaya"))) ||
                text.contains("who created") || text.contains("who made") || text.contains("creator") ->
                "Mujhe AI Programming Developer SULTAN Ji ne banaya hai, Sir."
            text.contains("battery") || text.contains("charge") || text.contains("time") || text.contains("date") ->
                com.example.DeviceTelemetryHelper.formatFullStatusSpeech(context)
            text.contains("emergency number") || text.contains("police") || text.contains("ambulance") ->
                "India me Emergency Helpline 112, Police 100, Ambulance 108 aur Fire 101 hai, Sir."
            text.contains("capital of india") || text.contains("bharat ki rajdhani") ->
                "Bharat ki rajdhani New Delhi hai, Sir."
            text.contains("prime minister") || text.contains("pm of india") ->
                "Offline database ke mutabik Narendra Modi ji Bharat ke Prime Minister hain, Sir."
            else -> null
        }
    }
}

package com.example.automation

import android.content.Context
import android.util.Log
import com.example.SystemControlTools
import com.example.ToolExecutionEngine
import com.example.ZoyaStateManager
import com.example.accessibility.MaxAccessibilityService
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors

data class MacroTapStep(
    val xFraction: Float,
    val yFraction: Float,
    val delayMs: Long = 600L,
    val label: String = "Tap"
)

data class PowerMacro(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String,
    val actionCommands: List<String> = emptyList(),
    val tapSteps: List<MacroTapStep> = emptyList(),
    val targetAppPackage: String = ""
)

object AppMacroEngine {
    private const val TAG = "AppMacroEngine"
    private const val PREFS_NAME = "max_power_macros_prefs"
    private const val KEY_MACROS = "macros_json"
    private const val KEY_SEEDED = "macros_seeded_v1"

    private val executor = Executors.newSingleThreadExecutor()

    private val _macros = MutableStateFlow<List<PowerMacro>>(emptyList())
    val macros: StateFlow<List<PowerMacro>> = _macros

    fun load(context: Context): List<PowerMacro> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SEEDED, false)) {
            val presets = listOf(
                PowerMacro(
                    id = "driving_mode",
                    name = "Driving Mode",
                    description = "Bluetooth + Volume High + Google Maps + WhatsApp Auto-Reply ON",
                    actionCommands = listOf(
                        "sys:bluetooth_on",
                        "sys:volume_set:85",
                        "sys:wa_autoreply_on",
                        "sys:open:Google Maps"
                    )
                ),
                PowerMacro(
                    id = "night_mode",
                    name = "Night Mode",
                    description = "DND ON + Low Brightness + Silent Mode",
                    actionCommands = listOf(
                        "sys:dnd_on",
                        "sys:brightness_set:18",
                        "sys:volume_vibrate"
                    )
                ),
                PowerMacro(
                    id = "work_mode",
                    name = "Work Mode",
                    description = "Wi-Fi Check + Medium Volume + Auto-Reply Important",
                    actionCommands = listOf(
                        "sys:volume_set:55",
                        "sys:wa_autoreply_on",
                        "say:Work Mode active ho gaya hai Sir, important messages auto-handle honge."
                    )
                ),
                PowerMacro(
                    id = "study_mode",
                    name = "Study Mode",
                    description = "DND ON + Auto-Reply ON + 25-Min Focus Timer",
                    actionCommands = listOf(
                        "sys:dnd_on",
                        "sys:wa_autoreply_on",
                        "sys:timer:1500:Study Focus"
                    )
                )
            )
            saveList(context, presets)
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            _macros.value = presets
            return presets
        }

        val raw = prefs.getString(KEY_MACROS, "[]").orEmpty()
        val list = try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cmdsArr = o.optJSONArray("actionCommands") ?: JSONArray()
                    val cmds = buildList {
                        for (j in 0 until cmdsArr.length()) add(cmdsArr.getString(j))
                    }
                    val tapsArr = o.optJSONArray("tapSteps") ?: JSONArray()
                    val taps = buildList {
                        for (j in 0 until tapsArr.length()) {
                            val t = tapsArr.getJSONObject(j)
                            add(
                                MacroTapStep(
                                    xFraction = t.optDouble("x", 0.5).toFloat(),
                                    yFraction = t.optDouble("y", 0.5).toFloat(),
                                    delayMs = t.optLong("delayMs", 600L),
                                    label = t.optString("label", "Tap")
                                )
                            )
                        }
                    }
                    add(
                        PowerMacro(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            name = o.optString("name", "Macro"),
                            description = o.optString("description", ""),
                            actionCommands = cmds,
                            tapSteps = taps,
                            targetAppPackage = o.optString("targetAppPackage", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        _macros.value = list
        return list
    }

    fun addOrUpdateMacro(context: Context, macro: PowerMacro) {
        val current = load(context).filterNot { it.name.equals(macro.name, ignoreCase = true) }.toMutableList()
        current.add(0, macro)
        saveList(context, current)
    }

    fun deleteMacro(context: Context, id: String) {
        val current = load(context).filterNot { it.id == id }
        saveList(context, current)
    }

    fun saveRecordedTapMacro(
        context: Context,
        name: String,
        targetAppPackage: String,
        steps: List<MacroTapStep>
    ) {
        val cleanName = name.trim().ifBlank { "App Tap Macro" }
        val macro = PowerMacro(
            name = cleanName,
            description = "${steps.size} recorded screen taps",
            tapSteps = steps,
            targetAppPackage = targetAppPackage
        )
        addOrUpdateMacro(context, macro)
        MaxRepository.logActivityAsync(
            context,
            "Macro Taught: $cleanName",
            "${steps.size} steps saved",
            "Macro"
        )
    }

    fun runMacroByName(context: Context, query: String): String {
        val list = load(context)
        val clean = query.trim().lowercase()
        val match = list.firstOrNull { it.name.lowercase() == clean }
            ?: list.firstOrNull { clean.contains(it.name.lowercase()) || it.name.lowercase().contains(clean) }
            ?: return "'$query' naam ka koi Power Macro nahi mila, Sir."

        executor.execute {
            executeMacroInternal(context, match)
        }
        return "${match.name} chalu kar raha hoon, Sir!"
    }

    fun runMacro(context: Context, macro: PowerMacro) {
        executor.execute {
            executeMacroInternal(context, macro)
        }
    }

    private fun executeMacroInternal(context: Context, macro: PowerMacro) {
        try {
            if (macro.targetAppPackage.isNotBlank() && macro.targetAppPackage != context.packageName) {
                ToolExecutionEngine.openApp(context, macro.targetAppPackage)
                Thread.sleep(950L)
            }

            for (cmd in macro.actionCommands) {
                executeCommandToken(context, cmd)
                Thread.sleep(280L)
            }

            val svc = MaxAccessibilityService.instance
            if (macro.tapSteps.isNotEmpty() && svc != null) {
                for (step in macro.tapSteps) {
                    Thread.sleep(step.delayMs.coerceIn(250L, 5000L))
                    svc.dispatchCoordinateTap(step.xFraction, step.yFraction)
                }
            }

            val msg = "${macro.name} complete ho gaya hai, Sir."
            MaxRepository.logActivityAsync(context, "Power Macro: ${macro.name}", macro.description, "Macro")
            MaxRepository.recordTaskAsync(context, "Run ${macro.name}", macro.name, "COMPLETED", macro.description)
            ZoyaStateManager.updateTranscript(msg)
        } catch (e: Exception) {
            Log.w(TAG, "Macro execution error: ${e.message}")
        }
    }

    private fun executeCommandToken(context: Context, cmd: String) {
        when {
            cmd == "sys:bluetooth_on" -> SystemControlTools.controlConnectivity(context, "bluetooth", "on")
            cmd == "sys:dnd_on" -> SystemControlTools.controlConnectivity(context, "dnd", "on")
            cmd == "sys:dnd_off" -> SystemControlTools.controlConnectivity(context, "dnd", "off")
            cmd == "sys:volume_vibrate" -> SystemControlTools.controlVolume(context, "vibrate")
            cmd == "sys:volume_mute" -> SystemControlTools.controlVolume(context, "mute")
            cmd.startsWith("sys:volume_set:") -> {
                val lvl = cmd.substringAfter("sys:volume_set:").toIntOrNull() ?: 70
                SystemControlTools.controlVolume(context, "set", lvl)
            }
            cmd.startsWith("sys:brightness_set:") -> {
                val lvl = cmd.substringAfter("sys:brightness_set:").toIntOrNull() ?: 40
                SystemControlTools.controlBrightness(context, "set", lvl)
            }
            cmd == "sys:wa_autoreply_on" -> UserPrefsStore.setWhatsAppAutoReplyEnabled(context, true)
            cmd.startsWith("sys:open:") -> {
                ToolExecutionEngine.openApp(context, cmd.substringAfter("sys:open:").trim())
            }
            cmd.startsWith("sys:timer:") -> {
                val parts = cmd.removePrefix("sys:timer:").split(":")
                val secs = parts.getOrNull(0)?.toIntOrNull() ?: 600
                val label = parts.getOrNull(1) ?: "Macro Timer"
                SystemControlTools.setTimer(context, secs, label)
            }
            cmd.startsWith("say:") -> {
                val spoken = cmd.substringAfter("say:").trim()
                ZoyaStateManager.updateTranscript(spoken)
                ZoyaStateManager.backgroundService?.speakAloud(spoken)
            }
        }
    }

    private fun saveList(context: Context, list: List<PowerMacro>) {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("name", m.name)
                put("description", m.description)
                put("targetAppPackage", m.targetAppPackage)
                put("actionCommands", JSONArray().apply { m.actionCommands.forEach { put(it) } })
                put("tapSteps", JSONArray().apply {
                    m.tapSteps.forEach { t ->
                        put(JSONObject().apply {
                            put("x", t.xFraction.toDouble())
                            put("y", t.yFraction.toDouble())
                            put("delayMs", t.delayMs)
                            put("label", t.label)
                        })
                    }
                })
            })
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_MACROS, arr.toString()).apply()
        _macros.value = list
    }
}

package com.example.automation

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.BackgroundAudioService
import com.example.FastLocalCommandRouter
import com.example.TextChatClient
import com.example.ZoyaStateManager
import com.example.data.MaxRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

enum class RoutineTriggerType(val label: String) {
    SCHEDULED_TIME("Scheduled Time"),
    CHARGER_CONNECTED("Charger Plugged In"),
    BATTERY_LOW("Battery Low (<15%)"),
    HEADPHONES_PLUGGED("Headphones / BT Audio"),
    WIFI_CONNECTED("Wi-Fi Connected")
}

data class MaxRoutine(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val triggerType: RoutineTriggerType,
    val triggerValue: String = "",
    val actionCommand: String,
    val enabled: Boolean = true,
    val lastTriggeredStamp: String = ""
)

object RoutineStore {
    private const val PREFS_NAME = "max_routines_prefs"
    private const val KEY_ROUTINES = "routines_json"
    private const val KEY_SEEDED = "routines_seeded_v1"

    private val _routines = MutableStateFlow<List<MaxRoutine>>(emptyList())
    val routines: StateFlow<List<MaxRoutine>> = _routines

    fun load(context: Context): List<MaxRoutine> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SEEDED, false)) {
            val defaults = listOf(
                MaxRoutine(
                    title = "Charger Alert",
                    triggerType = RoutineTriggerType.CHARGER_CONNECTED,
                    actionCommand = "say:Sir, phone charging par lag gaya hai.",
                    enabled = true
                ),
                MaxRoutine(
                    title = "Low Battery Guard",
                    triggerType = RoutineTriggerType.BATTERY_LOW,
                    triggerValue = "15",
                    actionCommand = "say:Sir, battery 15 percent se kam ho gayi hai, charger laga lein.",
                    enabled = true
                ),
                MaxRoutine(
                    title = "Headphones Music Ready",
                    triggerType = RoutineTriggerType.HEADPHONES_PLUGGED,
                    actionCommand = "say:Headphones connect ho gaye hain Sir, music chalau?",
                    enabled = true
                ),
                MaxRoutine(
                    title = "Morning Weather Briefing",
                    triggerType = RoutineTriggerType.SCHEDULED_TIME,
                    triggerValue = "08:00",
                    actionCommand = "Aaj ka weather aur unread notifications batao",
                    enabled = false
                )
            )
            saveList(context, defaults)
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            _routines.value = defaults
            return defaults
        }

        val raw = prefs.getString(KEY_ROUTINES, "[]").orEmpty()
        val parsed = try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val type = RoutineTriggerType.entries.firstOrNull {
                        it.name == o.optString("triggerType")
                    } ?: RoutineTriggerType.SCHEDULED_TIME
                    add(
                        MaxRoutine(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", "Routine"),
                            triggerType = type,
                            triggerValue = o.optString("triggerValue", ""),
                            actionCommand = o.optString("actionCommand", ""),
                            enabled = o.optBoolean("enabled", true),
                            lastTriggeredStamp = o.optString("lastTriggeredStamp", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        _routines.value = parsed
        return parsed
    }

    fun addRoutine(context: Context, routine: MaxRoutine) {
        val current = load(context).toMutableList()
        current.add(0, routine)
        saveList(context, current)
    }

    fun toggleRoutine(context: Context, id: String, enabled: Boolean) {
        val current = load(context).map {
            if (it.id == id) it.copy(enabled = enabled) else it
        }
        saveList(context, current)
    }

    fun deleteRoutine(context: Context, id: String) {
        val current = load(context).filterNot { it.id == id }
        saveList(context, current)
    }

    fun markTriggered(context: Context, id: String, stamp: String) {
        val current = load(context).map {
            if (it.id == id) it.copy(lastTriggeredStamp = stamp) else it
        }
        saveList(context, current)
    }

    private fun saveList(context: Context, list: List<MaxRoutine>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("title", r.title)
                put("triggerType", r.triggerType.name)
                put("triggerValue", r.triggerValue)
                put("actionCommand", r.actionCommand)
                put("enabled", r.enabled)
                put("lastTriggeredStamp", r.lastTriggeredStamp)
            })
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ROUTINES, arr.toString()).apply()
        _routines.value = list
    }
}

object AutomationEngine {
    private const val TAG = "AutomationEngine"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var isStarted = false
    private var lastLowBatteryStamp = ""

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    fireTrigger(context, RoutineTriggerType.CHARGER_CONNECTED)
                }
                Intent.ACTION_BATTERY_LOW -> {
                    fireTrigger(context, RoutineTriggerType.BATTERY_LOW)
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val pct = (level * 100) / scale
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    val dayStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    if (pct in 1..15 && !isCharging && lastLowBatteryStamp != dayStamp) {
                        lastLowBatteryStamp = dayStamp
                        fireTrigger(context, RoutineTriggerType.BATTERY_LOW)
                    }
                }
                Intent.ACTION_HEADSET_PLUG -> {
                    val state = intent.getIntExtra("state", 0)
                    if (state == 1) {
                        fireTrigger(context, RoutineTriggerType.HEADPHONES_PLUGGED)
                    }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    fireTrigger(context, RoutineTriggerType.HEADPHONES_PLUGGED)
                }
                @Suppress("DEPRECATION")
                WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val info = intent.getParcelableExtra<NetworkInfo>(WifiManager.EXTRA_NETWORK_INFO)
                    if (info?.isConnected == true) {
                        fireTrigger(context, RoutineTriggerType.WIFI_CONNECTED)
                    }
                }
            }
        }
    }

    private val scheduleTickRunnable = object : Runnable {
        override fun run() {
            val ctx = appContext
            if (isStarted && ctx != null) {
                checkScheduledTimeRoutines(ctx)
                GeoFenceManager.checkGeoFences(ctx)
                mainHandler.postDelayed(this, 30_000L)
            }
        }
    }

    fun start(context: Context) {
        if (isStarted) return
        val ctx = context.applicationContext
        appContext = ctx
        RoutineStore.load(ctx)
        isStarted = true

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            @Suppress("DEPRECATION")
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        }
        try {
            ctx.registerReceiver(receiver, filter)
        } catch (e: Exception) {
            Log.w(TAG, "Failed registering automation receiver: ${e.message}")
        }
        mainHandler.removeCallbacks(scheduleTickRunnable)
        mainHandler.postDelayed(scheduleTickRunnable, 10_000L)
    }

    fun stop() {
        isStarted = false
        mainHandler.removeCallbacks(scheduleTickRunnable)
        try {
            appContext?.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
    }

    private fun checkScheduledTimeRoutines(context: Context) {
        val nowHm = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        val todayStamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val list = RoutineStore.load(context)
        for (r in list) {
            if (!r.enabled || r.triggerType != RoutineTriggerType.SCHEDULED_TIME) continue
            if (r.triggerValue.trim() == nowHm && r.lastTriggeredStamp != todayStamp) {
                RoutineStore.markTriggered(context, r.id, todayStamp)
                executeRoutine(context, r)
            }
        }
    }

    private fun fireTrigger(context: Context, type: RoutineTriggerType) {
        val minuteStamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        val list = RoutineStore.load(context)
        for (r in list) {
            if (!r.enabled || r.triggerType != type) continue
            if (r.lastTriggeredStamp == minuteStamp) continue
            RoutineStore.markTriggered(context, r.id, minuteStamp)
            executeRoutine(context, r)
        }
    }

    fun executeRoutine(context: Context, routine: MaxRoutine) {
        executor.execute {
            try {
                val cmd = routine.actionCommand.trim()
                if (cmd.isEmpty()) return@execute
                MaxRepository.logActivityAsync(context, "Routine: ${routine.title}", cmd, "UI")
                if (cmd.startsWith("say:", ignoreCase = true)) {
                    val spoken = cmd.substringAfter(":").trim()
                    ZoyaStateManager.updateTranscript(spoken)
                    ZoyaStateManager.backgroundService?.speakAloud(spoken)
                    return@execute
                }
                val instant = FastLocalCommandRouter.tryExecuteInstant(context, cmd)
                val output = instant ?: TextChatClient.sendUserText(context, cmd)
                if (output.isNotBlank()) {
                    ZoyaStateManager.updateTranscript(output)
                    ZoyaStateManager.backgroundService?.speakAloud(output)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Routine execution error: ${e.message}")
            }
        }
    }
}

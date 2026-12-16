package com.example

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class DeviceTelemetrySnapshot(
    val formattedTime: String,
    val formattedDate: String,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val temperatureC: Float
)

object DeviceTelemetryHelper {

    fun captureNow(context: Context): DeviceTelemetrySnapshot {
        val now = Date()
        val tz = TimeZone.getDefault()
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.US).apply { timeZone = tz }
        val dateFmt = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.US).apply { timeZone = tz }

        var pct = -1
        var isCharging = false
        var tempC = 0f

        try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val cap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
            pct = when {
                level >= 0 -> (level * 100) / scale
                cap in 0..100 -> cap
                else -> -1
            }
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            tempC = tempTenths / 10f
        } catch (_: Exception) {
        }

        return DeviceTelemetrySnapshot(
            formattedTime = timeFmt.format(now),
            formattedDate = dateFmt.format(now),
            batteryPercent = pct,
            isCharging = isCharging,
            temperatureC = tempC
        )
    }

    fun formatPromptContext(context: Context): String {
        val snap = captureNow(context)
        val batText = if (snap.batteryPercent >= 0) {
            "${snap.batteryPercent}% (${if (snap.isCharging) "charging" else "not charging"})"
        } else {
            "unknown"
        }
        return "LIVE REAL-TIME TELEMETRY: Time=${snap.formattedTime}, Date=${snap.formattedDate}, Battery=$batText, Timezone=${TimeZone.getDefault().id}."
    }

    fun formatFullStatusSpeech(context: Context): String {
        val snap = captureNow(context)
        val bat = if (snap.batteryPercent >= 0) {
            "${snap.batteryPercent}% (${if (snap.isCharging) "charging ho raha hai" else "charging par nahi hai"})"
        } else {
            "unavailable"
        }
        return "Sir, abhi ${snap.formattedTime} baj rahe hain, aaj ${snap.formattedDate} hai, aur mobile battery $bat hai."
    }
}

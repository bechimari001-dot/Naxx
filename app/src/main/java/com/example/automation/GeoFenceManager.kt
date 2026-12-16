package com.example.automation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.example.ZoyaStateManager
import com.example.data.MaxRepository
import com.example.data.UserPrefsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class GeoFenceZone(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float = 350f,
    val onEnterMacro: String = "Work Mode",
    val onExitMacro: String = "",
    val isInsideNow: Boolean = false,
    val enabled: Boolean = true
)

object GeoFenceManager {
    private const val PREFS_NAME = "max_geofence_prefs"
    private const val KEY_ZONES = "geofence_zones_json"

    @Volatile
    private var lastCheckedMs = 0L

    private val _zones = MutableStateFlow<List<GeoFenceZone>>(emptyList())
    val zones: StateFlow<List<GeoFenceZone>> = _zones

    fun load(context: Context): List<GeoFenceZone> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ZONES, "[]").orEmpty()
        val parsed = try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        GeoFenceZone(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            name = o.optString("name", "Kaam Site"),
                            latitude = o.optDouble("lat", 0.0),
                            longitude = o.optDouble("lon", 0.0),
                            radiusMeters = o.optDouble("radius", 350.0).toFloat(),
                            onEnterMacro = o.optString("onEnterMacro", "Work Mode"),
                            onExitMacro = o.optString("onExitMacro", ""),
                            isInsideNow = o.optBoolean("isInsideNow", false),
                            enabled = o.optBoolean("enabled", true)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        _zones.value = parsed
        return parsed
    }

    fun saveCurrentLocationAsZone(
        context: Context,
        zoneName: String,
        onEnterMacro: String,
        onExitMacro: String = "",
        radiusMeters: Float = 350f
    ): String {
        val loc = getBestCoarseLocation(context)
            ?: return "Location abhi nahi mil paayi, Sir — phone ki Location ON karein aur permission allow karein."
        val cleanName = zoneName.trim().ifBlank { "Kaam Site" }
        val existing = load(context).filterNot { it.name.equals(cleanName, ignoreCase = true) }.toMutableList()
        existing.add(
            0,
            GeoFenceZone(
                name = cleanName,
                latitude = loc.latitude,
                longitude = loc.longitude,
                radiusMeters = radiusMeters.coerceIn(150f, 1500f),
                onEnterMacro = onEnterMacro.trim(),
                onExitMacro = onExitMacro.trim(),
                isInsideNow = true,
                enabled = true
            )
        )
        saveList(context, existing)
        MaxRepository.logActivityAsync(
            context,
            "Geo-Fence Saved: $cleanName",
            "Enter -> $onEnterMacro (${radiusMeters.toInt()}m)",
            "Navigation"
        )
        return "Sir, '$cleanName' location save ho gayi hai (${radiusMeters.toInt()}m radius) — pahunchte hi '$onEnterMacro' auto-start hoga."
    }

    fun toggleZone(context: Context, id: String, enabled: Boolean) {
        val updated = load(context).map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveList(context, updated)
    }

    fun deleteZone(context: Context, id: String) {
        val updated = load(context).filterNot { it.id == id }
        saveList(context, updated)
    }

    fun checkGeoFences(context: Context) {
        if (!UserPrefsStore.isGeoFenceEnabled(context)) return
        val now = System.currentTimeMillis()
        if (now - lastCheckedMs < 90_000L) return
        lastCheckedMs = now

        val list = load(context)
        if (list.isEmpty()) return
        val current = getBestCoarseLocation(context) ?: return

        var changed = false
        val updated = list.map { zone ->
            if (!zone.enabled) return@map zone
            val dist = FloatArray(1)
            Location.distanceBetween(current.latitude, current.longitude, zone.latitude, zone.longitude, dist)
            val inside = dist[0] <= zone.radiusMeters
            if (inside != zone.isInsideNow) {
                changed = true
                if (inside && zone.onEnterMacro.isNotBlank()) {
                    val notice = "Sir, aap '${zone.name}' zone me pahunch gaye hain — '${zone.onEnterMacro}' ON kar raha hoon."
                    ZoyaStateManager.updateTranscript(notice)
                    ZoyaStateManager.backgroundService?.speakAloud(notice)
                    AppMacroEngine.runMacroByName(context, zone.onEnterMacro)
                    MaxRepository.logActivityAsync(context, "Geo-Fence Arrived: ${zone.name}", zone.onEnterMacro, "Navigation")
                } else if (!inside && zone.onExitMacro.isNotBlank()) {
                    val notice = "Sir, aap '${zone.name}' se bahar nikle hain — '${zone.onExitMacro}' ON kar raha hoon."
                    ZoyaStateManager.updateTranscript(notice)
                    ZoyaStateManager.backgroundService?.speakAloud(notice)
                    AppMacroEngine.runMacroByName(context, zone.onExitMacro)
                    MaxRepository.logActivityAsync(context, "Geo-Fence Left: ${zone.name}", zone.onExitMacro, "Navigation")
                }
                zone.copy(isInsideNow = inside)
            } else {
                zone
            }
        }
        if (changed) {
            saveList(context, updated)
        }
    }

    fun handleVoiceCommand(
        context: Context,
        action: String,
        zoneName: String,
        macroName: String
    ): String {
        return when (action.lowercase()) {
            "save" -> saveCurrentLocationAsZone(
                context,
                zoneName.ifBlank { "Kaam Site" },
                macroName.ifBlank { if (zoneName.contains("home", true)) "Night Mode" else "Work Mode" }
            )
            "list" -> {
                val list = load(context)
                if (list.isEmpty()) {
                    "Abhi koi Geo-Fence zone save nahi hai, Sir. 'Meri current location Kaam Site save karo' bolein."
                } else {
                    list.joinToString("; ") { "${it.name} -> ${it.onEnterMacro} (${if (it.isInsideNow) "Inside" else "Outside"})" }
                }
            }
            else -> {
                checkGeoFences(context)
                val list = load(context)
                val insideZones = list.filter { it.isInsideNow }
                if (insideZones.isEmpty()) {
                    "Abhi aap kisi saved Geo-Fence zone (${list.size} saved) ke andar nahi hain, Sir."
                } else {
                    "Sir, aap abhi '${insideZones.joinToString(", ") { it.name }}' zone me hain."
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestCoarseLocation(context: Context): Location? {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        var best: Location? = null
        for (provider in lm.getProviders(true)) {
            val loc = try { lm.getLastKnownLocation(provider) } catch (_: Exception) { null } ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        return best
    }

    private fun saveList(context: Context, list: List<GeoFenceZone>) {
        val arr = JSONArray()
        list.forEach { z ->
            arr.put(JSONObject().apply {
                put("id", z.id)
                put("name", z.name)
                put("lat", z.latitude)
                put("lon", z.longitude)
                put("radius", z.radiusMeters.toDouble())
                put("onEnterMacro", z.onEnterMacro)
                put("onExitMacro", z.onExitMacro)
                put("isInsideNow", z.isInsideNow)
                put("enabled", z.enabled)
            })
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ZONES, arr.toString()).apply()
        _zones.value = list
    }
}

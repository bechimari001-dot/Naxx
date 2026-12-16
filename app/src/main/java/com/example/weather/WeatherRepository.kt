package com.example.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.example.data.UserPrefsStore
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class LiveWeatherUiState(
    val isLoading: Boolean = false,
    val temperatureC: Int? = null,
    val feelsLikeC: Int? = null,
    val highC: Int? = null,
    val lowC: Int? = null,
    val humidityPercent: Int? = null,
    val conditionLabel: String = "Weather",
    val locationLabel: String = "Tap to sync",
    val isDay: Boolean = true,
    val errorHint: String? = null
)

object WeatherRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @SuppressLint("MissingPermission")
    fun fetchCurrentWeather(context: Context): LiveWeatherUiState {
        return try {
            val resolvedCoords = resolveCoordinates(context)
            if (resolvedCoords == null) {
                return LiveWeatherUiState(
                    isLoading = false,
                    conditionLabel = "Location off",
                    locationLabel = "Allow location or set city",
                    errorHint = "Location permission missing"
                )
            }

            val (lat, lon, cityLabel) = resolvedCoords
            val url =
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code" +
                    "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
            val request = Request.Builder().url(url).get().build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return LiveWeatherUiState(
                        isLoading = false,
                        conditionLabel = "Weather unavailable",
                        locationLabel = cityLabel,
                        errorHint = "HTTP ${response.code}"
                    )
                }
                val body = response.body?.string().orEmpty()
                val json = JSONObject(body)
                val current = json.getJSONObject("current")
                val daily = json.optJSONObject("daily")

                val temp = current.optDouble("temperature_2m", Double.NaN)
                val feels = current.optDouble("apparent_temperature", temp)
                val humidity = current.optInt("relative_humidity_2m", -1)
                val weatherCode = current.optInt("weather_code", 0)
                val isDay = current.optInt("is_day", 1) == 1

                val high = daily?.optJSONArray("temperature_2m_max")?.optDouble(0, Double.NaN) ?: Double.NaN
                val low = daily?.optJSONArray("temperature_2m_min")?.optDouble(0, Double.NaN) ?: Double.NaN

                LiveWeatherUiState(
                    isLoading = false,
                    temperatureC = if (!temp.isNaN()) temp.roundToInt() else null,
                    feelsLikeC = if (!feels.isNaN()) feels.roundToInt() else null,
                    highC = if (!high.isNaN()) high.roundToInt() else null,
                    lowC = if (!low.isNaN()) low.roundToInt() else null,
                    humidityPercent = if (humidity >= 0) humidity else null,
                    conditionLabel = mapWmoCodeToLabel(weatherCode),
                    locationLabel = cityLabel,
                    isDay = isDay,
                    errorHint = null
                )
            }
        } catch (e: Exception) {
            LiveWeatherUiState(
                isLoading = false,
                conditionLabel = "Weather offline",
                locationLabel = "Tap to retry",
                errorHint = e.message
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun resolveCoordinates(context: Context): Triple<Double, Double, String>? {
        val manualCity = UserPrefsStore.getManualCity(context)
        if (manualCity.isNotBlank()) {
            geocodeCity(manualCity)?.let { return it }
        }

        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCoarse) {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val providers = lm?.getProviders(true).orEmpty()
            var bestLocation: Location? = null
            for (provider in providers) {
                val loc = try {
                    lm?.getLastKnownLocation(provider)
                } catch (_: Exception) {
                    null
                } ?: continue
                if (bestLocation == null || loc.accuracy < bestLocation.accuracy) {
                    bestLocation = loc
                }
            }
            if (bestLocation != null) {
                val city = reverseGeocodeCity(context, bestLocation.latitude, bestLocation.longitude)
                    ?: "Local Area"
                return Triple(bestLocation.latitude, bestLocation.longitude, city)
            }
        }

        // Fallback to approximate IP-based city lookup (no permissions needed)
        return fetchIpGeoApprox()
    }

    private fun geocodeCity(city: String): Triple<Double, Double, String>? {
        return try {
            val encoded = URLEncoder.encode(city, "UTF-8")
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val arr = json.optJSONArray("results") ?: return null
                if (arr.length() == 0) return null
                val first = arr.getJSONObject(0)
                val lat = first.getDouble("latitude")
                val lon = first.getDouble("longitude")
                val name = first.optString("name", city)
                Triple(lat, lon, name)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun reverseGeocodeCity(context: Context, lat: Double, lon: Double): String? {
        return try {
            @Suppress("DEPRECATION")
            val addresses = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)
            val addr = addresses?.firstOrNull()
            addr?.locality ?: addr?.subAdminArea ?: addr?.adminArea
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchIpGeoApprox(): Triple<Double, Double, String>? {
        return try {
            val req = Request.Builder().url("https://ipwho.is/").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!json.optBoolean("success", false)) return null
                val lat = json.optDouble("latitude", Double.NaN)
                val lon = json.optDouble("longitude", Double.NaN)
                if (lat.isNaN() || lon.isNaN()) return null
                val city = json.optString("city", "").ifBlank { json.optString("region", "Local") }
                Triple(lat, lon, city)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun mapWmoCodeToLabel(code: Int): String = when (code) {
        0 -> "Clear Sky"
        1 -> "Mainly Clear"
        2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Fair"
    }
}

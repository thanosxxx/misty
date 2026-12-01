package com.example.mistymountains

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

enum class SceneMode(val id: String, val label: String) {
    LIVE("live", "Live Weather"),
    CLOUDY("cloudy", "Cloudy (Default)"),
    SUNNY("sunny", "Sunny"),
    NIGHT("night", "Night"),
    RAIN("rain", "Rain"),
    STORM("storm", "Storm & Thunder"),
    SNOW("snow", "Snow");

    companion object {
        fun fromId(id: String?): SceneMode =
            values().firstOrNull { it.id == id } ?: CLOUDY
    }
}

enum class PrecipitationType {
    NONE,
    RAIN,
    STORM,
    SNOW
}

data class WeatherState(
    val mode: SceneMode,
    val windKmh: Float,
    val isNight: Boolean,
    val isSunny: Boolean,
    val isOvercast: Boolean,
    val precipitation: PrecipitationType,
    val statusText: String
)

object WeatherRepository {
    private const val PREFS = "misty_weather_prefs"
    private const val KEY_MODE = "scene_mode"
    private const val KEY_WIND = "wind_kmh"
    private const val KEY_THUNDER_SOUND = "thunder_sound_enabled"
    private const val KEY_LIVE_IS_DAY = "live_is_day"
    private const val KEY_LIVE_CODE = "live_code"
    private const val KEY_LIVE_WIND = "live_wind"
    private const val KEY_LAST_FETCH_MS = "last_fetch_ms"
    private const val KEY_STATUS = "status_text"

    private const val DEFAULT_LAT = 37.9838
    private const val DEFAULT_LON = 23.7275

    fun getSelectedMode(context: Context): SceneMode {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SceneMode.fromId(prefs.getString(KEY_MODE, SceneMode.CLOUDY.id))
    }
    
 private fun isClockNight(): Boolean {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return hour >= 20 || hour < 6
}
    fun setSelectedMode(context: Context, mode: SceneMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.id)
            .apply()
    }

    fun getManualWind(context: Context): Float {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getFloat(KEY_WIND, 14f)
    }

    fun setManualWind(context: Context, windKmh: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_WIND, windKmh.coerceIn(0f, 65f))
            .apply()
    }

    fun isThunderSoundEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_THUNDER_SOUND, true)
    }

    fun setThunderSoundEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_THUNDER_SOUND, enabled)
            .apply()
    }

    fun getEffectiveWeather(context: Context): WeatherState {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val mode = getSelectedMode(context)
        val manualWind = getManualWind(context)

        return when (mode) {
            SceneMode.CLOUDY -> WeatherState(
                mode = mode,
                windKmh = manualWind,
                isNight = false,
                isSunny = false,
                isOvercast = false,
                precipitation = PrecipitationType.NONE,
                statusText = "Simulated: Cloudy Day • Wind ${manualWind.toInt()} km/h"
            )
            SceneMode.SUNNY -> WeatherState(
                mode = mode,
                windKmh = manualWind,
                isNight = false,
                isSunny = true,
                isOvercast = false,
                precipitation = PrecipitationType.NONE,
                statusText = "Simulated: Sunny Sky • Wind ${manualWind.toInt()} km/h"
            )
            SceneMode.NIGHT -> WeatherState(
                mode = mode,
                windKmh = manualWind,
                isNight = true,
                isSunny = false,
                isOvercast = false,
                precipitation = PrecipitationType.NONE,
                statusText = "Simulated: Night • Wind ${manualWind.toInt()} km/h"
            )
            SceneMode.RAIN -> {
                val effectiveWind = maxOf(manualWind, 18f)
                WeatherState(
                    mode = mode,
                    windKmh = effectiveWind,
                    isNight = isClockNight(),
                    isSunny = false,
                    isOvercast = true,
                    precipitation = PrecipitationType.RAIN,
                    statusText = "Simulated: Rain • Wind ${effectiveWind.toInt()} km/h"
                )
            }
            SceneMode.STORM -> {
                val effectiveWind = maxOf(manualWind, 34f)
                WeatherState(
                    mode = mode,
                    windKmh = effectiveWind,
                    isNight = isClockNight(),
                    isSunny = false,
                    isOvercast = true,
                    precipitation = PrecipitationType.STORM,
                    statusText = "Simulated: Thunderstorm • Wind ${effectiveWind.toInt()} km/h"
                )
            }
            SceneMode.SNOW -> WeatherState(
                mode = mode,
                windKmh = manualWind,
                isNight = isClockNight(),
                isSunny = false,
                isOvercast = true,
                precipitation = PrecipitationType.SNOW,
                statusText = "Simulated: Snowfall • Wind ${manualWind.toInt()} km/h"
            )
            SceneMode.LIVE -> {
                val isDay = prefs.getInt(KEY_LIVE_IS_DAY, 1) == 1
                val code = prefs.getInt(KEY_LIVE_CODE, 2)
                val liveWind = prefs.getFloat(KEY_LIVE_WIND, 12f)
                val status = prefs.getString(KEY_STATUS, "Live: Partly Cloudy • ${liveWind.toInt()} km/h")
                    ?: "Live Weather"

                val precip = when (code) {
                    in 51..67, in 80..82 -> PrecipitationType.RAIN
                    in 71..77, in 85..86 -> PrecipitationType.SNOW
                    in 95..99 -> PrecipitationType.STORM
                    else -> PrecipitationType.NONE
                }
                val sunny = isDay && (code == 0 || code == 1)
                val overcast = (code == 3) || (code in 45..48) || (precip != PrecipitationType.NONE)

                WeatherState(
                    mode = mode,
                    windKmh = liveWind,
                    isNight = !isDay,
                    isSunny = sunny,
                    isOvercast = overcast,
                    precipitation = precip,
                    statusText = status
                )
            }
        }
    }

    fun refreshIfStale(context: Context, force: Boolean = false, onComplete: (() -> Unit)? = null) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastFetch = prefs.getLong(KEY_LAST_FETCH_MS, 0L)
        val now = System.currentTimeMillis()
        if (!force && (now - lastFetch) < 30 * 60 * 1000L) {
            onComplete?.invoke()
            return
        }

        val appCtx = context.applicationContext
        thread(start = true) {
            try {
                val (lat, lon, locLabel) = resolveCoordinates(appCtx)
                val urlStr =
                    "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=weather_code,wind_speed_10m,is_day"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                    requestMethod = "GET"
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val current = JSONObject(body).getJSONObject("current")
                val code = current.getInt("weather_code")
                val wind = current.getDouble("wind_speed_10m").toFloat()
                val isDay = current.getInt("is_day")

                val desc = describeWmoCode(code, isDay == 1)
                val summary = "Live ($locLabel): $desc • Wind ${wind.toInt()} km/h"

                prefs.edit()
                    .putInt(KEY_LIVE_CODE, code)
                    .putFloat(KEY_LIVE_WIND, wind)
                    .putInt(KEY_LIVE_IS_DAY, isDay)
                    .putLong(KEY_LAST_FETCH_MS, System.currentTimeMillis())
                    .putString(KEY_STATUS, summary)
                    .apply()
            } catch (_: Exception) {
                prefs.edit()
                    .putString(KEY_STATUS, "Live Weather (offline fallback)")
                    .apply()
            } finally {
                onComplete?.invoke()
            }
        }
    }

    private fun resolveCoordinates(context: Context): Triple<Double, Double, String> {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

        if (hasFine || hasCoarse) {
            try {
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                val providers = lm?.getProviders(true) ?: emptyList()
                for (p in providers) {
                    val loc = lm?.getLastKnownLocation(p)
                    if (loc != null) {
                        return Triple(loc.latitude, loc.longitude, "Local")
                    }
                }
            } catch (_: Exception) {
            }
        }
        return Triple(DEFAULT_LAT, DEFAULT_LON, "Athens")
    }

    private fun describeWmoCode(code: Int, isDay: Boolean): String {
        val timePrefix = if (isDay) "" else "Night • "
        val base = when (code) {
            0 -> "Clear Sky"
            1 -> "Mainly Sunny"
            2 -> "Partly Cloudy"
            3 -> "Overcast"
            in 45..48 -> "Misty Fog"
            in 51..67, in 80..82 -> "Rain"
            in 71..77, in 85..86 -> "Snow"
            in 95..99 -> "Thunderstorm"
            else -> "Cloudy"
        }
        return timePrefix + base
    }

   
}

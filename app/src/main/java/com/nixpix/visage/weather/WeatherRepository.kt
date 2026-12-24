package com.nixpix.visage.weather

import android.content.Context
import com.nixpix.visage.model.DailyPoint
import com.nixpix.visage.model.HourlyPoint
import com.nixpix.visage.model.VisageSettings
import com.nixpix.visage.model.WeatherData
import com.nixpix.visage.model.WeatherKind
import com.nixpix.visage.model.dateLabelFromDate
import com.nixpix.visage.model.dayLabelFromDate
import com.nixpix.visage.model.weatherCondition
import com.nixpix.visage.model.weatherKind
import com.nixpix.visage.util.CommandParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class WeatherRepository(private val context: Context) {

    data class GeoLocation(val name: String, val region: String?, val latitude: Double, val longitude: Double)

    data class WeatherResult(val data: WeatherData?, val error: String?)

    private val prefs = context.getSharedPreferences("visage_weather", Context.MODE_PRIVATE)

    suspend fun getWeather(settings: VisageSettings, forceLocationRefresh: Boolean = false): WeatherResult = withContext(Dispatchers.IO) {
        val override = settings.cityOverride?.trim().orEmpty()
        val location: GeoLocation? = if (override.isNotEmpty()) {
            val cached = readAutoLocation()
            if (cached != null && cached.name.equals(override, ignoreCase = true)) cached else geocodeCity(override)
        } else {
            resolveAutoLocation(forceLocationRefresh)
        }
        if (location == null) {
            return@withContext WeatherResult(null, if (override.isNotEmpty()) "I couldn't find \"$override\". Try a nearby larger city." else "I couldn't work out your location. Add a city in Settings, or check your connection.")
        }
        val unit = if (settings.useFahrenheit) "fahrenheit" else "celsius"
        val windUnit = if (settings.useFahrenheit) "mph" else "kmh"
        val unitSymbol = if (settings.useFahrenheit) "°F" else "°C"
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${location.latitude}&longitude=${location.longitude}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,wind_speed_10m" +
            "&hourly=temperature_2m,precipitation_probability,weather_code" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
            "&timezone=auto&forecast_days=7&temperature_unit=$unit&wind_speed_unit=$windUnit"
        try {
            val body = httpGet(url, 8000)
            val data = parseForecast(body, location.name, location.region, unitSymbol, isCached = false)
            saveCache(body, location, unitSymbol)
            WeatherResult(data, null)
        } catch (e: Exception) {
            val cached = readCache(location.name, unitSymbol)
            if (cached != null) {
                WeatherResult(cached, null)
            } else {
                WeatherResult(null, "I couldn't reach the forecast service. Check your connection and try again.")
            }
        }
    }

    suspend fun fetchForCity(city: String, fahrenheit: Boolean): WeatherResult = withContext(Dispatchers.IO) {
        val loc = geocodeCity(city) ?: return@withContext WeatherResult(null, "I couldn't find \"$city\". Try a nearby larger city.")
        val unit = if (fahrenheit) "fahrenheit" else "celsius"
        val windUnit = if (fahrenheit) "mph" else "kmh"
        val unitSymbol = if (fahrenheit) "°F" else "°C"
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${loc.latitude}&longitude=${loc.longitude}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,wind_speed_10m" +
            "&hourly=temperature_2m,precipitation_probability,weather_code" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
            "&timezone=auto&forecast_days=7&temperature_unit=$unit&wind_speed_unit=$windUnit"
        try {
            val body = httpGet(url, 8000)
            val data = parseForecast(body, loc.name, loc.region, unitSymbol, isCached = false)
            WeatherResult(data, null)
        } catch (e: Exception) {
            WeatherResult(null, "I couldn't reach the forecast service. Check your connection and try again.")
        }
    }

    fun cachedWeather(): WeatherData? {
        val raw = prefs.getString(KEY_CACHE, null) ?: return null
        return try {
            val wrapper = JSONObject(raw)
            parseForecast(
                wrapper.getJSONObject("payload").toString(),
                wrapper.getString("location"),
                wrapper.optString("region").takeIf { it.isNotBlank() && it != "null" },
                wrapper.optString("unit", "°C"),
                isCached = true
            )
        } catch (_: Exception) { null }
    }

    fun cachedLocationLabel(): String? = try {
        val raw = prefs.getString(KEY_CACHE, null) ?: return null
        JSONObject(raw).optString("location").takeIf { it.isNotBlank() }
    } catch (_: Exception) { null }

    suspend fun geocodeCity(city: String): GeoLocation? = withContext(Dispatchers.IO) {
        try {
            val q = URLEncoder.encode(city.trim(), "UTF-8")
            val body = httpGet("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&language=en&format=json", 6000)
            val results = JSONObject(body).optJSONArray("results") ?: return@withContext null
            if (results.length() == 0) return@withContext null
            val r = results.getJSONObject(0)
            GeoLocation(
                name = r.getString("name"),
                region = listOfNotNull(r.optString("admin1").takeIf { it.isNotBlank() }, r.optString("country").takeIf { it.isNotBlank() }).joinToString(", ").takeIf { it.isNotBlank() },
                latitude = r.getDouble("latitude"),
                longitude = r.getDouble("longitude")
            )
        } catch (_: Exception) { null }
    }

    private fun resolveAutoLocation(forceRefresh: Boolean): GeoLocation? {
        val saved = readAutoLocation()
        val ageMs = System.currentTimeMillis() - prefs.getLong(KEY_LOCATION_TIME, 0L)
        if (!forceRefresh && saved != null && ageMs in 0..(12L * 60 * 60 * 1000)) return saved
        val fresh = ipLocate()
        if (fresh != null) {
            prefs.edit()
                .putString(KEY_LOCATION, JSONObject().apply {
                    put("name", fresh.name); put("region", fresh.region ?: ""); put("latitude", fresh.latitude); put("longitude", fresh.longitude)
                }.toString())
                .putLong(KEY_LOCATION_TIME, System.currentTimeMillis())
                .apply()
            return fresh
        }
        if (saved != null) return saved
        // Both IP lookups failed: report it honestly instead of guessing a city.
        return null
    }

    private fun readAutoLocation(): GeoLocation? {
        val raw = prefs.getString(KEY_LOCATION, null) ?: return null
        return try {
            val o = JSONObject(raw)
            GeoLocation(o.getString("name"), o.optString("region").takeIf { it.isNotBlank() }, o.getDouble("latitude"), o.getDouble("longitude"))
        } catch (_: Exception) { null }
    }

    private fun ipLocate(): GeoLocation? {
        // Primary: ipwho.is (HTTPS, no key).
        try {
            val o = JSONObject(httpGet("https://ipwho.is/", 5000))
            if (o.optBoolean("success", false)) {
                val city = o.optString("city").takeIf { it.isNotBlank() }
                if (city != null) {
                    return GeoLocation(
                        city,
                        listOfNotNull(
                            o.optString("region").takeIf { it.isNotBlank() },
                            o.optString("country").takeIf { it.isNotBlank() }
                        ).joinToString(", ").takeIf { it.isNotBlank() },
                        o.getDouble("latitude"),
                        o.getDouble("longitude")
                    )
                }
            }
        } catch (_: Exception) { /* try fallback */ }
        // Fallback: ipapi.co.
        try {
            val o = JSONObject(httpGet("https://ipapi.co/json/", 5000))
            val city = o.optString("city").takeIf { it.isNotBlank() } ?: return null
            return GeoLocation(city, listOfNotNull(o.optString("region").takeIf { it.isNotBlank() }, o.optString("country_name").takeIf { it.isNotBlank() }).joinToString(", ").takeIf { it.isNotBlank() }, o.getDouble("latitude"), o.getDouble("longitude"))
        } catch (_: Exception) { return null }
    }

    private fun httpGet(url: String, timeoutMs: Int): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Visage/2.0 (Android; local AI companion)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun saveCache(payload: String, location: GeoLocation, unitSymbol: String) {
        try {
            val wrapper = JSONObject().apply {
                put("location", location.name)
                put("region", location.region ?: "")
                put("unit", unitSymbol)
                put("savedAt", System.currentTimeMillis())
                put("payload", JSONObject(payload))
            }
            prefs.edit().putString(KEY_CACHE, wrapper.toString()).apply()
        } catch (_: Exception) { /* caching is best-effort */ }
    }

    private fun readCache(locationName: String, unitSymbol: String): WeatherData? {
        val raw = prefs.getString(KEY_CACHE, null) ?: return null
        return try {
            val wrapper = JSONObject(raw)
            if (!wrapper.optString("location").equals(locationName, ignoreCase = true)) return null
            if (wrapper.optString("unit", "°C") != unitSymbol) return null
            parseForecast(
                wrapper.getJSONObject("payload").toString(),
                wrapper.getString("location"),
                wrapper.optString("region").takeIf { it.isNotBlank() && it != "null" },
                wrapper.optString("unit", "°C"),
                isCached = true
            )
        } catch (_: Exception) { null }
    }

    private fun parseForecast(json: String, location: String, region: String?, unitSymbol: String, isCached: Boolean): WeatherData {
        val root = JSONObject(json)
        val current = root.getJSONObject("current")
        val daily = root.getJSONObject("daily")
        val hourly = root.getJSONObject("hourly")

        val dailyTimes = daily.getJSONArray("time")
        val dailyCodes = daily.getJSONArray("weather_code")
        val highs = daily.getJSONArray("temperature_2m_max")
        val lows = daily.getJSONArray("temperature_2m_min")
        val precips = daily.getJSONArray("precipitation_probability_max")
        val sunrises = daily.optJSONArray("sunrise")
        val sunsets = daily.optJSONArray("sunset")

        val days = mutableListOf<DailyPoint>()
        for (i in 0 until minOf(7, dailyTimes.length(), dailyCodes.length(), highs.length(), lows.length())) {
            val date = dailyTimes.optString(i)
            days += DailyPoint(
                dayLabel = dayLabelFromDate(date, i),
                dateLabel = dateLabelFromDate(date),
                weatherCode = dailyCodes.optInt(i, 0),
                high = highs.optDouble(i, 0.0).roundToInt(),
                low = lows.optDouble(i, 0.0).roundToInt(),
                precipProbability = precips.optInt(i, 0).coerceIn(0, 100)
            )
        }

        val hourlyTimes = hourly.getJSONArray("time")
        val hourlyTemps = hourly.getJSONArray("temperature_2m")
        val hourlyPrecips = hourly.getJSONArray("precipitation_probability")
        val hourlyCodes = hourly.getJSONArray("weather_code")
        val offset = root.optInt("utc_offset_seconds", 0)
        val localNow = LocalDateTime.now(ZoneOffset.UTC).plusSeconds(offset.toLong())
        val currentKey = localNow.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:00", Locale.US))
        var startIndex = 0
        for (i in 0 until hourlyTimes.length()) {
            if (hourlyTimes.optString(i) >= currentKey) { startIndex = i; break }
        }
        val hours = mutableListOf<HourlyPoint>()
        val endIndex = minOf(hourlyTimes.length(), startIndex + 12, hourlyTemps.length(), hourlyPrecips.length(), hourlyCodes.length())
        for (i in startIndex until endIndex) {
            val rawTime = hourlyTimes.optString(i)
            val hhmm = rawTime.substringAfter('T', rawTime).take(5)
            hours += HourlyPoint(
                time = hhmm,
                temperature = hourlyTemps.optDouble(i, 0.0).roundToInt(),
                weatherCode = hourlyCodes.optInt(i, 0),
                precipProbability = hourlyPrecips.optInt(i, 0).coerceIn(0, 100),
                isNow = i == startIndex
            )
        }

        val code = current.optInt("weather_code", 0)
        return WeatherData(
            location = location,
            region = region,
            temperature = current.optDouble("temperature_2m", 0.0).roundToInt(),
            feelsLike = current.optDouble("apparent_temperature", current.optDouble("temperature_2m", 0.0)).roundToInt(),
            humidity = current.optInt("relative_humidity_2m", 0),
            windSpeed = current.optDouble("wind_speed_10m", 0.0).roundToInt(),
            isDay = current.optInt("is_day", 1) == 1,
            weatherCode = code,
            high = days.firstOrNull()?.high ?: current.optDouble("temperature_2m", 0.0).roundToInt(),
            low = days.firstOrNull()?.low ?: current.optDouble("temperature_2m", 0.0).roundToInt(),
            precipProbability = days.firstOrNull()?.precipProbability ?: 0,
            sunrise = sunrises?.optString(0)?.substringAfter('T'),
            sunset = sunsets?.optString(0)?.substringAfter('T'),
            hourly = hours,
            daily = days,
            unitSymbol = unitSymbol,
            updatedAt = System.currentTimeMillis(),
            isCached = isCached
        )
    }

    companion object {
        private const val KEY_CACHE = "weather_cache_v1"
        private const val KEY_LOCATION = "auto_location_v1"
        private const val KEY_LOCATION_TIME = "auto_location_time_v1"

        /**
         * Builds a short, accurate spoken/written summary directly from structured forecast data.
         * Keeping this deterministic means weather replies can never hallucinate numbers.
         */
        fun buildWeatherReply(data: WeatherData, userText: String): String {
            val unit = data.unitSymbol
            val cond = data.condition.lowercase(Locale.ENGLISH)
            val tomorrow = CommandParser.isTomorrowQuery(userText) && data.daily.size > 1
            val tonight = CommandParser.isTonightQuery(userText)
            val rain = CommandParser.isRainQuery(userText)
            val snow = CommandParser.isSnowQuery(userText)
            val day = if (tomorrow) data.daily[1] else data.daily.firstOrNull()
            val place = data.location

            val sb = StringBuilder()
            if (tomorrow && day != null) {
                sb.append("Tomorrow in $place: ${weatherCondition(day.weatherCode).lowercase(Locale.ENGLISH)}, high ${day.high}$unit and low ${day.low}$unit, with a ${day.precipProbability}% chance of precipitation.")
            } else {
                sb.append("Right now in $place it's ${data.temperature}$unit and $cond, feeling like ${data.feelsLike}$unit.")
                if (tonight && day != null) {
                    sb.append(" Tonight's low is ${day.low}$unit with a ${day.precipProbability}% chance of precipitation.")
                } else if (day != null) {
                    sb.append(" Today's high is ${day.high}$unit, low ${day.low}$unit, with a ${day.precipProbability}% chance of precipitation.")
                }
            }

            val targetPrecip = day?.precipProbability ?: data.precipProbability
            val targetKind = day?.let { weatherKind(it.weatherCode) } ?: data.kind
            if (rain) {
                sb.append(
                    when {
                        targetPrecip >= 50 || targetKind == WeatherKind.RAIN || targetKind == WeatherKind.STORM -> " Definitely bring an umbrella."
                        targetPrecip >= 25 || targetKind == WeatherKind.DRIZZLE -> " An umbrella is a safe bet."
                        else -> " Rain looks unlikely, so you can probably leave the umbrella at home."
                    }
                )
            } else if (snow) {
                sb.append(if (targetKind == WeatherKind.SNOW || targetPrecip >= 40) " Snow is possible, so bundle up." else " Snow doesn't look likely.")
            } else if (!tomorrow && data.daily.size > 1) {
                val d1 = data.daily[1]
                sb.append(" Tomorrow: ${weatherCondition(d1.weatherCode).lowercase(Locale.ENGLISH)}, ${d1.high}$unit / ${d1.low}$unit, ${d1.precipProbability}% precipitation.")
            }
            return sb.toString().replace(Regex("\\s+"), " ").trim()
        }
    }
}

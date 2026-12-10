package ba.namjera.launcher

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Locale

internal data class WeatherDay(
    val date: LocalDate,
    val highCelsius: Int,
    val lowCelsius: Int,
    val weatherCode: Int,
    val precipitationChance: Int?
)

internal data class WeatherForecast(
    val city: String,
    val country: String,
    val currentCelsius: Int,
    val currentWeatherCode: Int,
    val days: List<WeatherDay>
)

internal object WeatherService {
    private const val CACHE_NAME = "clearspace_weather_cache"
    private const val CACHE_CITY = "city"
    private const val CACHE_FETCHED_AT = "fetched_at"
    private const val CACHE_FORECAST = "forecast"

    fun readCache(context: Context, city: String): Pair<WeatherForecast?, Long> {
        val cache = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)
        val requestedCity = city.trim().lowercase(Locale.ROOT)
        if (cache.getString(CACHE_CITY, null) != requestedCity) return null to 0L
        val saved = cache.getString(CACHE_FORECAST, null) ?: return null to 0L
        val forecast = runCatching {
            val json = JSONObject(saved)
            val savedDays = json.getJSONArray("days")
            val days = (0 until savedDays.length()).map { index ->
                val day = savedDays.getJSONObject(index)
                WeatherDay(
                    date = LocalDate.parse(day.getString("date")),
                    highCelsius = day.getInt("high"),
                    lowCelsius = day.getInt("low"),
                    weatherCode = day.getInt("code"),
                    precipitationChance = if (day.isNull("precipitation")) null else day.getInt("precipitation")
                )
            }
            WeatherForecast(
                city = json.getString("displayCity"),
                country = json.optString("country"),
                currentCelsius = json.getInt("current"),
                currentWeatherCode = json.getInt("currentCode"),
                days = days
            )
        }.getOrNull()
        return forecast to cache.getLong(CACHE_FETCHED_AT, 0L)
    }

    fun writeCache(context: Context, city: String, forecast: WeatherForecast) {
        val days = org.json.JSONArray().apply {
            forecast.days.forEach { day ->
                put(JSONObject()
                    .put("date", day.date.toString())
                    .put("high", day.highCelsius)
                    .put("low", day.lowCelsius)
                    .put("code", day.weatherCode)
                    .put("precipitation", day.precipitationChance ?: JSONObject.NULL))
            }
        }
        val json = JSONObject()
            .put("displayCity", forecast.city)
            .put("country", forecast.country)
            .put("current", forecast.currentCelsius)
            .put("currentCode", forecast.currentWeatherCode)
            .put("days", days)
        context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE).edit()
            .putString(CACHE_CITY, city.trim().lowercase(Locale.ROOT))
            .putLong(CACHE_FETCHED_AT, System.currentTimeMillis())
            .putString(CACHE_FORECAST, json.toString())
            .apply()
    }

    suspend fun forecast(city: String): WeatherForecast = withContext(Dispatchers.IO) {
        val normalizedCity = city.trim()
        require(normalizedCity.length >= 2) { "Unesi naziv grada." }

        val encodedCity = URLEncoder.encode(normalizedCity, "UTF-8")
        val locationResponse = getJson(
            "https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&language=bs&format=json"
        )
        val location = locationResponse.optJSONArray("results")?.optJSONObject(0)
            ?: error("Grad nije pronađen. Provjeri naziv i pokušaj ponovo.")
        val latitude = location.getDouble("latitude")
        val longitude = location.getDouble("longitude")
        val displayName = location.getString("name")
        val country = location.optString("country")

        val forecastResponse = getJson(
            "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$latitude&longitude=$longitude" +
                "&current=temperature_2m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,weather_code,precipitation_probability_max" +
                "&forecast_days=3&timezone=auto"
        )
        val current = forecastResponse.getJSONObject("current")
        val daily = forecastResponse.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        val highs = daily.getJSONArray("temperature_2m_max")
        val lows = daily.getJSONArray("temperature_2m_min")
        val codes = daily.getJSONArray("weather_code")
        val precipitation = daily.optJSONArray("precipitation_probability_max")
        val days = (0 until minOf(3, dates.length())).map { index ->
            WeatherDay(
                date = LocalDate.parse(dates.getString(index)),
                highCelsius = highs.getDouble(index).toInt(),
                lowCelsius = lows.getDouble(index).toInt(),
                weatherCode = codes.getInt(index),
                precipitationChance = precipitation?.optInt(index)?.takeIf { it >= 0 }
            )
        }
        require(days.isNotEmpty()) { "Prognoza trenutno nije dostupna." }

        WeatherForecast(
            city = displayName,
            country = country,
            currentCelsius = current.getDouble("temperature_2m").toInt(),
            currentWeatherCode = current.getInt("weather_code"),
            days = days
        )
    }

    private fun getJson(address: String): JSONObject {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (connection.responseCode !in 200..299) error("Weather request failed (${connection.responseCode}).")
            connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
        } finally {
            connection.disconnect()
        }
    }
}

internal fun weatherDescription(code: Int): String = when (code) {
    0 -> "Vedro"
    1 -> "Uglavnom vedro"
    2 -> "Djelimično oblačno"
    3 -> "Oblačno"
    45, 48 -> "Magla"
    51, 53, 55 -> "Slaba rosulja"
    56, 57 -> "Rosulja koja se ledi"
    61, 63, 65 -> "Kiša"
    66, 67 -> "Kiša koja se ledi"
    71, 73, 75, 77 -> "Snijeg"
    80, 81, 82 -> "Pljuskovi"
    85, 86 -> "Snježni pljuskovi"
    95 -> "Grmljavina"
    96, 99 -> "Grmljavina i grad"
    else -> "Promjenjivo"
}

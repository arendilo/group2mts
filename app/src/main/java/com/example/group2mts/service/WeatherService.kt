package com.example.group2mts.service

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

data class LiveWeather(
    val tempC: Double,
    val humidityPct: Int,
    val condition: String
)

object WeatherService {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = HttpClient(OkHttp) {
        install(HttpTimeout) {
            requestTimeoutMillis = 5_000
            connectTimeoutMillis = 5_000
        }
    }

    // Humidity is sampled at this local hour (early afternoon = typical heat peak)
    private const val HUMIDITY_HOUR = 14

    @Serializable
    private data class Response(
        val daily: Daily? = null,
        val hourly: Hourly? = null
    )

    @Serializable
    private data class Daily(
        @SerialName("temperature_2m_max") val tempMax: List<Double?> = emptyList(),
        @SerialName("weather_code") val weatherCode: List<Int?> = emptyList()
    )

    @Serializable
    private data class Hourly(
        @SerialName("relative_humidity_2m") val humidity: List<Double?> = emptyList()
    )


    suspend fun fetchTodayForecast(
        latitude: Double = -6.2886,
        longitude: Double = 106.7179
    ): LiveWeather? {
        return try {
            val url =
                "https://api.open-meteo.com/v1/forecast" +
                        "?latitude=$latitude&longitude=$longitude" +
                        "&daily=temperature_2m_max,weather_code" +
                        "&hourly=relative_humidity_2m" +
                        "&timezone=auto&forecast_days=1"

            val parsed = json.decodeFromString<Response>(client.get(url).bodyAsText())

            val temp = parsed.daily?.tempMax?.firstOrNull() ?: return null
            val code = parsed.daily.weatherCode.firstOrNull() ?: 0
            val hourly = parsed.hourly?.humidity.orEmpty()
            val humidity = hourly.getOrNull(HUMIDITY_HOUR)
                ?: hourly.lastOrNull { it != null }
                ?: return null

            LiveWeather(
                tempC = Math.round(temp * 10) / 10.0,
                humidityPct = humidity.roundToInt(),
                condition = mapWmoCode(code)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun mapWmoCode(code: Int): String = when (code) {
        0 -> "Sunny"
        1, 2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        in 51..57 -> "Drizzle"
        in 61..67, in 80..82 -> "Rainy"
        in 71..77, 85, 86 -> "Snowy"
        in 95..99 -> "Thunderstorm"
        else -> "Cloudy"
    }
}
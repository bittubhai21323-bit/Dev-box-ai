package com.example.devboxai.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class WeatherRepository {
    private val client: OkHttpClient get() = sharedClient

    companion object {
        private val sharedClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    suspend fun current(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        // Bug fix: galat lat/lon par API error JSON deta tha aur getJSONObject
        // exception se ajeeb message banta tha — pehle hi validate karo.
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) {
            return@withContext "Weather error: galat location ($lat, $lon)"
        }
        try {
            val req = Request.Builder()
                .url("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code")
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) return@withContext "Weather error ${res.code}"
                val c = JSONObject(body).optJSONObject("current")
                    ?: return@withContext "Weather error: data nahi mila"
                val temp = c.optDouble("temperature_2m", Double.NaN)
                val code = c.optInt("weather_code", -1)
                if (temp.isNaN()) "Weather error: data nahi mila"
                else "Temp: $temp°C\nCode: $code"
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { "Weather error: ${e.message}" }
    }
}

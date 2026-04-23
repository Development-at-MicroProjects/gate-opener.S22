package com.microprojects.gateopener

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches a JSON config document from the configured [SettingsRepository.networkConfigUrl]
 * and applies it via [ConfigApplier]. Supports optional HTTP Basic authentication.
 */
class NetworkConfigLoader(private val settings: SettingsRepository) {

    data class Result(val success: Boolean, val message: String)

    suspend fun fetchAndApply(): Result = withContext(Dispatchers.IO) {
        val url = settings.networkConfigUrl
        if (url.isBlank()) return@withContext Result(false, "no network URL configured")
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
                useCaches = false
                val user = settings.networkConfigUser
                val pass = settings.networkConfigPassword
                if (user.isNotBlank()) {
                    val token = Base64.encodeToString("$user:$pass".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    setRequestProperty("Authorization", "Basic $token")
                }
            }
            val code = conn.responseCode
            if (code !in 200..299) return@withContext Result(false, "HTTP $code")
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            val json = JSONObject(body)
            ConfigApplier.apply(json, settings)
            Result(true, "network config applied")
        } catch (t: Throwable) {
            Result(false, "${t.javaClass.simpleName}: ${t.message}")
        } finally {
            conn?.disconnect()
        }
    }
}

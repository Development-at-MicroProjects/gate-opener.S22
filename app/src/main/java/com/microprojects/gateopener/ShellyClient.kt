package com.microprojects.gateopener

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * HTTP client for Shelly relays (Gen2 RPC by default, Gen1 `/relay/0?turn=` fallback).
 * All calls are suspend functions that execute on [Dispatchers.IO].
 */
class ShellyClient(private val settings: SettingsRepository) {

    data class Result(val success: Boolean, val error: String? = null)

    suspend fun ping(): Result = withContext(Dispatchers.IO) {
        val url = buildUrl("/shelly")
        httpRequest("GET", url, null, timeoutMs = 3_000)
    }

    /**
     * Trigger sequence: ON → 500ms → verify → OFF, each step with up to 3 retries.
     */
    suspend fun triggerSequence(): Result = withContext(Dispatchers.IO) {
        val on = sendWithRetries(isOn = true)
        if (!on.success) return@withContext on
        delay(500)
        val verify = verifyOn()
        // send OFF regardless of verify result, to leave relay in a known state for momentary gates
        val off = sendWithRetries(isOn = false)
        when {
            !verify.success -> Result(false, "verify failed: ${verify.error}")
            !off.success -> Result(false, "off failed: ${off.error}")
            else -> Result(true)
        }
    }

    private suspend fun sendWithRetries(isOn: Boolean): Result {
        var lastError: String? = null
        for (attempt in 1..3) {
            val r = sendSingle(isOn)
            if (r.success) return r
            lastError = r.error
            delay(500L * attempt)
        }
        return Result(false, "after 3 attempts: $lastError")
    }

    private suspend fun sendSingle(isOn: Boolean): Result = withContext(Dispatchers.IO) {
        val endpoint = settings.shellyEndpoint
        // Gen1 fallback: /relay/0 uses GET with ?turn=on|off
        if (endpoint.trimStart('/').startsWith("relay")) {
            val url = buildUrl("$endpoint?turn=${if (isOn) "on" else "off"}")
            httpRequest("GET", url, null, timeoutMs = 5_000)
        } else {
            val method = settings.shellyMethod.uppercase()
            val payload = if (isOn) settings.shellyPayload
            else settings.shellyPayload.replace("true", "false")
            val url = buildUrl(endpoint)
            httpRequest(method, url, payload, timeoutMs = 5_000)
        }
    }

    private suspend fun verifyOn(): Result = withContext(Dispatchers.IO) {
        val url = buildUrl("/rpc/Switch.GetStatus?id=0")
        val body = StringBuilder()
        val basic = httpRequest("GET", url, null, timeoutMs = 3_000, responseSink = body)
        if (!basic.success) return@withContext basic
        try {
            val json = JSONObject(body.toString())
            if (json.optBoolean("output", false)) Result(true)
            else Result(false, "output=false")
        } catch (t: Throwable) {
            Result(false, "parse: ${t.message}")
        }
    }

    private fun buildUrl(path: String): String {
        val base = settings.shellyUrl.trimEnd('/')
        val p = if (path.startsWith("/") || path.startsWith("http")) path else "/$path"
        return if (p.startsWith("http")) p else "$base$p"
    }

    private fun httpRequest(
        method: String,
        url: String,
        body: String?,
        timeoutMs: Int,
        responseSink: StringBuilder? = null
    ): Result {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            if (code in 200..299) {
                if (responseSink != null) {
                    BufferedReader(InputStreamReader(conn.inputStream)).use { r ->
                        r.lineSequence().forEach { responseSink.append(it) }
                    }
                }
                Result(true)
            } else {
                Result(false, "HTTP $code")
            }
        } catch (t: Throwable) {
            Result(false, "${t.javaClass.simpleName}: ${t.message}")
        } finally {
            conn?.disconnect()
        }
    }
}

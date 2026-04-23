package com.microprojects.gateopener

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * SharedPreferences-backed ring buffer (last 50 entries), Belgian locale formatting.
 * Broadcasts [ACTION_LOG_UPDATED] on every write so the UI can refresh.
 */
object ActivityLogger {

    const val ACTION_LOG_UPDATED = "com.microprojects.gateopener.LOG_UPDATED"

    private const val PREFS = "gate_opener_log"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 50
    private const val SEP = "\u0001"

    private val belgianFormat =
        SimpleDateFormat("dd-MM HH:mm:ss", Locale("nl", "BE"))

    @Synchronized
    fun append(context: Context, line: String) {
        val stamp = belgianFormat.format(Date())
        val entry = "$stamp - $line"
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_ENTRIES, "")?.takeIf { it.isNotEmpty() }
            ?.split(SEP) ?: emptyList()
        val updated = (listOf(entry) + existing).take(MAX_ENTRIES)
        prefs.edit().putString(KEY_ENTRIES, updated.joinToString(SEP)).apply()
        val app = context.applicationContext
        val intent = Intent(ACTION_LOG_UPDATED).setPackage(app.packageName)
        app.sendBroadcast(intent)
    }

    fun entries(context: Context): List<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ENTRIES, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split(SEP)
    }

    fun logSuccess(context: Context, number: String) {
        append(context, "$number - WHITELISTED - SUCCESS")
    }

    fun logFailure(context: Context, number: String, error: String) {
        val diag = wifiDiagnostics(context)
        append(context, "$number - WHITELISTED - FAILURE | $error | $diag")
    }

    fun logUnknownRejected(context: Context, number: String) {
        val display = if (number.isBlank()) "<hidden>" else number
        append(context, "$display - UNKNOWN - REJECTED")
    }

    fun logInfo(context: Context, message: String) {
        append(context, message)
    }

    @Suppress("DEPRECATION")
    private fun wifiDiagnostics(context: Context): String {
        return try {
            val wm = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager
            val info = wm.connectionInfo
            val ssid = info?.ssid?.trim('"') ?: "?"
            val rssi = info?.rssi ?: 0
            val speed = info?.linkSpeed ?: 0
            "WiFi: $ssid, RSSI: ${rssi}dBm, Speed: ${speed}Mbps"
        } catch (t: Throwable) {
            "WiFi: unavailable (${t.message})"
        }
    }
}

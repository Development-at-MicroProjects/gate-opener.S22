package com.microprojects.gateopener

import android.content.Context
import android.content.SharedPreferences

/**
 * Simple SharedPreferences-backed settings store with defaults specified in the project prompt.
 */
class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var shellyUrl: String
        get() = prefs.getString(KEY_SHELLY_URL, DEFAULT_SHELLY_URL) ?: DEFAULT_SHELLY_URL
        set(value) = prefs.edit().putString(KEY_SHELLY_URL, value).apply()

    var shellyEndpoint: String
        get() = prefs.getString(KEY_SHELLY_ENDPOINT, DEFAULT_SHELLY_ENDPOINT) ?: DEFAULT_SHELLY_ENDPOINT
        set(value) = prefs.edit().putString(KEY_SHELLY_ENDPOINT, value).apply()

    var shellyMethod: String
        get() = prefs.getString(KEY_SHELLY_METHOD, DEFAULT_SHELLY_METHOD) ?: DEFAULT_SHELLY_METHOD
        set(value) = prefs.edit().putString(KEY_SHELLY_METHOD, value).apply()

    var shellyPayload: String
        get() = prefs.getString(KEY_SHELLY_PAYLOAD, DEFAULT_SHELLY_PAYLOAD) ?: DEFAULT_SHELLY_PAYLOAD
        set(value) = prefs.edit().putString(KEY_SHELLY_PAYLOAD, value).apply()

    var whitelist: List<String>
        get() = prefs.getString(KEY_WHITELIST, DEFAULT_WHITELIST.joinToString("\n"))
            ?.lines()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: DEFAULT_WHITELIST
        set(value) = prefs.edit()
            .putString(KEY_WHITELIST, value.joinToString("\n"))
            .apply()

    var networkConfigUrl: String
        get() = prefs.getString(KEY_NET_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_NET_URL, value).apply()

    var networkConfigUser: String
        get() = prefs.getString(KEY_NET_USER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_NET_USER, value).apply()

    var networkConfigPassword: String
        get() = prefs.getString(KEY_NET_PASS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_NET_PASS, value).apply()

    var reloadIntervalMinutes: Int
        get() = prefs.getInt(KEY_RELOAD_INTERVAL, 5)
        set(value) = prefs.edit().putInt(KEY_RELOAD_INTERVAL, value).apply()

    companion object {
        private const val PREFS_NAME = "gate_opener_prefs"

        private const val KEY_SHELLY_URL = "shelly_url"
        private const val KEY_SHELLY_ENDPOINT = "shelly_endpoint"
        private const val KEY_SHELLY_METHOD = "shelly_method"
        private const val KEY_SHELLY_PAYLOAD = "shelly_payload"
        private const val KEY_WHITELIST = "whitelist"
        private const val KEY_NET_URL = "net_url"
        private const val KEY_NET_USER = "net_user"
        private const val KEY_NET_PASS = "net_pass"
        private const val KEY_RELOAD_INTERVAL = "reload_interval_minutes"

        const val DEFAULT_SHELLY_URL = "http://192.168.68.80"
        const val DEFAULT_SHELLY_ENDPOINT = "/rpc/Switch.Set"
        const val DEFAULT_SHELLY_METHOD = "POST"
        const val DEFAULT_SHELLY_PAYLOAD = "{\"id\":0,\"on\":true}"

        val DEFAULT_WHITELIST = listOf(
            "+32477707305",
            "+32480891081",
            "+32477783774",
            "+32468498861"
        )
    }
}

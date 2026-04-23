package com.microprojects.gateopener

import android.content.Context
import android.os.Build
import android.os.FileObserver
import org.json.JSONObject
import java.io.File

/**
 * Watches `<app external files>/GateOpener/config.json`. On changes, reloads settings.
 * Creates a sample config file on first run if missing.
 */
class LocalConfigLoader(
    private val context: Context,
    private val settings: SettingsRepository,
    private val onReloaded: (String) -> Unit
) {

    private var observer: FileObserver? = null

    fun start() {
        val dir = File(context.getExternalFilesDir(null), "GateOpener")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "config.json")
        if (!file.exists()) writeSample(file)

        val events = FileObserver.MODIFY or FileObserver.CLOSE_WRITE or
            FileObserver.MOVED_TO or FileObserver.CREATE
        observer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            object : FileObserver(file, events) {
                override fun onEvent(event: Int, path: String?) {
                    reload(file)
                }
            }
        } else {
            @Suppress("DEPRECATION")
            object : FileObserver(file.absolutePath, events) {
                override fun onEvent(event: Int, path: String?) {
                    reload(file)
                }
            }
        }
        observer?.startWatching()
    }

    fun stop() {
        observer?.stopWatching()
        observer = null
    }

    fun reloadNow() {
        val file = File(File(context.getExternalFilesDir(null), "GateOpener"), "config.json")
        if (file.exists()) reload(file) else onReloaded("local config missing")
    }

    private fun reload(file: File) {
        try {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            ConfigApplier.apply(json, settings)
            onReloaded("local config reloaded")
        } catch (t: Throwable) {
            onReloaded("local config error: ${t.message}")
        }
    }

    private fun writeSample(file: File) {
        val sample = """
            {
              "shelly_url": "${SettingsRepository.DEFAULT_SHELLY_URL}",
              "shelly_method": "${SettingsRepository.DEFAULT_SHELLY_METHOD}",
              "shelly_endpoint": "${SettingsRepository.DEFAULT_SHELLY_ENDPOINT}",
              "shelly_payload": ${JSONObject.quote(SettingsRepository.DEFAULT_SHELLY_PAYLOAD)},
              "whitelist": ${SettingsRepository.DEFAULT_WHITELIST.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }},
              "reload_interval_minutes": 5
            }
        """.trimIndent()
        file.writeText(sample, Charsets.UTF_8)
    }
}

/**
 * Applies a JSON config to [SettingsRepository]. Shared by local and network loaders.
 */
object ConfigApplier {
    fun apply(json: JSONObject, settings: SettingsRepository) {
        json.optString("shelly_url").takeIf { it.isNotBlank() }?.let { settings.shellyUrl = it }
        json.optString("shelly_method").takeIf { it.isNotBlank() }?.let { settings.shellyMethod = it }
        json.optString("shelly_endpoint").takeIf { it.isNotBlank() }?.let { settings.shellyEndpoint = it }
        json.optString("shelly_payload").takeIf { it.isNotBlank() }?.let { settings.shellyPayload = it }
        json.optJSONArray("whitelist")?.let { arr ->
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) list.add(arr.getString(i))
            settings.whitelist = list
        }
        val interval = json.optInt("reload_interval_minutes", -1)
        if (interval > 0) settings.reloadIntervalMinutes = interval
    }
}

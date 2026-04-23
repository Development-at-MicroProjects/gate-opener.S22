package com.microprojects.gateopener

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Persistent foreground service:
 *   - Holds a PARTIAL_WAKE_LOCK + high-performance WifiLock.
 *   - Heartbeat: pings Shelly every 5 minutes, logs failures and recoveries.
 *   - Network-config fetch loop when a network URL is configured.
 *   - Accepts [ACTION_TRIGGER] requests from the CallScreeningService to fire the gate.
 */
class GateOpenerService : LifecycleService() {

    private lateinit var settings: SettingsRepository
    private lateinit var shelly: ShellyClient
    private lateinit var networkConfig: NetworkConfigLoader
    private var localConfig: LocalConfigLoader? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private var heartbeatJob: Job? = null
    private var networkConfigJob: Job? = null

    private var shellyReachable: Boolean = true

    override fun onCreate() {
        super.onCreate()
        settings = SettingsRepository(applicationContext)
        shelly = ShellyClient(settings)
        networkConfig = NetworkConfigLoader(settings)

        createNotificationChannel()
        startForegroundWithNotification()
        acquireLocks()

        localConfig = LocalConfigLoader(applicationContext, settings) { msg ->
            ActivityLogger.logInfo(applicationContext, msg)
        }.also { it.start() }

        startHeartbeat()
        startNetworkConfigLoop()

        ActivityLogger.logInfo(applicationContext, "service started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_TRIGGER -> {
                val number = intent.getStringExtra(EXTRA_NUMBER) ?: "?"
                triggerGate(number)
            }
            ACTION_TEST -> triggerGate("TEST")
            ACTION_RELOAD_LOCAL -> localConfig?.reloadNow()
            ACTION_RELOAD_NETWORK -> reloadNetworkNow()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        heartbeatJob?.cancel()
        networkConfigJob?.cancel()
        localConfig?.stop()
        releaseLocks()
        ActivityLogger.logInfo(applicationContext, "service stopped")
        super.onDestroy()
    }

    private fun triggerGate(number: String) {
        lifecycleScope.launch {
            val r = shelly.triggerSequence()
            if (r.success) ActivityLogger.logSuccess(applicationContext, number)
            else ActivityLogger.logFailure(applicationContext, number, r.error ?: "unknown")
        }
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = lifecycleScope.launch {
            while (true) {
                val r = shelly.ping()
                if (!r.success) {
                    if (shellyReachable) {
                        ActivityLogger.logInfo(
                            applicationContext,
                            "heartbeat FAILED (${r.error})"
                        )
                    }
                    shellyReachable = false
                } else {
                    if (!shellyReachable) {
                        ActivityLogger.logInfo(applicationContext, "heartbeat RECOVERED")
                    }
                    shellyReachable = true
                }
                delay(5 * 60_000L)
            }
        }
    }

    private fun startNetworkConfigLoop() {
        networkConfigJob?.cancel()
        networkConfigJob = lifecycleScope.launch {
            while (true) {
                if (settings.networkConfigUrl.isNotBlank()) {
                    val r = networkConfig.fetchAndApply()
                    if (!r.success) ActivityLogger.logInfo(
                        applicationContext,
                        "network config: ${r.message}"
                    )
                }
                val minutes = settings.reloadIntervalMinutes.coerceAtLeast(1)
                delay(minutes * 60_000L)
            }
        }
    }

    private fun reloadNetworkNow() {
        lifecycleScope.launch {
            val r = networkConfig.fetchAndApply()
            ActivityLogger.logInfo(applicationContext, "manual network reload: ${r.message}")
        }
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Gate Opener Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent notification while the gate opener is active."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun startForegroundWithNotification() {
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            this, 0, open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_gate)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.service_running))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID, notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
            )
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "GateOpener:wake"
        ).apply {
            setReferenceCounted(false)
            acquire()
        }
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiLock = wm.createWifiLock(
            WifiManager.WIFI_MODE_FULL_HIGH_PERF,
            "GateOpener:wifi"
        ).apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseLocks() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Throwable) {}
        try { if (wifiLock?.isHeld == true) wifiLock?.release() } catch (_: Throwable) {}
        wakeLock = null
        wifiLock = null
    }

    companion object {
        const val ACTION_TRIGGER = "com.microprojects.gateopener.action.TRIGGER"
        const val ACTION_TEST = "com.microprojects.gateopener.action.TEST"
        const val ACTION_RELOAD_LOCAL = "com.microprojects.gateopener.action.RELOAD_LOCAL"
        const val ACTION_RELOAD_NETWORK = "com.microprojects.gateopener.action.RELOAD_NETWORK"
        const val EXTRA_NUMBER = "extra_number"

        private const val CHANNEL_ID = "gate_opener_channel"
        private const val NOTIF_ID = 1001
    }
}

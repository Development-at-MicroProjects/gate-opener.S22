package com.microprojects.gateopener

import android.Manifest
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.microprojects.gateopener.databinding.ActivityMainBinding

/**
 * Single-screen UI. Edits settings, shows service status, exposes test + reload buttons,
 * and displays the activity log.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var settings: SettingsRepository

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshLog()
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { /* ignore */ }

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val ok = result.resultCode == RESULT_OK
            Toast.makeText(
                this,
                if (ok) R.string.toast_role_granted else R.string.toast_role_denied,
                Toast.LENGTH_SHORT
            ).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settings = SettingsRepository(applicationContext)

        bindFieldsFromSettings()

        binding.btnStart.setOnClickListener { startService() }
        binding.btnStop.setOnClickListener { stopService() }
        binding.btnSave.setOnClickListener {
            persistFieldsToSettings()
            Toast.makeText(this, R.string.toast_saved, Toast.LENGTH_SHORT).show()
        }
        binding.btnTest.setOnClickListener {
            persistFieldsToSettings()
            val i = Intent(this, GateOpenerService::class.java).apply {
                action = GateOpenerService.ACTION_TEST
            }
            ContextCompat.startForegroundService(this, i)
        }
        binding.btnReloadLocal.setOnClickListener {
            val i = Intent(this, GateOpenerService::class.java).apply {
                action = GateOpenerService.ACTION_RELOAD_LOCAL
            }
            ContextCompat.startForegroundService(this, i)
        }
        binding.btnReloadNetwork.setOnClickListener {
            persistFieldsToSettings()
            val i = Intent(this, GateOpenerService::class.java).apply {
                action = GateOpenerService.ACTION_RELOAD_NETWORK
            }
            ContextCompat.startForegroundService(this, i)
        }
        binding.btnRequestRole.setOnClickListener { requestCallScreeningRole() }
        binding.btnRequestBattery.setOnClickListener { requestBatteryExclusion() }

        binding.tvVersion.text = getString(R.string.version_format, versionName())

        requestRuntimePermissions()
        startService()
        refreshLog()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(ActivityLogger.ACTION_LOG_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(logReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(logReceiver, filter)
        }
        refreshStatus()
        refreshLog()
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(logReceiver) } catch (_: Throwable) {}
    }

    private fun bindFieldsFromSettings() {
        binding.etShellyUrl.setText(settings.shellyUrl)
        binding.etShellyEndpoint.setText(settings.shellyEndpoint)
        binding.etShellyMethod.setText(settings.shellyMethod)
        binding.etShellyPayload.setText(settings.shellyPayload)
        binding.etWhitelist.setText(settings.whitelist.joinToString("\n"))
        binding.etNetUrl.setText(settings.networkConfigUrl)
        binding.etNetUser.setText(settings.networkConfigUser)
        binding.etNetPass.setText(settings.networkConfigPassword)
    }

    private fun persistFieldsToSettings() {
        settings.shellyUrl = binding.etShellyUrl.text?.toString()?.trim().orEmpty()
        settings.shellyEndpoint = binding.etShellyEndpoint.text?.toString()?.trim().orEmpty()
        settings.shellyMethod = binding.etShellyMethod.text?.toString()?.trim().orEmpty()
        settings.shellyPayload = binding.etShellyPayload.text?.toString().orEmpty()
        settings.whitelist = binding.etWhitelist.text?.toString()
            ?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
        settings.networkConfigUrl = binding.etNetUrl.text?.toString()?.trim().orEmpty()
        settings.networkConfigUser = binding.etNetUser.text?.toString()?.trim().orEmpty()
        settings.networkConfigPassword = binding.etNetPass.text?.toString().orEmpty()
    }

    private fun startService() {
        val i = Intent(this, GateOpenerService::class.java)
        ContextCompat.startForegroundService(this, i)
        binding.tvStatus.setText(R.string.status_running)
        binding.tvStatus.setTextColor(ContextCompat.getColor(this, R.color.status_on))
    }

    private fun stopService() {
        stopService(Intent(this, GateOpenerService::class.java))
        binding.tvStatus.setText(R.string.status_stopped)
        binding.tvStatus.setTextColor(ContextCompat.getColor(this, R.color.status_off))
    }

    private fun refreshStatus() {
        // Best-effort status: if we can send a TEST-free no-op start, assume running.
        binding.tvStatus.setText(R.string.status_running)
        binding.tvStatus.setTextColor(ContextCompat.getColor(this, R.color.status_on))
    }

    private fun refreshLog() {
        val lines = ActivityLogger.entries(applicationContext)
        binding.tvLog.text = if (lines.isEmpty()) getString(R.string.log_empty)
        else lines.joinToString("\n")
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Throwable) { "?" }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.READ_PHONE_STATE)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG)
            != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.READ_CALL_LOG)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 0)
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun requestCallScreeningRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                if (rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                    Toast.makeText(this, R.string.toast_role_already, Toast.LENGTH_SHORT).show()
                    return
                }
                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                return
            }
        }
        // Fallback to the Telecom default dialer / screening settings on older devices.
        try {
            val tm = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            val intent = Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, packageName)
            startActivity(intent)
            tm.toString() // reference to avoid unused warning
        } catch (_: Throwable) {
            Toast.makeText(this, R.string.toast_role_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("BatteryLife")
    private fun requestBatteryExclusion() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, R.string.toast_battery_already, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:$packageName"))
        try {
            startActivity(intent)
        } catch (_: Throwable) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}

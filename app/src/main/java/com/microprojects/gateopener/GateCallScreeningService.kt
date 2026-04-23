package com.microprojects.gateopener

import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.core.content.ContextCompat
import android.content.Intent

/**
 * Core call screening logic. Reject whitelisted callers silently and fire the Shelly relay.
 * Reject hidden/unknown numbers. Allow everything else to ring through normally.
 */
class GateCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        // Only screen incoming calls.
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val number = callDetails.handle?.schemeSpecificPart
        val settings = SettingsRepository(applicationContext)

        if (number.isNullOrBlank()) {
            // Hidden / private number → reject.
            respondToCall(
                callDetails,
                CallResponse.Builder()
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    .setSkipCallLog(false)
                    .setSkipNotification(false)
                    .build()
            )
            ActivityLogger.logUnknownRejected(applicationContext, "")
            return
        }

        if (WhitelistManager.isWhitelisted(number, settings.whitelist)) {
            // Whitelisted → reject silently and open the gate.
            respondToCall(
                callDetails,
                CallResponse.Builder()
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    .setSkipCallLog(true)
                    .setSkipNotification(true)
                    .build()
            )
            val trigger = Intent(applicationContext, GateOpenerService::class.java).apply {
                action = GateOpenerService.ACTION_TRIGGER
                putExtra(GateOpenerService.EXTRA_NUMBER, number)
            }
            ContextCompat.startForegroundService(applicationContext, trigger)
        } else {
            // Not whitelisted → let it ring through.
            respondToCall(callDetails, CallResponse.Builder().build())
        }
    }
}

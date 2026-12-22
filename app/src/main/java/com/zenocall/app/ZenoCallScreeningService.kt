package com.zenocall.app

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils

class ZenoCallScreeningService : CallScreeningService() {

    override fun onCreate() {
        super.onCreate()
        if (!ContactsIndexManager.hasIndexFile(applicationContext)) {
            Thread { ContactsIndexManager.rebuildIndexSync(applicationContext) }.start()
        }
    }

    override fun onScreenCall(callDetails: Call.Details) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            allowCall(callDetails)
            return
        }

        if (isEmergencyCall(callDetails)) {
            allowCall(callDetails)
            return
        }

        if (!ProtectionStateManager.isShieldActive(applicationContext)) {
            allowCall(callDetails)
            return
        }

        if (callDetails.handlePresentation != TelecomManager.PRESENTATION_ALLOWED ||
            callDetails.handle == null
        ) {
            rejectCallSilently(callDetails)
            return
        }

        val rawNumber = extractCleanUriNumber(callDetails)
        if (rawNumber.isEmpty()) {
            rejectCallSilently(callDetails)
            return
        }

        if (ContactsIndexManager.isNumberInContacts(applicationContext, rawNumber)) {
            allowCall(callDetails)
        } else {
            rejectCallSilently(callDetails)
        }
    }

    private fun extractCleanUriNumber(callDetails: Call.Details): String {
        val ssp = callDetails.handle?.schemeSpecificPart ?: return ""
        var clean = ssp.trim()
        val atIdx = clean.indexOf('@')
        if (atIdx >= 0) clean = clean.substring(0, atIdx)
        val semiIdx = clean.indexOf(';')
        if (semiIdx >= 0) clean = clean.substring(0, semiIdx)
        return clean.trim()
    }

    private fun isEmergencyCall(callDetails: Call.Details): Boolean {
        if (callDetails.hasProperty(Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE)) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.hasProperty(Call.Details.PROPERTY_NETWORK_IDENTIFIED_EMERGENCY_CALL)
        ) {
            return true
        }
        val raw = extractCleanUriNumber(callDetails)
        if (raw.isEmpty()) return false
        return try {
            PhoneNumberUtils.isEmergencyNumber(raw)
        } catch (_: Exception) {
            false
        }
    }

    private fun allowCall(callDetails: Call.Details) {
        val response = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
        respondToCall(callDetails, response)
    }

    private fun rejectCallSilently(callDetails: Call.Details) {
        val response = CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSilenceCall(true)
            .setSkipCallLog(false)
            .setSkipNotification(true)
            .build()
        respondToCall(callDetails, response)
    }
}

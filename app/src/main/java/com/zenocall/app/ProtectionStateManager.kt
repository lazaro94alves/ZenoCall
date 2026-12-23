package com.zenocall.app

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object ProtectionStateManager {
    private const val PREF_NAME = "zenocall_shield_state"
    private const val KEY_EXPIRY_UTC = "expiry_utc"
    private const val KEY_PLAN_HOURS = "plan_hours"
    private const val KEY_SIGNATURE = "state_sig"
    private const val KEY_AD_STEP = "ad_step_count"
    private const val KEY_AD_TARGET = "ad_target_count"
    private const val KEY_AD_SEQ_START = "ad_seq_start_utc"
    private const val SECRET_SALT = "ZenoCall_Global_Shield_2026_v1"

    @Volatile
    var isAdCurrentlyShowing: Boolean = false

    fun activateProtection(context: Context, hours: Int) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val expiry = now + (hours * 3_600_000L)
        val sig = computeSignature(appCtx, expiry, hours)
        appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_EXPIRY_UTC, expiry)
            .putInt(KEY_PLAN_HOURS, hours)
            .putString(KEY_SIGNATURE, sig)
            .putInt(KEY_AD_STEP, 0)
            .putInt(KEY_AD_TARGET, 0)
            .putLong(KEY_AD_SEQ_START, 0L)
            .commit()
        AlarmAndBootReceivers.cancelNotification(appCtx)
        AlarmAndBootReceivers.scheduleExpirationAlarm(appCtx, expiry)
    }

    fun disableProtection(context: Context) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putLong(KEY_EXPIRY_UTC, 0L)
            .putInt(KEY_PLAN_HOURS, 0)
            .putString(KEY_SIGNATURE, "")
            .putInt(KEY_AD_STEP, 0)
            .putInt(KEY_AD_TARGET, 0)
            .putLong(KEY_AD_SEQ_START, 0L)
            .commit()
        AlarmAndBootReceivers.cancelExpirationAlarm(appCtx)
        AlarmAndBootReceivers.cancelNotification(appCtx)
    }

    fun getRemainingMillis(context: Context): Long {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val expiry = prefs.getLong(KEY_EXPIRY_UTC, 0L)
        val hours = prefs.getInt(KEY_PLAN_HOURS, 0)
        val sig = prefs.getString(KEY_SIGNATURE, "") ?: ""
        if (expiry <= 0L || hours <= 0 || sig.isEmpty()) return 0L

        val expectedSig = computeSignature(appCtx, expiry, hours)
        val now = System.currentTimeMillis()
        val maxPossible = now + (hours * 3_600_000L) + 60_000L
        if (sig != expectedSig || expiry > maxPossible) {
            disableProtection(appCtx)
            return 0L
        }
        val remaining = expiry - now
        return if (remaining > 0L) remaining else 0L
    }

    fun isShieldActive(context: Context): Boolean {
        return isAdCurrentlyShowing || getRemainingMillis(context) > 0L
    }

    fun getExpiryUtc(context: Context): Long {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return if (getRemainingMillis(context) > 0L) prefs.getLong(KEY_EXPIRY_UTC, 0L) else 0L
    }

    fun saveAdSequenceStep(context: Context, completedCount: Int, targetCount: Int) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val start = prefs.getLong(KEY_AD_SEQ_START, 0L).let { if (it <= 0L) now else it }
        prefs.edit()
            .putInt(KEY_AD_STEP, completedCount)
            .putInt(KEY_AD_TARGET, targetCount)
            .putLong(KEY_AD_SEQ_START, start)
            .commit()
    }

    fun getValidAdSequence(context: Context): Pair<Int, Int> {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val step = prefs.getInt(KEY_AD_STEP, 0)
        val target = prefs.getInt(KEY_AD_TARGET, 0)
        val start = prefs.getLong(KEY_AD_SEQ_START, 0L)
        if (step <= 0 || target <= 0 || start <= 0L) return Pair(0, 0)
        if (System.currentTimeMillis() - start > 15 * 60_000L) {
            clearAdSequence(context)
            return Pair(0, 0)
        }
        return Pair(step, target)
    }

    fun clearAdSequence(context: Context) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_AD_STEP, 0)
            .putInt(KEY_AD_TARGET, 0)
            .putLong(KEY_AD_SEQ_START, 0L)
            .commit()
    }

    @SuppressLint("HardwareIds")
    private fun computeSignature(context: Context, expiry: Long, hours: Int): String {
        return try {
            val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "zeno"
            val payload = "$expiry:$hours:$androidId"
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(SECRET_SALT.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            mac.doFinal(payload.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }
}

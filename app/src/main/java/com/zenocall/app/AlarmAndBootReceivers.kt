package com.zenocall.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

object AlarmAndBootReceivers {
    private const val CHANNEL_ID = "zenocall_silent_expiration_v2"
    private const val NOTIF_ID = 2026
    private const val ALARM_REQ_CODE = 7224
    const val EXTRA_OPEN_RENEW = "open_renew_page"

    fun scheduleExpirationAlarm(context: Context, triggerAtUtc: Long) {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = getAlarmPendingIntent(appCtx)
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtUtc, pi)
        } catch (_: Exception) {
        }
    }

    fun cancelExpirationAlarm(context: Context) {
        val appCtx = context.applicationContext
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        try {
            am.cancel(getAlarmPendingIntent(appCtx))
        } catch (_: Exception) {
        }
    }

    fun cancelNotification(context: Context) {
        val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(NOTIF_ID)
    }

    fun showExpirationNotification(context: Context) {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "ZenoCall Status",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }
        nm.createNotificationChannel(channel)

        val lang = StringsProvider.getLanguage(appCtx)
        val openIntent = Intent(appCtx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_RENEW, true)
        }
        val contentPi = PendingIntent.getActivity(
            appCtx, 1, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val logoBitmap = BitmapFactory.decodeResource(appCtx.resources, R.mipmap.ic_launcher)

        val notif = NotificationCompat.Builder(appCtx, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setLargeIcon(logoBitmap)
            .setContentTitle(StringsProvider.text(lang, "notif_exp_title"))
            .setContentText(StringsProvider.text(lang, "notif_exp_body"))
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPi)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, notif)
    }

    private fun getAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ExpirationAlarmReceiver::class.java)
        return PendingIntent.getBroadcast(
            context, ALARM_REQ_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class ExpirationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (ProtectionStateManager.getRemainingMillis(context) <= 0L) {
            AlarmAndBootReceivers.showExpirationNotification(context)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            val expiry = ProtectionStateManager.getExpiryUtc(context)
            if (expiry > System.currentTimeMillis()) {
                AlarmAndBootReceivers.scheduleExpirationAlarm(context, expiry)
            } else {
                AlarmAndBootReceivers.showExpirationNotification(context)
            }
        }
    }
}

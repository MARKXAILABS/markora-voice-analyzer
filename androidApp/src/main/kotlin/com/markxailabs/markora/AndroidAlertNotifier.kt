package com.markxailabs.markora

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AlertNotifier
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.ui.alerts.alertCopy

/**
 * The Android out-of-app alert channel (T-17, C-13): one system notification per [AlertKind] (id = ordinal, so a
 * repeat replaces it), titled with the banner headline and the fixed UI-SPEC line; tapping it opens MainActivity,
 * where the lasting banner shows. With notifications denied it posts nothing: the in-app banner still shows.
 */
class AndroidAlertNotifier(context: Context) : AlertNotifier {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(NotificationManager::class.java)

    override fun notify(alert: AppAlert) {
        if (!canPost()) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(alertCopy(alert).headline)
            .setContentText(text())
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(alert.kind.ordinal, notification)
    }

    override fun clear(kind: AlertKind) = manager.cancel(kind.ordinal)

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return manager.areNotificationsEnabled()
    }

    companion object {
        const val CHANNEL_ID = "sync-alerts"

        /** UI-SPEC Copywriting Contract: the alert channel's user-visible name. */
        const val CHANNEL_NAME = "Sync alerts"

        fun text(): String = "Open ${AppConfig.APP_NAME} to fix this. Your recordings are safe."
    }
}

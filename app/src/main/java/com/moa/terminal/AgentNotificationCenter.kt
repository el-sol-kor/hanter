package com.moa.terminal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.moa.terminal.ui.AppLocale

/** Android alert channel for agent events; separate from the low-importance SSH keep-alive service. */
object AgentNotificationCenter {
    const val EXTRA_TAB_ID = "hanter.agentAlert.tabId"
    private const val CHANNEL_ID = "hanter_agent_alerts"

    fun ensureChannel(context: Context) {
        val s = AppLocale.strings
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) {
            if (existing.name != s.agentChannelName || existing.description != s.agentChannelDesc) {
                existing.name = s.agentChannelName
                existing.description = s.agentChannelDesc
                manager.createNotificationChannel(existing)
            }
            return
        }
        val channel = NotificationChannel(CHANNEL_ID, s.agentChannelName, NotificationManager.IMPORTANCE_HIGH).apply {
            description = s.agentChannelDesc
            setShowBadge(true)
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }

    fun notify(
        context: Context,
        sessionId: String,
        sessionTitle: String,
        alertTitle: String,
        alertReason: String
    ) {
        runCatching {
            ensureChannel(context)
            val open = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_TAB_ID, sessionId)
            }
            val id = notificationId(sessionId)
            val pending = PendingIntent.getActivity(
                context,
                id,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_hanter)
                .setColor(0xFF4ADE80.toInt())
                .setContentTitle(alertTitle)
                .setContentText(alertReason)
                .setSubText(sessionTitle)
                .setStyle(Notification.BigTextStyle().bigText(alertReason))
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(pending)
                .build()
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(id, notification)
        }
    }

    fun cancel(context: Context, sessionId: String) {
        runCatching {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(notificationId(sessionId))
        }
    }

    private fun notificationId(sessionId: String): Int =
        0x20000000 or (sessionId.hashCode() and 0x0FFFFFFF)
}

package com.moa.terminal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.moa.terminal.ui.AppLocale

/**
 * Keeps the process and CPU available while interactive SSH sessions are CONNECTED/CONNECTING or
 * active SFTP sessions exist (with a 1-hour SFTP-only FGS timeout, auto-extended for long
 * transfers). WakeLock defaults to a 1-hour timeout and can be set to unlimited by user option.
 */
class SshKeepAliveService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var activeSsh = 0
    private var activeSftp = 0
    private var unlimitedWakeLock = false
    private var extendedTimeoutMs = 0L

    private val sftpFgsTimeoutRunnable = Runnable {
        if (activeSsh <= 0) {
            stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        promoteToForeground(activeSsh, activeSftp)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        activeSsh = intent?.getIntExtra(EXTRA_SSH_COUNT, activeSsh) ?: activeSsh
        activeSftp = intent?.getIntExtra(EXTRA_SFTP_COUNT, activeSftp) ?: activeSftp
        unlimitedWakeLock = intent?.getBooleanExtra(EXTRA_UNLIMITED_WAKELOCK, unlimitedWakeLock) ?: unlimitedWakeLock
        extendedTimeoutMs = intent?.getLongExtra(EXTRA_EXTENDED_TIMEOUT_MS, extendedTimeoutMs) ?: extendedTimeoutMs

        if (activeSsh <= 0 && activeSftp <= 0) {
            mainHandler.removeCallbacks(sftpFgsTimeoutRunnable)
            releaseWakeLock()
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        promoteToForeground(activeSsh, activeSftp)
        val timeoutMs = maxOf(ONE_HOUR_MS, extendedTimeoutMs)

        // When SSH sessions are CONNECTED/CONNECTING, keep FGS alive indefinitely for multitasking.
        // When only SFTP sessions are active, stop FGS after 1 hour (or longer if a long transfer is active).
        mainHandler.removeCallbacks(sftpFgsTimeoutRunnable)
        if (activeSsh <= 0 && activeSftp > 0) {
            mainHandler.postDelayed(sftpFgsTimeoutRunnable, timeoutMs)
        }

        refreshWakeLock(unlimitedWakeLock, timeoutMs)
        return START_NOT_STICKY
    }

    private fun promoteToForeground(sshCount: Int, sftpCount: Int) {
        val notification = buildNotification(sshCount, sftpCount)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun refreshWakeLock(unlimited: Boolean, timeoutMs: Long) {
        val lock = wakeLock ?: (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HANTER:ssh-session-keepalive")
            .apply { setReferenceCounted(false) }
            .also { wakeLock = it }

        if (lock.isHeld) {
            runCatching { lock.release() }
        }
        if (unlimited) {
            @Suppress("WakelockTimeout")
            runCatching { lock.acquire() }
        } else {
            runCatching { lock.acquire(timeoutMs) }
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) runCatching { it.release() } }
        wakeLock = null
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        val strings = AppLocale.strings
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) {
            if (existing.name != strings.notifChannelName || existing.description != strings.notifChannelDesc) {
                existing.name = strings.notifChannelName
                existing.description = strings.notifChannelDesc
                manager.createNotificationChannel(existing)
            }
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID,
            strings.notifChannelName,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = strings.notifChannelDesc
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(sshCount: Int, sftpCount: Int): Notification {
        val strings = AppLocale.strings
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_hanter)
            .setContentTitle(strings.notifTitle)
            .setContentText(strings.notifText(sshCount, sftpCount))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(open)
            .build()
    }

    companion object {
        const val ONE_HOUR_MS = 3_600_000L
        private const val CHANNEL_ID = "hanter_session_keepalive"
        private const val NOTIFICATION_ID = 1001
        private const val EXTRA_SSH_COUNT = "active_ssh"
        private const val EXTRA_SFTP_COUNT = "active_sftp"
        private const val EXTRA_UNLIMITED_WAKELOCK = "unlimited_wakelock"
        private const val EXTRA_EXTENDED_TIMEOUT_MS = "extended_timeout_ms"

        fun update(
            context: Context,
            sshCount: Int,
            sftpCount: Int,
            unlimitedWakeLock: Boolean = false,
            extendedTimeoutMs: Long = 0L
        ) {
            val intent = Intent(context, SshKeepAliveService::class.java)
            try {
                if (sshCount > 0 || sftpCount > 0) {
                    intent.putExtra(EXTRA_SSH_COUNT, sshCount)
                    intent.putExtra(EXTRA_SFTP_COUNT, sftpCount)
                    intent.putExtra(EXTRA_UNLIMITED_WAKELOCK, unlimitedWakeLock)
                    intent.putExtra(EXTRA_EXTENDED_TIMEOUT_MS, extendedTimeoutMs)
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.stopService(intent)
                }
            } catch (_: Throwable) {
                // Never break session creation/closing because a vendor ROM refused a service
                // start. The session still works while the app is foreground.
            }
        }
    }
}

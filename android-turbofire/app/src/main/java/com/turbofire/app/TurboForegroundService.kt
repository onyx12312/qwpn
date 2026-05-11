package com.turbofire.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * TurboForegroundService
 *
 * يشغّل الإشعار الدائم الذي يُظهر حالة التيربو
 * ويتيح للمستخدم إيقاف الخدمة كلياً من الإشعار.
 */
class TurboForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "turbofire_channel"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.turbofire.app.ACTION_STOP"

        var instance: TurboForegroundService? = null
            private set
    }

    private lateinit var notificationManager: NotificationManager
    private var isTurboActive = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification(false))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // المستخدم ضغط "إيقاف" في الإشعار
            TurboAccessibilityService.instance?.stopTurbo()
            // لا يمكننا تعطيل AccessibilityService برمجياً (قيد Android)
            // لكن نوقف الخدمة والإشعار
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ────────────────────────────────────────────────
    // Public API — يُستدعى من TurboAccessibilityService
    // ────────────────────────────────────────────────

    fun setTurboActive(active: Boolean) {
        isTurboActive = active
        notificationManager.notify(NOTIFICATION_ID, buildNotification(active))
    }

    // ────────────────────────────────────────────────
    // Notification helpers
    // ────────────────────────────────────────────────

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(turboActive: Boolean): Notification {
        // Intent للفتح على ضغط الإشعار
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Intent لزر "إيقاف"
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, TurboForegroundService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (turboActive)
            getString(R.string.notification_text_active)
        else
            getString(R.string.notification_text_idle)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.action_stop),
                stopIntent
            )
            .build()
    }
}

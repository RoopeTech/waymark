package com.waymark.meshcore.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.waymark.meshcore.WaymarkApplication
import com.waymark.meshcore.MainActivity
import com.waymark.meshcore.R

/**
 * Foreground service (connectedDevice) that keeps the MeshCore BLE / TCP / USB
 * connection alive in the background and displays a rich, silent Meshtastic-style
 * persistent status banner.
 */
class WaymarkMeshService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            (application as? WaymarkApplication)?.repository?.disconnect()
            stopSelf()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Waymark: Connected"
        val summary = intent?.getStringExtra(EXTRA_SUMMARY) ?: "Keeping radio connected"
        val details = intent?.getStringExtra(EXTRA_DETAILS)
        val notification = buildNotification(title, summary, details)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    private fun buildNotification(title: String, summary: String, details: String?): Notification {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Waymark Radio Link",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps your MeshCore radio connected in the background"
            setShowBadge(false)
        }
        mgr.createNotificationChannel(channel)

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WaymarkMeshService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(summary)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Disconnect", disconnectIntent)

        if (!details.isNullOrBlank()) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(details))
        }

        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "waymark_radio_service"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_DISCONNECT = "com.waymark.meshcore.ACTION_DISCONNECT"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUMMARY = "summary"
        private const val EXTRA_DETAILS = "details"

        fun start(
            context: Context,
            title: String = "Waymark: Connected",
            summary: String = "Keeping radio connected",
            details: String? = null
        ) {
            val intent = Intent(context, WaymarkMeshService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUMMARY, summary)
                if (details != null) putExtra(EXTRA_DETAILS, details)
            }
            try {
                context.startForegroundService(intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, WaymarkMeshService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}

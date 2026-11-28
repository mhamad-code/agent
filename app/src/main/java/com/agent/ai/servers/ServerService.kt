package com.agent.ai.servers

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.agent.ai.MainActivity
import com.agent.ai.R

/**
 * Keeps the process alive while a dev server runs, with one notification that lists how many
 * are running and stops them all in one tap.
 */
class ServerService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            BackgroundServers.stopAll(this)
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat()
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val running = BackgroundServers.servers.value.filter { it.running }
        if (running.isEmpty()) {
            stopForegroundCompat()
            stopSelf()
            return
        }
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    "Background servers",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = "Dev servers the agent started" }
            )
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, ServerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = running.joinToString(", ") { it.name }.take(80)
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_terminal)
            .setContentTitle(if (running.size == 1) "1 server running" else "${running.size} servers running")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Stop all", stop)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    companion object {
        private const val CHANNEL = "servers"
        private const val NOTIFICATION_ID = 4102
        private const val ACTION_STOP = "com.agent.ai.servers.STOP_ALL"

        fun start(context: Context) {
            val intent = Intent(context, ServerService::class.java)
            runCatching {
                // The foreground requirement only exists from Android 8; before that a plain start is right.
                if (Build.VERSION.SDK_INT >= 26) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun update(context: Context) {
            if (BackgroundServers.servers.value.any { it.running }) start(context)
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ServerService::class.java)) }
        }
    }
}

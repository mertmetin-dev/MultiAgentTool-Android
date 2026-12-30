package com.multiagenttool.android.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.multiagenttool.android.MainActivity
import com.multiagenttool.android.MultiAgentToolApp
import com.multiagenttool.android.R

/**
 * Only keeps the process running, so the connection of the view model stays open in the background
 * and permission requests arrive. It holds no connection of its own.
 */
class ConnectionService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        (application as MultiAgentToolApp).viewModel.onServiceStopped()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Bilgisayar bağlantısı", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, ConnectionService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("İzin istekleri bekleniyor")
            .setContentText("Bilgisayara bağlı kalınıyor")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Durdur", stop).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "connection"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "com.multiagenttool.android.STOP_WATCHING"

        /** Set as soon as a start was accepted. */
        @Volatile
        var isRunning = false
            private set

        /**
         * Only call this while the app is visible. Without notifications there is nothing to stay
         * connected for, so nothing starts.
         */
        fun start(context: Context) {
            if (!context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) return
            try {
                context.startForegroundService(Intent(context, ConnectionService::class.java))
                isRunning = true
            } catch (_: IllegalStateException) {
                // Android refuses it when the app is not visible any more.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ConnectionService::class.java))
        }
    }
}

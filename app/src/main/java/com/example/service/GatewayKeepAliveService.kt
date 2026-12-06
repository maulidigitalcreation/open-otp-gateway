package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "GatewayKeepAlive"

/**
 * Lightweight Foreground Service (dataSync) that prevents Android Doze & OEM battery savers
 * from killing the OTP Gateway process, and ensures the NotificationListenerService stays bound.
 */
class GatewayKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            _isRunning.value = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel(this)
        val notification = buildPersistentNotification(this)

        try {
            val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
            _isRunning.value = true
            requestListenerRebindIfEnabled(this)
            Log.d(TAG, "OTP Gateway Keep-Alive foreground service started.")
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to start foreground keep-alive service: ${e.javaClass.simpleName}")
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "otp_gateway_keep_alive"
        private const val NOTIFICATION_ID = 4041
        private const val ACTION_START = "com.example.action.KEEP_ALIVE_START"
        private const val ACTION_STOP = "com.example.action.KEEP_ALIVE_STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.keep_alive_channel_name),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = context.getString(R.string.keep_alive_channel_desc)
                        setShowBadge(false)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }

        private fun buildPersistentNotification(context: Context): Notification {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_otp_gateway)
                .setContentTitle("OTP Gateway Active")
                .setContentText("Listening to SMS, WhatsApp & Telegram (24/7 protected)")
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(pendingIntent)
                .build()
        }

        fun requestListenerRebindIfEnabled(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                SystemStatusHelper.isNotificationListenerEnabled(context)
            ) {
                runCatching {
                    NotificationListenerService.requestRebind(
                        ComponentName(context, OtpNotificationListenerService::class.java)
                    )
                }
            }
        }

        fun start(context: Context): Boolean {
            if (!SystemStatusHelper.hasPostNotificationsPermission(context)) {
                return false
            }
            val intent = Intent(context, GatewayKeepAliveService::class.java).apply {
                action = ACTION_START
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrElse { e ->
                Log.e(TAG, "Unable to start keep-alive service: ${e.javaClass.simpleName}")
                false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, GatewayKeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
            _isRunning.value = false
        }
    }
}

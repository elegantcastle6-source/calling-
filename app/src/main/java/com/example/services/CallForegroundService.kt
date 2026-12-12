package com.example.services

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.utils.JustChatNotifications

/**
 * Keeps ongoing Agora voice and video calls alive while the app runs in the background,
 * screen is locked, or Picture-in-Picture is active.
 */
class CallForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_END_CALL -> {
                onEndCallRequested?.invoke()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val peerName = intent?.getStringExtra(EXTRA_PEER_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: getString(R.string.app_name)
        val isVideo = intent?.getBooleanExtra(EXTRA_IS_VIDEO, false) == true
        val isConnected = intent?.getBooleanExtra(EXTRA_IS_CONNECTED, false) == true

        ensureNotificationChannel()
        val notification = buildCallNotification(
            peerName = peerName,
            isVideo = isVideo,
            isConnected = isConnected
        )

        val foregroundServiceType = resolveGrantedServiceType(isVideo = isVideo)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && foregroundServiceType == 0) {
            Log.w(TAG, "Skipping CallForegroundService: mic/camera permission not granted yet.")
            stopSelf()
            return START_NOT_STICKY
        }

        return try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                foregroundServiceType
            )
            START_NOT_STICKY
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to promote CallForegroundService to foreground", t)
            stopSelf()
            START_NOT_STICKY
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        onEndCallRequested?.invoke()
        stopForegroundCompat()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        stopForegroundCompat()
        super.onDestroy()
    }

    private fun resolveGrantedServiceType(isVideo: Boolean): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0

        var type = 0
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val hasCamera = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (hasMic) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (isVideo && hasCamera) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        return type
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(JustChatNotifications.CHANNEL_ACTIVE_CALL) != null) return

        val channel = NotificationChannel(
            JustChatNotifications.CHANNEL_ACTIVE_CALL,
            getString(R.string.notification_channel_active_call_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_active_call_desc)
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildCallNotification(
        peerName: String,
        isVideo: Boolean,
        isConnected: Boolean
    ): Notification {
        val openCallIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            openCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endCallIntent = Intent(this, CallForegroundService::class.java).apply {
            action = ACTION_END_CALL
        }
        val endCallPendingIntent = PendingIntent.getService(
            this,
            REQUEST_CODE_END_CALL,
            endCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = when {
            !isConnected -> getString(R.string.notification_ongoing_dialing)
            isVideo -> getString(R.string.notification_ongoing_video_call)
            else -> getString(R.string.notification_ongoing_audio_call)
        }

        val iconRes = if (isVideo) {
            android.R.drawable.presence_video_online
        } else {
            android.R.drawable.stat_sys_phone_call
        }

        return NotificationCompat.Builder(this, JustChatNotifications.CHANNEL_ACTIVE_CALL)
            .setSmallIcon(iconRes)
            .setContentTitle(peerName)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setUsesChronometer(isConnected)
            .setContentIntent(contentPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.action_end_call),
                endCallPendingIntent
            )
            .build()
    }

    private fun stopForegroundCompat() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
            // Ignore if service was not promoted to foreground
        }
    }

    companion object {
        private const val TAG = "CallForegroundService"
        private const val NOTIFICATION_ID = 9002
        private const val REQUEST_CODE_END_CALL = 9003

        const val ACTION_START_OR_UPDATE = "com.justchat.app.action.START_CALL_SERVICE"
        const val ACTION_STOP = "com.justchat.app.action.STOP_CALL_SERVICE"
        const val ACTION_END_CALL = "com.justchat.app.action.END_CALL_FROM_NOTIFICATION"

        private const val EXTRA_PEER_NAME = "extra_peer_name"
        private const val EXTRA_IS_VIDEO = "extra_is_video"
        private const val EXTRA_IS_CONNECTED = "extra_is_connected"

        @Volatile
        var onEndCallRequested: (() -> Unit)? = null

        fun startOrUpdate(
            context: Context,
            peerName: String,
            isVideo: Boolean,
            isConnected: Boolean
        ) {
            val appContext = context.applicationContext
            val hasMic = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            val hasCam = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED

            if (!hasMic && !(isVideo && hasCam)) {
                return
            }

            val intent = Intent(appContext, CallForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_PEER_NAME, peerName)
                putExtra(EXTRA_IS_VIDEO, isVideo)
                putExtra(EXTRA_IS_CONNECTED, isConnected)
            }
            try {
                ContextCompat.startForegroundService(appContext, intent)
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to start CallForegroundService", t)
            }
        }

        fun stop(context: Context) {
            val appContext = context.applicationContext
            try {
                appContext.stopService(Intent(appContext, CallForegroundService::class.java))
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to stop CallForegroundService", t)
            }
        }
    }
}

package com.example.utils

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object JustChatNotifications {
    const val CHANNEL_MESSAGES = "just_chat_messages_high"
    // Rings with the device ringtone (used when the app is in the background or the phone is locked).
    const val CHANNEL_CALLS = "just_chat_calls_ringing_v2"
    // No sound: used while the app is open, because the app plays the ringtone itself.
    const val CHANNEL_CALLS_SILENT = "just_chat_calls_silent"
    private const val LEGACY_CHANNEL_CALLS = "just_chat_calls_high"
    private const val INCOMING_CALL_TIMEOUT_MS = 45_000L
    const val EXTRA_CONTACT_EMAIL = "extra_contact_email"

    private const val CALL_NOTIFICATION_ID = 9001

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return

        val messageChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            appContext.getString(R.string.notification_channel_messages_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = appContext.getString(R.string.notification_channel_messages_desc)
            enableVibration(true)
        }

        val callChannel = NotificationChannel(
            CHANNEL_CALLS,
            appContext.getString(R.string.notification_channel_calls_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = appContext.getString(R.string.notification_channel_calls_desc)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val silentCallChannel = NotificationChannel(
            CHANNEL_CALLS_SILENT,
            "Incoming calls (app open)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        manager.deleteNotificationChannel(LEGACY_CHANNEL_CALLS)
        manager.createNotificationChannel(messageChannel)
        manager.createNotificationChannel(callChannel)
        manager.createNotificationChannel(silentCallChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val appContext = context.applicationContext
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return runtimeGranted && NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }

    @SuppressLint("MissingPermission")
    fun showIncomingMessageNotification(
        context: Context,
        senderName: String,
        senderEmail: String,
        messageText: String,
        targetActivityClass: Class<*> = MainActivity::class.java
    ) {
        val appContext = context.applicationContext
        if (!hasNotificationPermission(appContext)) return
        createChannels(appContext)

        val openChatIntent = Intent(appContext, targetActivityClass).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (senderEmail.isNotBlank()) {
                putExtra(EXTRA_CONTACT_EMAIL, senderEmail)
            }
        }
        val requestCode = senderEmail.ifBlank { senderName }.lowercase().hashCode()
        val contentIntent = PendingIntent.getActivity(
            appContext,
            requestCode,
            openChatIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = senderName.ifBlank { senderEmail.substringBefore("@").ifBlank { "Just Chat" } }
        val body = messageText.ifBlank { "New message" }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_MESSAGES)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        NotificationManagerCompat.from(appContext).notify(requestCode, notification)
    }

    @SuppressLint("MissingPermission")
    fun showIncomingCallNotification(
        context: Context,
        callerName: String,
        callerEmail: String,
        isVideo: Boolean,
        fullScreen: Boolean = false,
        silent: Boolean = false
    ) {
        val appContext = context.applicationContext
        if (!hasNotificationPermission(appContext)) return
        createChannels(appContext)

        val openCallIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            appContext,
            CALL_NOTIFICATION_ID,
            openCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = callerName.ifBlank { callerEmail.substringBefore("@").ifBlank { "Incoming Call" } }
        val body = if (isVideo) {
            appContext.getString(R.string.notification_incoming_video_call)
        } else {
            appContext.getString(R.string.notification_incoming_voice_call)
        }

        val builder = NotificationCompat.Builder(
            appContext,
            if (silent) CHANNEL_CALLS_SILENT else CHANNEL_CALLS
        )
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(INCOMING_CALL_TIMEOUT_MS)
            .setContentIntent(contentIntent)

        if (fullScreen && canUseFullScreenIntent(appContext)) {
            builder.setFullScreenIntent(contentIntent, true)
        }

        val notification = builder.build()
        if (!silent) {
            // Keep the channel ringtone repeating until the call is answered, declined or times out.
            notification.flags = notification.flags or Notification.FLAG_INSISTENT
        }

        val manager = NotificationManagerCompat.from(appContext)
        // Always start from a clean slate so an old looping sound can never overlap the new one.
        manager.cancel(CALL_NOTIFICATION_ID)
        manager.notify(CALL_NOTIFICATION_ID, notification)
    }

    private fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return true
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.canUseFullScreenIntent()
    }

    fun cancelIncomingCallNotification(context: Context) {
        NotificationManagerCompat.from(context.applicationContext).cancel(CALL_NOTIFICATION_ID)
    }
}

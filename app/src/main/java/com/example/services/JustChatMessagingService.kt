package com.example.services

import android.util.Log
import com.example.MainActivity
import com.example.R
import com.example.data.PushTokenRegistrar
import com.example.utils.AppVisibility
import com.example.utils.CallWakeHelper
import com.example.utils.JustChatNotifications
import com.example.utils.MessagePopupNotifier
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles high-priority FCM push payloads for incoming calls ("call") and chat messages ("message").
 * These pushes are what reach the phone when the app is closed, in the background or the phone is locked.
 */
class JustChatMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Refreshed FCM registration token")
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val db = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        serviceScope.launch { PushTokenRegistrar.saveToken(db, userId, token) }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val type = data["type"]?.trim()?.lowercase() ?: return

        // While the app is open on screen, its own listeners already show calls and messages.
        if (AppVisibility.isForeground) return

        when (type) {
            "call" -> {
                val callerName = data["callerName"]
                    ?: data["sender"]
                    ?: remoteMessage.notification?.title
                    ?: "Incoming Call"
                val callerEmail = data["callerEmail"] ?: data["caller"] ?: ""
                val isVideo = data["callType"]?.equals("VIDEO", ignoreCase = true) == true

                CallWakeHelper.wakeForIncomingCall(applicationContext) {
                    JustChatNotifications.createChannels(applicationContext)
                    // The notification channel itself rings (looping) and opens the call screen over
                    // the lock screen, so this keeps working even if the app process is frozen.
                    JustChatNotifications.showIncomingCallNotification(
                        context = applicationContext,
                        callerName = callerName,
                        callerEmail = callerEmail,
                        isVideo = isVideo,
                        fullScreen = true,
                        silent = false
                    )
                }
            }

            "message" -> {
                val sender = data["sender"]
                    ?: data["senderName"]
                    ?: remoteMessage.notification?.title
                    ?: "New Message"
                val senderEmail = data["senderEmail"] ?: data["email"] ?: ""
                val text = data["body"]
                    ?: remoteMessage.notification?.body
                    ?: "You received a new message"

                MessagePopupNotifier.showMessagePopup(
                    context = applicationContext,
                    senderName = sender,
                    messageBody = text,
                    targetActivityClass = MainActivity::class.java,
                    senderEmail = senderEmail
                )
            }
        }
    }

    private companion object {
        const val TAG = "JustChatFcmService"
        val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

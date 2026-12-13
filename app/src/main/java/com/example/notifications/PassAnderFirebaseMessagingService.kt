package com.example.notifications

import com.example.PassAnderApp
import com.example.crypto.SecureLogger
import com.example.data.sync.SecurityNotificationWorker
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class PassAnderFirebaseMessagingService : FirebaseMessagingService() {

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        (application as? PassAnderApp)?.registerFcmToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val eventId = message.data["eventId"]
        val eventType = message.data["type"]
        if (eventId.isNullOrBlank() || eventId.length > 512 || eventType.isNullOrBlank()) {
            SecureLogger.w("FCM", "Discarded push with invalid event identifier")
            return
        }
        SecurityNotificationWorker.enqueuePush(applicationContext, eventId, eventType)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onDeletedMessages() {
        SecurityNotificationWorker.enqueueNow(applicationContext)
    }
}

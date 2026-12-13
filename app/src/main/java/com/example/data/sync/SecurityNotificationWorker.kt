package com.example.data.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.BackoffPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.MainActivity
import com.example.PassAnderApp
import com.example.R
import com.example.crypto.SecureLogger
import com.example.domain.model.SecurityEventInfo
import com.example.util.NotificationCategoryPolicy
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.concurrent.TimeUnit

class SecurityNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PassAnderApp ?: return Result.failure()
        return try {
            val pushedEventId = inputData.getString("push_event_id")
            val pushedEventType = inputData.getString("push_event_type")
            if (!pushedEventId.isNullOrBlank() && !pushedEventType.isNullOrBlank()) {
                val prefs = app.vaultRepository.getCurrentPreferences()
                if (NotificationCategoryPolicy.isEnabled(prefs, pushedEventType)) {
                    SecurityNotificationPublisher.postPush(
                        applicationContext,
                        pushedEventId,
                        pushedEventType
                    )
                }
            }
            try {
                app.vaultRepository.registerStoredFcmToken()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SecureLogger.w("FCM", "Stored token registration retry failed: ${e.javaClass.simpleName}")
            }
            var posted = postUndeliveredNotifications(app)
            val newEvents = app.vaultRepository.syncSecurityNotifications()
            posted += postUndeliveredNotifications(app)
            SecureLogger.d(
                "SecurityNotificationWorker",
                "Polling completed; received=${newEvents.size}, posted=$posted"
            )
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            SecureLogger.w("SecurityNotificationWorker", "Security event polling failed: ${e.message ?: e.javaClass.simpleName}")
            Result.retry()
        } catch (e: SecurityException) {
            SecureLogger.w("SecurityNotificationWorker", "Security exception during event polling: ${e.message ?: e.javaClass.simpleName}")
            Result.success()
        } catch (e: Exception) {
            SecureLogger.e("SecurityNotificationWorker", "Security event polling failed: ${e.message ?: e.javaClass.simpleName}")
            Result.retry()
        }
    }

    private suspend fun postUndeliveredNotifications(app: PassAnderApp): Int {
        val prefs = app.vaultRepository.getCurrentPreferences()
        var posted = 0
        for (event in app.vaultRepository.getUndeliveredSecurityNotifications()) {
            if (!NotificationCategoryPolicy.isEnabled(prefs, event.eventType)) {
                app.vaultRepository.markSecurityNotificationHandled(event.id)
            } else if (SecurityNotificationPublisher.post(applicationContext, event)) {
                app.vaultRepository.markSecurityNotificationHandled(event.id)
                posted++
            }
        }
        return posted
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "passander_security_notifications"
        private const val IMMEDIATE_WORK_NAME = "passander_security_notifications_immediate"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<SecurityNotificationWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun enqueueNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SecurityNotificationWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
        }

        fun enqueuePush(context: Context, eventId: String, eventType: String) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SecurityNotificationWorker>()
                .setInputData(
                    workDataOf(
                        "push_event_id" to eventId,
                        "push_event_type" to eventType
                    )
                )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }
    }
}

object SecurityNotificationPublisher {
    private const val CHANNEL_ID = "passander_security_events"
    private val PUSH_EVENT_TYPES = setOf(
        "NEW_DEVICE_LOGIN",
        "VAULT_UNLOCKED",
        "VAULT_ITEM_CREATED",
        "VAULT_ITEM_DELETED",
        "BULK_DELETE_DETECTED",
        "EMERGENCY_LOCK"
    )

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.security_notifications_channel),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.security_notifications_channel_desc)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun post(context: Context, event: SecurityEventInfo): Boolean {
        return postNotification(context, event.id)
    }

    fun postPush(context: Context, eventId: String, eventType: String): Boolean {
        if (eventType !in PUSH_EVENT_TYPES || eventId.isBlank() || eventId.length > 512) {
            SecureLogger.w("SecurityNotificationPublisher", "Discarded push with invalid notification identity")
            return false
        }
        return postNotification(context, eventId)
    }

    private fun postNotification(context: Context, eventId: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            SecureLogger.w("SecurityNotificationPublisher", "POST_NOTIFICATIONS permission is not granted")
            return false
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            SecureLogger.w("SecurityNotificationPublisher", "Android notification manager reports notifications disabled")
            return false
        }

        createChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            eventId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.security_notification_title))
            .setContentText(context.getString(R.string.security_notification_body))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.security_notification_body))
            )
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(eventId, 0, notification)
            SecureLogger.d("SecurityNotificationPublisher", "Posted security notification")
            return true
        } catch (_: SecurityException) {
            SecureLogger.w("SecurityNotificationPublisher", "Notification permission is not granted")
            return false
        }
    }
}

package com.example

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import androidx.work.WorkManager
import com.example.crypto.SecureLogger
import com.example.data.repository.VaultRepository
import com.example.data.sync.SecurityNotificationPublisher
import com.example.data.sync.SecurityNotificationWorker
import com.example.notifications.FirebasePushConfiguration
import com.google.firebase.messaging.FirebaseMessaging
import com.example.util.SecureClipboardManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PassAnderApp : Application() {
    private companion object {
        private var workManagerInitialized = false

        @Synchronized
        fun initializeWorkManager(context: Context) {
            if (workManagerInitialized) return
            WorkManager.initialize(context, Configuration.Builder().build())
            workManagerInitialized = true
        }
    }

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var vaultRepository: VaultRepository
        private set

    lateinit var clipboardManager: SecureClipboardManager
        private set

    override fun onCreate() {
        super.onCreate()
        initializeWorkManager(this)
        vaultRepository = VaultRepository(this)
        clipboardManager = SecureClipboardManager(this, applicationScope)
        SecurityNotificationPublisher.createChannel(this)
        SecurityNotificationWorker.schedule(this)
        refreshFcmRegistration()
    }

    @Suppress("DEPRECATION")
    fun refreshFcmRegistration() {
        if (!FirebasePushConfiguration.initialize(this)) return
        FirebaseMessaging.getInstance().getToken()
            .addOnSuccessListener { token -> registerFcmToken(token) }
            .addOnFailureListener { error ->
                SecureLogger.w("FCM", "FCM token retrieval failed: ${error.javaClass.simpleName}")
            }
    }

    fun registerFcmToken(token: String) {
        applicationScope.launch {
            try {
                vaultRepository.registerFcmToken(token)
            } catch (error: Exception) {
                SecureLogger.w("FCM", "FCM token registration failed: ${error.javaClass.simpleName}")
                SecurityNotificationWorker.enqueueNow(this@PassAnderApp)
            }
        }
    }
}

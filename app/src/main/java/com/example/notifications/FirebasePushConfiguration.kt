package com.example.notifications

import android.content.Context
import com.example.crypto.SecureLogger
import com.google.firebase.FirebaseApp

object FirebasePushConfiguration {

    fun initialize(context: Context): Boolean {
        return try {
            val app = FirebaseApp.getApps(context)
                .firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                ?: FirebaseApp.initializeApp(context)
            if (app == null) {
                SecureLogger.w("FCM", "Firebase app resources are missing; push registration is disabled")
                return false
            }
            val projectId = context.resources.getIdentifier("project_id", "string", context.packageName)
                .takeIf { it != 0 }
                ?.let(context::getString)
            if (projectId != null && app.options.projectId != projectId) {
                SecureLogger.e("FCM", "Firebase app project does not match packaged Firebase resources")
                return false
            }
            true
        } catch (error: Exception) {
            SecureLogger.e("FCM", "Firebase initialization failed: ${error.javaClass.simpleName}")
            false
        }
    }
}

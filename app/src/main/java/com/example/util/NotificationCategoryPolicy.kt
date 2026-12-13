package com.example.util

import com.example.data.local.AppPreferencesState

object NotificationCategoryPolicy {
    fun isEnabled(prefs: AppPreferencesState, eventType: String): Boolean =
        when (eventType) {
            "NEW_DEVICE_LOGIN" -> prefs.notifyNewDeviceLogins
            "VAULT_UNLOCKED" -> prefs.notifyVaultUnlocks
            "VAULT_ITEM_CREATED" -> prefs.notifyNewItems
            "VAULT_ITEM_DELETED" -> prefs.notifyDeletions
            "BULK_DELETE_DETECTED",
            "EMERGENCY_LOCK" -> prefs.notifyBulkDeleteIncidents
            else -> false
        }
}

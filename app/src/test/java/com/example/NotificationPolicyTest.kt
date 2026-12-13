package com.example

import com.example.data.local.AppPreferencesState
import com.example.util.NotificationCategoryPolicy
import com.example.util.NotificationPermissionPolicy
import com.example.util.BiometricAuthHelper
import androidx.biometric.BiometricPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPolicyTest {

    @Test
    fun `notification rationale is shown once only on Android 13 plus when permission is missing`() {
        assertFalse(NotificationPermissionPolicy.shouldShowFirstUseExplanation(32, false, false, true))
        assertFalse(NotificationPermissionPolicy.shouldShowFirstUseExplanation(33, false, false, false))
        assertTrue(NotificationPermissionPolicy.shouldShowFirstUseExplanation(33, false, false, true))
        assertFalse(NotificationPermissionPolicy.shouldShowFirstUseExplanation(33, true, false, true))
        assertFalse(NotificationPermissionPolicy.shouldShowFirstUseExplanation(33, false, true, true))
    }

    @Test
    fun `visible notification categories can be disabled independently`() {
        val defaults = AppPreferencesState()
        assertTrue(NotificationCategoryPolicy.isEnabled(defaults, "NEW_DEVICE_LOGIN"))
        assertTrue(NotificationCategoryPolicy.isEnabled(defaults, "BULK_DELETE_DETECTED"))
        assertTrue(NotificationCategoryPolicy.isEnabled(defaults, "EMERGENCY_LOCK"))

        val mutedLogin = defaults.copy(notifyNewDeviceLogins = false)
        assertFalse(NotificationCategoryPolicy.isEnabled(mutedLogin, "NEW_DEVICE_LOGIN"))
        assertTrue(NotificationCategoryPolicy.isEnabled(mutedLogin, "VAULT_ITEM_DELETED"))
        assertFalse(NotificationCategoryPolicy.isEnabled(mutedLogin, "UNKNOWN_EVENT"))
    }

    @Test
    fun `biometric terminal errors map to safe cancellation and lockout guidance`() {
        assertEquals(
            R.string.biometric_auth_cancelled,
            BiometricAuthHelper.authenticationErrorMessageResource(BiometricPrompt.ERROR_USER_CANCELED)
        )
        assertEquals(
            R.string.biometric_auth_locked,
            BiometricAuthHelper.authenticationErrorMessageResource(BiometricPrompt.ERROR_LOCKOUT)
        )
        assertEquals(
            R.string.biometric_auth_locked_permanent,
            BiometricAuthHelper.authenticationErrorMessageResource(BiometricPrompt.ERROR_LOCKOUT_PERMANENT)
        )
        assertEquals(
            R.string.biometric_auth_error,
            BiometricAuthHelper.authenticationErrorMessageResource(BiometricPrompt.ERROR_UNABLE_TO_PROCESS)
        )
    }
}

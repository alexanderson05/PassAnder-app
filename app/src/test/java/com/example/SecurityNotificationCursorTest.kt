package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.datastore.preferences.preferencesDataStoreFile
import com.example.crypto.AesGcmLocalDataProtector
import com.example.data.local.PreferencesStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class SecurityNotificationCursorTest {

    @Test
    fun `notification cursor advances by timestamp then id and survives store recreation`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context, AesGcmLocalDataProtector())
        store.clearAllAccountSession()

        store.setLastSecurityNotificationCursor(100L, "event-b")
        store.setLastSecurityNotificationCursor(100L, "event-a")
        store.setLastSecurityNotificationCursor(99L, "event-z")

        val restored = PreferencesStore(context, AesGcmLocalDataProtector()).preferences.first()
        assertEquals(100L, restored.lastSecurityNotificationTimestamp)
        assertEquals("event-b", restored.lastSecurityNotificationId)
    }

    @Test
    fun `legacy timestamp cursor is inclusive-ready and a different account starts fresh`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context, AesGcmLocalDataProtector())
        store.clearAllAccountSession()
        store.setLastSecurityNotificationTimestamp(250L)

        val legacyCursor = store.preferences.first()
        assertEquals(250L, legacyCursor.lastSecurityNotificationTimestamp)
        assertEquals("", legacyCursor.lastSecurityNotificationId)

        store.setAccountSession(
            userId = "user-a",
            email = "a@example.invalid",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = null,
            refreshToken = null
        )
        store.setLastSecurityNotificationCursor(300L, "event-1")
        store.setAccountSession(
            userId = "user-b",
            email = "b@example.invalid",
            emailVerified = true,
            totpEnabled = false,
            offlineOnly = false,
            accessToken = null,
            refreshToken = null
        )

        val switchedAccount = store.preferences.first()
        assertEquals(0L, switchedAccount.lastSecurityNotificationTimestamp)
        assertEquals("", switchedAccount.lastSecurityNotificationId)
    }

    @Test
    fun `FCM token is encrypted at rest and registration state resets when token changes`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val protector = AesGcmLocalDataProtector()
        val store = PreferencesStore(context, protector)
        store.clearAllAccountSession()
        store.ensureDeviceId()

        val token = "diagnostic-fcm-token-not-a-real-credential"
        store.storeFcmToken(token)
        assertEquals(token, store.getStoredFcmToken())
        assertFalse(store.isFcmTokenRegistered())
        val preferencesBytes = context.preferencesDataStoreFile("passander_prefs").readBytes()
        assertFalse(
            String(preferencesBytes, StandardCharsets.ISO_8859_1).contains(token)
        )

        store.setFcmTokenRegistered(true)
        assertTrue(store.isFcmTokenRegistered())
        store.storeFcmToken("$token-replaced")
        assertEquals("$token-replaced", store.getStoredFcmToken())
        assertFalse(store.isFcmTokenRegistered())
        store.clearStoredFcmToken()
        assertNull(store.getStoredFcmToken())
    }
}

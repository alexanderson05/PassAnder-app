package com.example

import com.example.data.local.AppPreferencesState
import com.example.ui.navigation.PassAnderRoute
import com.example.ui.navigation.initialAccountSessionRoute
import com.example.ui.viewmodel.PassAnderUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountSessionStartupTest {

    @Test
    fun `waits for account session restoration before choosing a route`() {
        assertNull(initialAccountSessionRoute(PassAnderUiState()))
    }

    @Test
    fun `restored account routes to locked vault rather than account login`() {
        val state = PassAnderUiState(
            preferences = AppPreferencesState(activeUserId = "usr_persist"),
            hasVaultInitialized = true,
            isVaultUnlocked = false,
            accountSessionReady = true
        )

        assertEquals(PassAnderRoute.VaultUnlock, initialAccountSessionRoute(state))
    }

    @Test
    fun `rejected account session routes directly to login`() {
        val state = PassAnderUiState(
            preferences = AppPreferencesState(),
            accountSessionReady = true,
            requiresAccountLogin = true
        )

        assertEquals(PassAnderRoute.Login, initialAccountSessionRoute(state))
    }

    @Test
    fun `security-revoked session routes directly to account login`() {
        val state = PassAnderUiState(
            preferences = AppPreferencesState(
                activeUserId = "usr_security_revoked",
                accountReauthenticationRequired = true
            ),
            hasVaultInitialized = true,
            accountSessionReady = true,
            requiresAccountLogin = true
        )

        assertEquals(PassAnderRoute.Login, initialAccountSessionRoute(state))
    }
}

package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class ApiUrlMigrationTest {

    @Test
    fun `legacy hostname is migrated and normalized URL persists`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesStore(context)

        prefs.setApiBaseUrl("https://passander-api.workers.dev")
        assertEquals(
            BuildConfig.PASSANDER_API_BASE_URL,
            prefs.preferences.first().apiBaseUrl
        )

        prefs.setApiBaseUrl("passander.example.invalid/")
        assertEquals(
            "https://passander.example.invalid",
            prefs.preferences.first().apiBaseUrl
        )

        prefs.setApiBaseUrl("")
        assertEquals(
            BuildConfig.PASSANDER_API_BASE_URL,
            prefs.preferences.first().apiBaseUrl
        )

        val restartedPrefs = PreferencesStore(context)
        assertEquals(
            BuildConfig.PASSANDER_API_BASE_URL,
            restartedPrefs.preferences.first().apiBaseUrl
        )
    }
}

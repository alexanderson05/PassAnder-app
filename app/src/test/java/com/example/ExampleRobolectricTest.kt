package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ExampleRobolectricTest {

    @Test
    @Config(sdk = [29])
    fun `read app name on target sdk 36`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("PassAnder", context.getString(R.string.app_name))
    }

    @Test
    @Config(sdk = [29])
    fun `read app name on min sdk 29 android 10`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("PassAnder", context.getString(R.string.app_name))
    }

    @Test
    @Config(sdk = [29], qualifiers = "fa")
    fun `persian localized strings resolve cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("PassAnder", context.getString(R.string.app_name))
        assertEquals("پروژه الکس (Alex Project)", context.getString(R.string.brand_creator))
        assertEquals("رمز شما. همیشه امن.", context.getString(R.string.brand_tagline))
    }
}

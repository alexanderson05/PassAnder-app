package com.example

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.sync.SecurityNotificationPublisher
import com.example.domain.model.SecurityEventInfo
import com.example.notifications.FirebasePushConfiguration
import com.example.util.BiometricAuthHelper
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
  @Test
  fun useAppContext() {
    // Context of the app under test.
    val appContext = InstrumentationRegistry.getInstrumentation().targetContext
    assertEquals(BuildConfig.APPLICATION_ID, appContext.packageName)
  }

  @Test
  fun controlledSecurityNotificationPost() {
    val appContext = ApplicationProvider.getApplicationContext<android.content.Context>()
    val event = SecurityEventInfo(
      id = "controlled-device-verification",
      eventType = "VAULT_UNLOCKED",
      deviceId = "emulator",
      description = "Controlled notification verification",
      createdAt = System.currentTimeMillis(),
      deviceName = "Emulator",
      isRead = false,
      highPriority = false
    )
    assertTrue(SecurityNotificationPublisher.post(appContext, event))
  }

  @Test
  fun firebaseMessagingServiceIsRegisteredForBackgroundDelivery() {
    val appContext = InstrumentationRegistry.getInstrumentation().targetContext
    val intent = Intent("com.google.firebase.MESSAGING_EVENT").setPackage(appContext.packageName)
    val services = appContext.packageManager.queryIntentServices(intent, 0)
    assertTrue(
      services.any {
        it.serviceInfo.packageName == appContext.packageName &&
          it.serviceInfo.name == "com.example.notifications.PassAnderFirebaseMessagingService"
      }
    )
  }

  @Test
  fun firebaseDefaultAppUsesThePackagedPassAnderProject() {
    val appContext = InstrumentationRegistry.getInstrumentation().targetContext
    val firebaseApp = FirebaseApp.getInstance(FirebaseApp.DEFAULT_APP_NAME)
    assertEquals("passander-f85fd", firebaseApp.options.projectId)
    assertEquals(appContext.packageName, BuildConfig.APPLICATION_ID)
  }

  @Test
  fun firebaseMessagingCanObtainARegistrationToken() {
    val appContext = InstrumentationRegistry.getInstrumentation().targetContext
    FirebasePushConfiguration.initialize(appContext)
    val playServicesPresent = try {
      appContext.packageManager.getPackageInfo("com.google.android.gms", 0)
      true
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
      false
    }
    assumeTrue(
      "FCM token generation requires Google Play services on this emulator",
      playServicesPresent
    )
    val token = Tasks.await(FirebaseMessaging.getInstance().token, 60, TimeUnit.SECONDS)
    assertTrue(token.isNotBlank())
  }

  @Test
  fun emulatorBiometricReadinessIsUnenrolled() {
    val appContext = InstrumentationRegistry.getInstrumentation().targetContext
    val status = BiometricAuthHelper.getStrongBiometricAvailabilityStatus(appContext)
    assertEquals(
      BiometricAuthHelper.AvailabilityStatus.NONE_ENROLLED,
      status
    )
  }
}

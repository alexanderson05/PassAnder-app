package com.example

import androidx.biometric.BiometricManager
import com.example.util.BiometricAuthHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class BiometricAvailabilityTest {

    @Test
    fun `success maps to available`() {
        assertEquals(
            BiometricAuthHelper.AvailabilityStatus.AVAILABLE,
            BiometricAuthHelper.availabilityStatusFromCode(BiometricManager.BIOMETRIC_SUCCESS)
        )
    }

    @Test
    fun `missing hardware maps accurately`() {
        assertEquals(
            BiometricAuthHelper.AvailabilityStatus.NO_HARDWARE,
            BiometricAuthHelper.availabilityStatusFromCode(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE)
        )
    }

    @Test
    fun `unenrolled sensor maps accurately`() {
        assertEquals(
            BiometricAuthHelper.AvailabilityStatus.NONE_ENROLLED,
            BiometricAuthHelper.availabilityStatusFromCode(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED)
        )
    }

    @Test
    fun `security update requirement maps accurately`() {
        assertEquals(
            BiometricAuthHelper.AvailabilityStatus.SECURITY_UPDATE_REQUIRED,
            BiometricAuthHelper.availabilityStatusFromCode(BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED)
        )
    }

    @Test
    fun `unknown status maps to temporary unavailable`() {
        assertEquals(
            BiometricAuthHelper.AvailabilityStatus.TEMPORARY_UNAVAILABLE,
            BiometricAuthHelper.availabilityStatusFromCode(-999)
        )
    }
}

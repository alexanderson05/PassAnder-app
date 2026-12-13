package com.example.util

object NotificationPermissionPolicy {
    fun shouldShowFirstUseExplanation(
        sdkInt: Int,
        permissionGranted: Boolean,
        onboardingComplete: Boolean,
        accountSessionAvailable: Boolean
    ): Boolean = sdkInt >= 33 &&
        accountSessionAvailable &&
        !permissionGranted &&
        !onboardingComplete
}

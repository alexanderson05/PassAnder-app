package com.example.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.annotation.StringRes
import android.graphics.Bitmap
import android.os.Build
import android.os.PersistableBundle
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.crypto.SecureLogger
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.crypto.Cipher

/**
 * Copies sensitive secrets with EXTRA_IS_SENSITIVE (Android 13+) and scrubs the clipboard
 * after a 30-second countdown.
 */
class SecureClipboardManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private var clearJob: Job? = null

    private val _remainingSeconds = MutableStateFlow(0)
    val remainingSeconds: StateFlow<Int> = _remainingSeconds.asStateFlow()

    fun copySensitive(label: String, secretChars: CharArray, ttlSeconds: Int = 30) {
        val sequence: CharSequence = String(secretChars)
        try {
            copySensitive(label, sequence.toString(), ttlSeconds)
        } finally {
            secretChars.fill('\u0000')
        }
    }

    fun copySensitive(label: String, text: String, ttlSeconds: Int = 30) {
        val clip = ClipData.newPlainText(label, text).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        clipboard.setPrimaryClip(clip)

        clearJob?.cancel()
        clearJob = scope.launch {
            for (sec in ttlSeconds downTo 1) {
                _remainingSeconds.value = sec
                delay(1000L)
            }
            clearNow()
        }
    }

    fun clearNow() {
        clearJob?.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
        _remainingSeconds.value = 0
    }
}

object BiometricAuthHelper {

    enum class AvailabilityStatus {
        AVAILABLE,
        NO_HARDWARE,
        NONE_ENROLLED,
        SECURITY_UPDATE_REQUIRED,
        TEMPORARY_UNAVAILABLE
    }

    fun availabilityStatusFromCode(statusCode: Int): AvailabilityStatus =
        when (statusCode) {
            BiometricManager.BIOMETRIC_SUCCESS -> AvailabilityStatus.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> AvailabilityStatus.NO_HARDWARE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> AvailabilityStatus.NONE_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> AvailabilityStatus.SECURITY_UPDATE_REQUIRED
            else -> AvailabilityStatus.TEMPORARY_UNAVAILABLE
        }

    fun getStrongBiometricAvailabilityStatus(context: Context): AvailabilityStatus {
        val manager = BiometricManager.from(context)
        val statusCode = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        SecureLogger.d("Biometric", "canAuthenticate(BIOMETRIC_STRONG) returned $statusCode")
        return availabilityStatusFromCode(statusCode)
    }

    fun isStrongBiometricAvailable(context: Context): Boolean =
        getStrongBiometricAvailabilityStatus(context) == AvailabilityStatus.AVAILABLE

    @StringRes
    fun authenticationErrorMessageResource(errorCode: Int): Int =
        when (errorCode) {
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED -> R.string.biometric_auth_cancelled
            BiometricPrompt.ERROR_LOCKOUT -> R.string.biometric_auth_locked
            BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> R.string.biometric_auth_locked_permanent
            BiometricPrompt.ERROR_NO_BIOMETRICS,
            BiometricPrompt.ERROR_HW_NOT_PRESENT,
            BiometricPrompt.ERROR_HW_UNAVAILABLE -> R.string.biometric_unavailable_temporary
            else -> R.string.biometric_auth_error
        }

    fun availabilityMessage(context: Context, status: AvailabilityStatus): String =
        when (status) {
            AvailabilityStatus.AVAILABLE -> ""
            AvailabilityStatus.NO_HARDWARE ->
                "This device does not provide strong biometric authentication."
            AvailabilityStatus.NONE_ENROLLED ->
                "No biometric is enrolled. Add a fingerprint or face unlock in Android Settings."
            AvailabilityStatus.SECURITY_UPDATE_REQUIRED ->
                "A security update is required before biometrics can be used."
            AvailabilityStatus.TEMPORARY_UNAVAILABLE ->
                "Biometric authentication is temporarily unavailable."
        }

    fun authenticateWithCrypto(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        cipher: Cipher,
        onSuccess: (Cipher) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        val authCipher = result.cryptoObject?.cipher
                        if (authCipher != null) {
                            onSuccess(authCipher)
                        } else {
                            onError("Authenticated cipher unavailable")
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        onError(activity.getString(authenticationErrorMessageResource(errorCode)))
                    }

                    override fun onAuthenticationFailed() {
                        // System keeps the prompt open for retry.
                    }
                }
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButtonText(negativeButtonText)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build()

            prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
        } catch (e: Exception) {
            SecureLogger.e(
                "Biometric",
                "Biometric prompt could not start: ${e.javaClass.simpleName}: ${e.message.orEmpty()}"
            )
            onError(e.message?.takeIf { it.isNotBlank() }
                ?: "Biometric prompt could not start (${e.javaClass.simpleName})")
        }
    }
}

object QrCodeRenderer {

    fun renderQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                val color = if (matrix.get(x, y)) 0xFF07090D.toInt() else 0xFFFFFFFF.toInt()
                bitmap.setPixel(x, y, color)
            }
        }
        return bitmap
    }
}

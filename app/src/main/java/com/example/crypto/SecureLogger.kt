package com.example.crypto

import android.util.Log
import com.example.BuildConfig

/**
 * Redacts sensitive information and prevents accidental logging of credentials,
 * Master Passwords, VEKs, JWTs, or decrypted vault contents.
 * Release builds emit zero log output from SecureLogger.
 */
object SecureLogger {

    private const val PREFIX = "PassAnder"

    private val keyValueSecretRegex =
        Regex("(?i)\\b(password|passphrase|secret|token|refresh_?token|access_?token|vek|kek|key|authorization|verifier)\\b\\s*[:=]\\s*[^\\s,;}\"']+")
    private val jsonSecretRegex =
        Regex("(?i)\"(password|passphrase|secret|accessToken|refreshToken|accountAuthVerifier|totpCode|wrappedVekCiphertext|vekBase64)\"\\s*:\\s*\"[^\"]*\"")
    private val bearerHeaderRegex =
        Regex("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]{6,}")
    private val bearerJwtRegex =
        Regex("\\beyJ[A-Za-z0-9_-]{4,}\\.[A-Za-z0-9_-]{2,}\\.[A-Za-z0-9_-]{2,}")
    private val emailRegex =
        Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    fun d(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d("$PREFIX/$tag", sanitize(message))
        }
    }

    fun w(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.w("$PREFIX/$tag", sanitize(message))
        }
    }

    fun e(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.e("$PREFIX/$tag", sanitize(message))
        }
    }

    fun sanitize(input: String): String {
        return input
            .replace(jsonSecretRegex) { "\"${it.groupValues[1]}\":\"[REDACTED]\"" }
            .replace(keyValueSecretRegex) { "${it.groupValues[1]}=[REDACTED]" }
            .replace(bearerHeaderRegex, "Bearer [REDACTED_JWT]")
            .replace(bearerJwtRegex, "[REDACTED_JWT]")
            .replace(emailRegex, "[REDACTED_EMAIL]")
            .take(512)
    }
}

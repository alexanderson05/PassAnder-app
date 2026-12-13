package com.example.crypto

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

data class BiometricWrappedVek(
    val ciphertextBase64: String,
    val ivBase64: String,
    val aad: String
)

/**
 * Authenticated encryption boundary for locally stored secrets such as session tokens
 * and descriptive database metadata. Implementations must never fall back to plaintext.
 */
interface LocalDataProtector {
    fun protect(plaintext: ByteArray, aad: String): String
    fun unprotect(protectedPayload: String, aad: String): ByteArray
    fun deleteProtectionKey()
}

/**
 * Android Keystore-backed AES-256-GCM protector for tokens and Room metadata.
 * Fails closed on key invalidation or AEAD verification failure.
 */
class AndroidKeystoreDataProtector(
    private val keyAlias: String
) : LocalDataProtector {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val ENVELOPE_PREFIX = "enc:v1:"
        private const val GCM_TAG_BITS = 128
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun protect(plaintext: ByteArray, aad: String): String {
        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            }
        } catch (_: KeyPermanentlyInvalidatedException) {
            deleteProtectionKey()
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            }
        }
        cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
        val ciphertext = cipher.doFinal(plaintext)
        val ivB64 = PassAnderCryptoEngine.encodeBase64Url(cipher.iv)
        val ctB64 = PassAnderCryptoEngine.encodeBase64Url(ciphertext)
        return "$ENVELOPE_PREFIX$ivB64.$ctB64"
    }

    override fun unprotect(protectedPayload: String, aad: String): ByteArray {
        if (!protectedPayload.startsWith(ENVELOPE_PREFIX)) {
            throw ZeroKnowledgeException("Unprotected or malformed local token/metadata payload")
        }
        val body = protectedPayload.removePrefix(ENVELOPE_PREFIX)
        val parts = body.split('.')
        if (parts.size != 2) {
            throw ZeroKnowledgeException("Malformed protected payload structure")
        }
        val iv = PassAnderCryptoEngine.decodeBase64Url(parts[0])
        val ciphertext = PassAnderCryptoEngine.decodeBase64Url(parts[1])

        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = ks.getKey(keyAlias, null) as? SecretKey
            ?: throw ZeroKnowledgeException("Android Keystore protection key unavailable")

        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
            cipher.doFinal(ciphertext)
        } catch (e: KeyPermanentlyInvalidatedException) {
            deleteProtectionKey()
            throw ZeroKnowledgeException("Local protection key invalidated", e)
        } catch (e: Exception) {
            throw ZeroKnowledgeException("Local data integrity check failed", e)
        }
    }

    override fun deleteProtectionKey() {
        try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(keyAlias)) {
                ks.deleteEntry(keyAlias)
            }
        } catch (e: Exception) {
            SecureLogger.w("KeystoreProtector", "Failed deleting alias: ${e.javaClass.simpleName}")
        }
    }
}

/**
 * Pure JVM AES-256-GCM protector for Robolectric/unit tests where AndroidKeyStore hardware daemon
 * is not present, exercising authentic AEAD encryption, AAD binding, and key invalidation paths.
 */
class AesGcmLocalDataProtector(
    initialKey: ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }
) : LocalDataProtector {
    private var keyBytes: ByteArray? = initialKey.copyOf()

    fun rotateOrInvalidateKey(newKey: ByteArray? = null) {
        keyBytes?.fill(0)
        keyBytes = newKey?.copyOf()
    }

    override fun protect(plaintext: ByteArray, aad: String): String {
        val k = keyBytes ?: ByteArray(32).also {
            SecureRandom().nextBytes(it)
            keyBytes = it
        }
        val nonce = PassAnderCryptoEngine.generateNonce()
        val ct = PassAnderCryptoEngine.aesGcmEncrypt(
            key = k,
            nonce = nonce,
            plaintext = plaintext,
            aad = aad.toByteArray(StandardCharsets.UTF_8)
        )
        return "enc:v1:${PassAnderCryptoEngine.encodeBase64Url(nonce)}.${PassAnderCryptoEngine.encodeBase64Url(ct)}"
    }

    override fun unprotect(protectedPayload: String, aad: String): ByteArray {
        val k = keyBytes ?: throw ZeroKnowledgeException("Protection key deleted or invalidated")
        if (!protectedPayload.startsWith("enc:v1:")) {
            throw ZeroKnowledgeException("Unencrypted payload rejected")
        }
        val parts = protectedPayload.removePrefix("enc:v1:").split('.')
        if (parts.size != 2) throw ZeroKnowledgeException("Malformed protected payload")
        return try {
            PassAnderCryptoEngine.aesGcmDecrypt(
                key = k,
                nonce = PassAnderCryptoEngine.decodeBase64Url(parts[0]),
                ciphertext = PassAnderCryptoEngine.decodeBase64Url(parts[1]),
                aad = aad.toByteArray(StandardCharsets.UTF_8)
            )
        } catch (e: Exception) {
            throw ZeroKnowledgeException("AEAD verification failed", e)
        }
    }

    override fun deleteProtectionKey() {
        keyBytes?.fill(0)
        keyBytes = null
    }
}

/**
 * Protects device-bound key wrapping using Android Keystore (AES-256-GCM).
 * Biometrics authorize access to this local hardware-backed key; biometrics alone
 * are never claimed to replace the zero-knowledge Master Password root.
 */
class KeystoreManager {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_ALIAS_PREFIX = "passander_bio_vek_"

        fun expectedBiometricAad(userId: String): String = "passander:v1:bio:$userId"
    }

    private fun aliasFor(userId: String): String = "$KEY_ALIAS_PREFIX${userId.take(48)}"

    fun hasBiometricKey(userId: String): Boolean {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            ks.containsAlias(aliasFor(userId))
        } catch (_: Exception) {
            false
        }
    }

    fun isBiometricKeyHardwareBacked(userId: String): Boolean {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val key = ks.getKey(aliasFor(userId), null) as? SecretKey ?: return false
            val factory = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE)
            val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                info.securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT ||
                    info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
            } else {
                @Suppress("DEPRECATION")
                info.isInsideSecureHardware
            }
        } catch (_: Exception) {
            false
        }
    }

    fun deleteBiometricKey(userId: String) {
        try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val alias = aliasFor(userId)
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias)
            }
        } catch (e: Exception) {
            SecureLogger.w("KeystoreManager", "Failed to delete biometric key: ${e.javaClass.simpleName}")
        }
    }

    private fun getOrCreateKey(userId: String): SecretKey {
        val alias = aliasFor(userId)
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }

    fun createEncryptCipher(userId: String): Cipher {
        return try {
            val key = getOrCreateKey(userId)
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, key)
            }
        } catch (_: KeyPermanentlyInvalidatedException) {
            deleteBiometricKey(userId)
            val key = getOrCreateKey(userId)
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, key)
            }
        }
    }

    fun createDecryptCipher(userId: String, ivBase64: String): Cipher {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = ks.getKey(aliasFor(userId), null) as? SecretKey
            ?: throw ZeroKnowledgeException("Biometric Keystore key missing")
        val iv = PassAnderCryptoEngine.decodeBase64Url(ivBase64)
        return try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            deleteBiometricKey(userId)
            throw ZeroKnowledgeException("Biometric credentials changed on device; Master Password required", e)
        }
    }

    fun wrapVekWithAuthenticatedCipher(
        userId: String,
        vek: ByteArray,
        authenticatedCipher: Cipher
    ): BiometricWrappedVek {
        val aad = expectedBiometricAad(userId)
        authenticatedCipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
        val encrypted = authenticatedCipher.doFinal(vek)
        return BiometricWrappedVek(
            ciphertextBase64 = PassAnderCryptoEngine.encodeBase64Url(encrypted),
            ivBase64 = PassAnderCryptoEngine.encodeBase64Url(authenticatedCipher.iv),
            aad = aad
        )
    }

    fun unwrapVekWithAuthenticatedCipher(
        userId: String,
        wrapped: BiometricWrappedVek,
        authenticatedCipher: Cipher
    ): ByteArray {
        val expectedAad = expectedBiometricAad(userId)
        if (wrapped.aad != expectedAad) {
            throw ZeroKnowledgeException("Biometric key AAD verification failed")
        }
        authenticatedCipher.updateAAD(expectedAad.toByteArray(StandardCharsets.UTF_8))
        return authenticatedCipher.doFinal(
            PassAnderCryptoEngine.decodeBase64Url(wrapped.ciphertextBase64)
        )
    }
}

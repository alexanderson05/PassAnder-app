package com.example.crypto

import kotlinx.serialization.Serializable

@Serializable
data class KdfParams(
    val algorithm: String = "Argon2id",
    val version: Int = 1,
    val memoryKiB: Int = DEFAULT_MEMORY_KIB,
    val iterations: Int = DEFAULT_ITERATIONS,
    val parallelism: Int = DEFAULT_PARALLELISM,
    val outputLengthBytes: Int = 32
) {
    companion object {
        // Production defaults balanced for mobile Android 10+ devices (~250-450ms)
        const val DEFAULT_MEMORY_KIB = 32 * 1024 // 32 MiB
        const val DEFAULT_ITERATIONS = 3
        const val DEFAULT_PARALLELISM = 1

        // Fast test parameters for deterministic unit test execution
        fun forTesting() = KdfParams(
            memoryKiB = 4 * 1024,
            iterations = 2,
            parallelism = 1
        )
    }
}

@Serializable
data class EncryptedEnvelope(
    val version: Int = CURRENT_FORMAT_VERSION,
    val algorithm: String = ALGORITHM_AES_256_GCM,
    val recordSalt: String,
    val nonce: String,
    val ciphertext: String,
    val aad: String
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
        const val ALGORITHM_AES_256_GCM = "AES-256-GCM"
    }
}

@Serializable
data class WrappedVaultKeyBundle(
    val version: Int = 1,
    val vaultId: String,
    val vaultSalt: String,
    val kdfParams: KdfParams,
    val nonce: String,
    val wrappedVekCiphertext: String,
    val aad: String,
    val keyVersion: Int = 1
)

@Serializable
data class QrPairingRequest(
    val version: Int = 1,
    val pairingId: String,
    val targetDeviceId: String,
    val targetDeviceName: String,
    val ephemeralPublicKey: String,
    val pairingNonce: String,
    val expiresAtEpochMs: Long
)

@Serializable
data class QrPairingEncryptedBundle(
    val version: Int = 1,
    val pairingId: String,
    val targetDeviceId: String,
    val approverEphemeralPublicKey: String,
    val nonce: String,
    val ciphertext: String,
    val aad: String,
    val expiresAtEpochMs: Long = 0L
)

class ZeroKnowledgeException(message: String, cause: Throwable? = null) :
    SecurityException(message, cause)

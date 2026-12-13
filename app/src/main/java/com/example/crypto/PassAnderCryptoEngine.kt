package com.example.crypto

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EphemeralX25519KeyPair(
    val privateKeyBytes: ByteArray,
    val publicKeyBytes: ByteArray
) {
    fun publicKeyBase64(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(publicKeyBytes)

    fun wipe() {
        privateKeyBytes.fill(0)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EphemeralX25519KeyPair) return false
        return privateKeyBytes.contentEquals(other.privateKeyBytes) &&
            publicKeyBytes.contentEquals(other.publicKeyBytes)
    }

    override fun hashCode(): Int {
        var result = privateKeyBytes.contentHashCode()
        result = 31 * result + publicKeyBytes.contentHashCode()
        return result
    }
}

@kotlinx.serialization.Serializable
data class QrPairingTransferPayload(
    val vekBase64: String,
    val wrappedVaultKeyBundle: WrappedVaultKeyBundle
)

object PassAnderCryptoEngine {

    private const val AES_ALGORITHM = "AES"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_NONCE_BYTES = 12
    private const val SALT_BYTES = 32
    private const val RECORD_SALT_BYTES = 16
    private const val VEK_BYTES = 32

    private val secureRandom = SecureRandom()
    private val json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
    }

    fun generateRandomBytes(length: Int): ByteArray {
        require(length > 0) { "Length must be positive" }
        return ByteArray(length).also { secureRandom.nextBytes(it) }
    }

    fun generateSalt(): ByteArray = generateRandomBytes(SALT_BYTES)

    fun generateNonce(): ByteArray = generateRandomBytes(GCM_NONCE_BYTES)

    fun generateVaultEncryptionKey(): ByteArray = generateRandomBytes(VEK_BYTES)

    fun encodeBase64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun decodeBase64Url(encoded: String): ByteArray =
        Base64.getUrlDecoder().decode(encoded)

    /**
     * Derives a 256-bit Key Encryption Key (KEK) from the user's Master Password using Argon2id.
     */
    fun deriveKekArgon2id(
        masterPassword: CharArray,
        salt: ByteArray,
        params: KdfParams = KdfParams()
    ): ByteArray {
        if (masterPassword.isEmpty()) {
            throw ZeroKnowledgeException("Master Password must not be empty")
        }
        require(salt.size >= 16) { "Salt must be at least 16 bytes" }

        val passwordBytes = charsToUtf8Bytes(masterPassword)
        return try {
            val builder = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withSalt(salt)
                .withMemoryAsKB(params.memoryKiB)
                .withIterations(params.iterations)
                .withParallelism(params.parallelism)

            val generator = Argon2BytesGenerator()
            generator.init(builder.build())
            ByteArray(params.outputLengthBytes).also { out ->
                generator.generateBytes(passwordBytes, out)
            }
        } finally {
            passwordBytes.fill(0)
        }
    }

    /**
     * Domain-separated key derivation using HKDF-SHA-256 (RFC 5869).
     */
    fun hkdfSha256(
        inputKeyMaterial: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        outputLength: Int = 32
    ): ByteArray {
        val generator = HKDFBytesGenerator(SHA256Digest())
        generator.init(HKDFParameters(inputKeyMaterial, salt, info))
        return ByteArray(outputLength).also { out ->
            generator.generateBytes(out, 0, outputLength)
        }
    }

    /**
     * Wraps the random Vault Encryption Key (VEK) with a KEK derived from the Master Password.
     * Changing the Master Password only re-wraps the VEK without re-encrypting vault records.
     */
    fun wrapVekWithMasterPassword(
        vek: ByteArray,
        masterPassword: CharArray,
        vaultId: String,
        kdfParams: KdfParams = KdfParams(),
        keyVersion: Int = 1
    ): WrappedVaultKeyBundle {
        require(vek.size == VEK_BYTES) { "VEK must be 32 bytes" }
        val vaultSalt = generateSalt()
        val kek = deriveKekArgon2id(masterPassword, vaultSalt, kdfParams)
        val wrapKey = hkdfSha256(
            inputKeyMaterial = kek,
            salt = vaultSalt,
            info = "passander:v1:vek-wrap".toByteArray(StandardCharsets.UTF_8)
        )
        val nonce = generateNonce()
        val aadString = "passander:v1:vek:$vaultId:kv$keyVersion"

        return try {
            val ciphertext = aesGcmEncrypt(
                key = wrapKey,
                nonce = nonce,
                plaintext = vek,
                aad = aadString.toByteArray(StandardCharsets.UTF_8)
            )
            WrappedVaultKeyBundle(
                version = 1,
                vaultId = vaultId,
                vaultSalt = encodeBase64Url(vaultSalt),
                kdfParams = kdfParams,
                nonce = encodeBase64Url(nonce),
                wrappedVekCiphertext = encodeBase64Url(ciphertext),
                aad = aadString,
                keyVersion = keyVersion
            )
        } finally {
            wipeBytes(kek, wrapKey)
        }
    }

    /**
     * Unwraps the VEK using the Master Password. Throws ZeroKnowledgeException on wrong password
     * or tampered ciphertext/AAD.
     */
    fun unwrapVekWithMasterPassword(
        bundle: WrappedVaultKeyBundle,
        masterPassword: CharArray
    ): ByteArray {
        if (bundle.version != 1) {
            throw ZeroKnowledgeException("Unsupported wrapped key version: ${bundle.version}")
        }
        val expectedAad = "passander:v1:vek:${bundle.vaultId}:kv${bundle.keyVersion}"
        if (bundle.aad != expectedAad) {
            throw ZeroKnowledgeException("Wrapped key AAD mismatch")
        }
        val vaultSalt = decodeBase64Url(bundle.vaultSalt)
        val nonce = decodeBase64Url(bundle.nonce)
        val ciphertext = decodeBase64Url(bundle.wrappedVekCiphertext)

        val kek = deriveKekArgon2id(masterPassword, vaultSalt, bundle.kdfParams)
        val wrapKey = hkdfSha256(
            inputKeyMaterial = kek,
            salt = vaultSalt,
            info = "passander:v1:vek-wrap".toByteArray(StandardCharsets.UTF_8)
        )
        return try {
            val vek = aesGcmDecrypt(
                key = wrapKey,
                nonce = nonce,
                ciphertext = ciphertext,
                aad = bundle.aad.toByteArray(StandardCharsets.UTF_8)
            )
            if (vek.size != VEK_BYTES) {
                throw ZeroKnowledgeException("Invalid unwrapped VEK size")
            }
            vek
        } catch (e: GeneralSecurityException) {
            throw ZeroKnowledgeException("Master Password verification or AEAD tag check failed", e)
        } finally {
            wipeBytes(kek, wrapKey)
        }
    }

    /**
     * Re-wraps the existing VEK under a new Master Password and fresh Argon2id salt.
     */
    fun rewrapVekWithNewMasterPassword(
        existingBundle: WrappedVaultKeyBundle,
        oldMasterPassword: CharArray,
        newMasterPassword: CharArray,
        newParams: KdfParams = existingBundle.kdfParams
    ): WrappedVaultKeyBundle {
        val vek = unwrapVekWithMasterPassword(existingBundle, oldMasterPassword)
        return try {
            wrapVekWithMasterPassword(
                vek = vek,
                masterPassword = newMasterPassword,
                vaultId = existingBundle.vaultId,
                kdfParams = newParams,
                keyVersion = existingBundle.keyVersion + 1
            )
        } finally {
            wipeBytes(vek)
        }
    }

    /**
     * Encrypts a vault entry using a per-record HKDF-SHA-256 subkey and AES-256-GCM with unique nonce.
     */
    fun encryptPayload(
        vek: ByteArray,
        entryId: String,
        recordVersion: Int,
        plaintextBytes: ByteArray
    ): EncryptedEnvelope {
        require(vek.size == VEK_BYTES) { "VEK must be 32 bytes" }
        val recordSalt = generateRandomBytes(RECORD_SALT_BYTES)
        val recordKey = hkdfSha256(
            inputKeyMaterial = vek,
            salt = recordSalt,
            info = "passander:v1:entry".toByteArray(StandardCharsets.UTF_8)
        )
        val nonce = generateNonce()
        val aad = "passander:v1:entry:$entryId:v$recordVersion"

        return try {
            val ciphertext = aesGcmEncrypt(
                key = recordKey,
                nonce = nonce,
                plaintext = plaintextBytes,
                aad = aad.toByteArray(StandardCharsets.UTF_8)
            )
            EncryptedEnvelope(
                version = EncryptedEnvelope.CURRENT_FORMAT_VERSION,
                algorithm = EncryptedEnvelope.ALGORITHM_AES_256_GCM,
                recordSalt = encodeBase64Url(recordSalt),
                nonce = encodeBase64Url(nonce),
                ciphertext = encodeBase64Url(ciphertext),
                aad = aad
            )
        } finally {
            wipeBytes(recordKey)
        }
    }

    /**
     * Decrypts and verifies authentication tag + bound AAD for a vault entry.
     */
    fun decryptPayload(
        vek: ByteArray,
        envelope: EncryptedEnvelope,
        expectedEntryId: String,
        expectedVersion: Int
    ): ByteArray {
        require(vek.size == VEK_BYTES) { "VEK must be 32 bytes" }
        if (envelope.version != EncryptedEnvelope.CURRENT_FORMAT_VERSION) {
            throw ZeroKnowledgeException("Unsupported envelope version: ${envelope.version}")
        }
        if (envelope.algorithm != EncryptedEnvelope.ALGORITHM_AES_256_GCM) {
            throw ZeroKnowledgeException("Unsupported algorithm: ${envelope.algorithm}")
        }
        val expectedAad = "passander:v1:entry:$expectedEntryId:v$expectedVersion"
        if (envelope.aad != expectedAad) {
            throw ZeroKnowledgeException("Record AAD verification failed")
        }

        val recordSalt = decodeBase64Url(envelope.recordSalt)
        val nonce = decodeBase64Url(envelope.nonce)
        val ciphertext = decodeBase64Url(envelope.ciphertext)

        val recordKey = hkdfSha256(
            inputKeyMaterial = vek,
            salt = recordSalt,
            info = "passander:v1:entry".toByteArray(StandardCharsets.UTF_8)
        )
        return try {
            aesGcmDecrypt(
                key = recordKey,
                nonce = nonce,
                ciphertext = ciphertext,
                aad = envelope.aad.toByteArray(StandardCharsets.UTF_8)
            )
        } catch (e: GeneralSecurityException) {
            throw ZeroKnowledgeException("Ciphertext authentication failed", e)
        } finally {
            wipeBytes(recordKey)
        }
    }

    /**
     * Generates an ephemeral X25519 keypair for zero-knowledge QR device pairing.
     */
    fun generateX25519KeyPair(): EphemeralX25519KeyPair {
        val privateKey = X25519PrivateKeyParameters(secureRandom)
        val publicKey = privateKey.generatePublicKey()
        return EphemeralX25519KeyPair(
            privateKeyBytes = privateKey.encoded,
            publicKeyBytes = publicKey.encoded
        )
    }

    /**
     * Approving (already-unlocked) device encrypts the VEK + key bundle for the target device
     * using X25519 ECDH + HKDF-SHA-256 + AES-256-GCM, binding pairingId, targetDeviceId,
     * expiration timestamp, and pairing nonce into HKDF info and AAD.
     */
    fun encryptVekForQrPairing(
        vek: ByteArray,
        wrappedVaultKeyBundle: WrappedVaultKeyBundle,
        pairingRequest: QrPairingRequest,
        nowMillis: Long = System.currentTimeMillis()
    ): QrPairingEncryptedBundle {
        require(vek.size == VEK_BYTES) { "VEK must be 32 bytes" }
        if (pairingRequest.expiresAtEpochMs <= nowMillis) {
            throw ZeroKnowledgeException("QR pairing request has expired")
        }
        val approverKeyPair = generateX25519KeyPair()
        val sharedSecret = ByteArray(32)
        var pairingKey: ByteArray? = null

        return try {
            val privParams = X25519PrivateKeyParameters(approverKeyPair.privateKeyBytes, 0)
            val targetPubBytes = decodeBase64Url(pairingRequest.ephemeralPublicKey)
            val targetPubParams = X25519PublicKeyParameters(targetPubBytes, 0)

            val agreement = X25519Agreement()
            agreement.init(privParams)
            agreement.calculateAgreement(targetPubParams, sharedSecret, 0)

            val pairingSalt = decodeBase64Url(pairingRequest.pairingNonce)
            val aad = buildQrPairingAad(
                pairingId = pairingRequest.pairingId,
                targetDeviceId = pairingRequest.targetDeviceId,
                expiresAtEpochMs = pairingRequest.expiresAtEpochMs,
                pairingNonce = pairingRequest.pairingNonce
            )
            pairingKey = hkdfSha256(
                inputKeyMaterial = sharedSecret,
                salt = pairingSalt,
                info = aad.toByteArray(StandardCharsets.UTF_8)
            )

            val transferPayload = QrPairingTransferPayload(
                vekBase64 = encodeBase64Url(vek),
                wrappedVaultKeyBundle = wrappedVaultKeyBundle
            )
            val plaintext = json.encodeToString(transferPayload).toByteArray(StandardCharsets.UTF_8)
            val nonce = generateNonce()
            val ciphertext = aesGcmEncrypt(
                key = pairingKey,
                nonce = nonce,
                plaintext = plaintext,
                aad = aad.toByteArray(StandardCharsets.UTF_8)
            )
            plaintext.fill(0)

            QrPairingEncryptedBundle(
                version = 1,
                pairingId = pairingRequest.pairingId,
                targetDeviceId = pairingRequest.targetDeviceId,
                approverEphemeralPublicKey = approverKeyPair.publicKeyBase64(),
                nonce = encodeBase64Url(nonce),
                ciphertext = encodeBase64Url(ciphertext),
                aad = aad,
                expiresAtEpochMs = pairingRequest.expiresAtEpochMs
            )
        } finally {
            approverKeyPair.wipe()
            wipeBytes(sharedSecret, pairingKey)
        }
    }

    /**
     * New device decrypts the VEK + key bundle received from the approving device,
     * rejecting expired, replayed, or device-mismatched pairing bundles.
     */
    fun decryptVekFromQrPairing(
        encryptedBundle: QrPairingEncryptedBundle,
        myPrivateKeyBytes: ByteArray,
        pairingNonceBase64: String,
        myDeviceId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<ByteArray, WrappedVaultKeyBundle> {
        if (encryptedBundle.targetDeviceId != myDeviceId) {
            throw ZeroKnowledgeException("Pairing bundle target device mismatch")
        }
        if (encryptedBundle.expiresAtEpochMs <= nowMillis) {
            throw ZeroKnowledgeException("Pairing bundle has expired")
        }
        val expectedAad = buildQrPairingAad(
            pairingId = encryptedBundle.pairingId,
            targetDeviceId = myDeviceId,
            expiresAtEpochMs = encryptedBundle.expiresAtEpochMs,
            pairingNonce = pairingNonceBase64
        )
        if (encryptedBundle.aad != expectedAad) {
            throw ZeroKnowledgeException("Pairing bundle AAD mismatch")
        }

        val sharedSecret = ByteArray(32)
        var pairingKey: ByteArray? = null
        var plaintext: ByteArray? = null
        return try {
            val privParams = X25519PrivateKeyParameters(myPrivateKeyBytes, 0)
            val approverPubParams =
                X25519PublicKeyParameters(decodeBase64Url(encryptedBundle.approverEphemeralPublicKey), 0)

            val agreement = X25519Agreement()
            agreement.init(privParams)
            agreement.calculateAgreement(approverPubParams, sharedSecret, 0)

            val pairingSalt = decodeBase64Url(pairingNonceBase64)
            pairingKey = hkdfSha256(
                inputKeyMaterial = sharedSecret,
                salt = pairingSalt,
                info = expectedAad.toByteArray(StandardCharsets.UTF_8)
            )

            plaintext = aesGcmDecrypt(
                key = pairingKey,
                nonce = decodeBase64Url(encryptedBundle.nonce),
                ciphertext = decodeBase64Url(encryptedBundle.ciphertext),
                aad = expectedAad.toByteArray(StandardCharsets.UTF_8)
            )
            val transfer = json.decodeFromString<QrPairingTransferPayload>(
                String(plaintext, StandardCharsets.UTF_8)
            )
            val vek = decodeBase64Url(transfer.vekBase64)
            if (vek.size != VEK_BYTES) {
                throw ZeroKnowledgeException("Invalid paired VEK length")
            }
            vek to transfer.wrappedVaultKeyBundle
        } catch (e: GeneralSecurityException) {
            throw ZeroKnowledgeException("QR pairing decryption failed", e)
        } finally {
            wipeBytes(sharedSecret, pairingKey, plaintext)
        }
    }

    private fun buildQrPairingAad(
        pairingId: String,
        targetDeviceId: String,
        expiresAtEpochMs: Long,
        pairingNonce: String
    ): String = "passander:v1:qr-pair:$pairingId:$targetDeviceId:$expiresAtEpochMs:$pairingNonce"

    /**
     * Domain-separated client pre-hash for Account Password authentication with Cloudflare.
     * Ensures the raw Account Password never leaves the client and is completely decoupled from Master Password.
     */
    fun deriveAccountAuthVerifier(email: String, accountPassword: CharArray): String {
        val normalizedEmail = email.trim().lowercase()
        val domainSalt = ("passander:v1:account-auth:$normalizedEmail").toByteArray(StandardCharsets.UTF_8)
        val derived = deriveKekArgon2id(
            masterPassword = accountPassword,
            salt = domainSalt.let {
                // Hash domain string into deterministic 32-byte salt
                java.security.MessageDigest.getInstance("SHA-256").digest(it)
            },
            params = KdfParams(memoryKiB = 16 * 1024, iterations = 2, parallelism = 1)
        )
        return try {
            encodeBase64Url(derived)
        } finally {
            wipeBytes(derived)
        }
    }

    /**
     * RFC 6238 TOTP code generator for testing and verification workflows.
     */
    fun generateTotpCode(base32Secret: String, timeMillis: Long = System.currentTimeMillis()): String {
        val keyBytes = decodeBase32(base32Secret)
        val counter = timeMillis / 30_000L
        val counterBytes = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
        val hash = mac.doFinal(counterBytes)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % 1_000_000
        return otp.toString().padStart(6, '0')
    }

    private fun decodeBase32(input: String): ByteArray {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = input.uppercase().replace("=", "").replace(" ", "")
        var buffer = 0
        var bitsLeft = 0
        val out = ArrayList<Byte>()
        for (c in clean) {
            val valIndex = alphabet.indexOf(c)
            if (valIndex < 0) continue
            buffer = (buffer shl 5) or valIndex
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }

    fun aesGcmEncrypt(
        key: ByteArray,
        nonce: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray
    ): ByteArray {
        require(nonce.size == GCM_NONCE_BYTES) { "GCM nonce must be 12 bytes" }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val keySpec = SecretKeySpec(key, AES_ALGORITHM)
        val gcmSpec = GCMParameterSpec(GCM_TAG_BITS, nonce)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, gcmSpec)
        cipher.updateAAD(aad)
        return cipher.doFinal(plaintext)
    }

    fun aesGcmDecrypt(
        key: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
        aad: ByteArray
    ): ByteArray {
        require(nonce.size == GCM_NONCE_BYTES) { "GCM nonce must be 12 bytes" }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val keySpec = SecretKeySpec(key, AES_ALGORITHM)
        val gcmSpec = GCMParameterSpec(GCM_TAG_BITS, nonce)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec)
        cipher.updateAAD(aad)
        return cipher.doFinal(ciphertext)
    }

    fun charsToUtf8Bytes(chars: CharArray): ByteArray {
        val byteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        return ByteArray(byteBuffer.remaining()).also {
            byteBuffer.get(it)
            if (byteBuffer.hasArray()) {
                byteBuffer.array().fill(0)
            }
        }
    }

    fun wipeBytes(vararg arrays: ByteArray?) {
        arrays.forEach { it?.fill(0) }
    }

    fun wipeChars(chars: CharArray?) {
        chars?.fill('\u0000')
    }
}

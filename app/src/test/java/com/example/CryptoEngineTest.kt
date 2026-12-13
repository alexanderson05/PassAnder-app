package com.example

import com.example.crypto.KdfParams
import com.example.crypto.PassAnderCryptoEngine
import com.example.crypto.QrPairingRequest
import com.example.crypto.ZeroKnowledgeException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class CryptoEngineTest {

    private val fastTestKdf = KdfParams(
        memoryKiB = 4096,
        iterations = 1,
        parallelism = 1,
        outputLengthBytes = 32
    )

    @Test
    fun `wrap and unwrap VEK succeeds with valid master password and fails on wrong password`() {
        val vek = PassAnderCryptoEngine.generateVaultEncryptionKey()
        val master = "Obsidian#Vault!94".toCharArray()
        val wrong = "Wrong#Password!94".toCharArray()

        val bundle = PassAnderCryptoEngine.wrapVekWithMasterPassword(
            vek = vek,
            masterPassword = master,
            vaultId = "vault_test_1",
            kdfParams = fastTestKdf
        )

        val unwrapped = PassAnderCryptoEngine.unwrapVekWithMasterPassword(bundle, master)
        assertArrayEquals(vek, unwrapped)

        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.unwrapVekWithMasterPassword(bundle, wrong)
        }
    }

    @Test
    fun `master password rotation rewraps VEK without reencrypting vault entries`() {
        val vek = PassAnderCryptoEngine.generateVaultEncryptionKey()
        val oldMaster = "OldMasterPass!2026".toCharArray()
        val newMaster = "NewMasterPass!2026".toCharArray()

        val initialBundle = PassAnderCryptoEngine.wrapVekWithMasterPassword(
            vek = vek,
            masterPassword = oldMaster,
            vaultId = "vault_rotate",
            kdfParams = fastTestKdf
        )

        val secretPlaintext = """{"title":"Prod SSH","secret":"S3cr3t-Key-Value"}"""
            .toByteArray(StandardCharsets.UTF_8)
        val encryptedEntry = PassAnderCryptoEngine.encryptPayload(
            vek = vek,
            entryId = "entry_ssh_1",
            recordVersion = 1,
            plaintextBytes = secretPlaintext
        )

        val rotatedBundle = PassAnderCryptoEngine.rewrapVekWithNewMasterPassword(
            existingBundle = initialBundle,
            oldMasterPassword = oldMaster,
            newMasterPassword = newMaster,
            newParams = fastTestKdf
        )

        assertEquals(2, rotatedBundle.keyVersion)
        assertNotEquals(initialBundle.vaultSalt, rotatedBundle.vaultSalt)

        // Old password must no longer unwrap the rotated bundle
        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.unwrapVekWithMasterPassword(rotatedBundle, oldMaster)
        }

        // New password unwraps identical VEK and decrypts previously encrypted record directly
        val unwrappedVek = PassAnderCryptoEngine.unwrapVekWithMasterPassword(rotatedBundle, newMaster)
        assertArrayEquals(vek, unwrappedVek)

        val decryptedBytes = PassAnderCryptoEngine.decryptPayload(
            vek = unwrappedVek,
            envelope = encryptedEntry,
            expectedEntryId = "entry_ssh_1",
            expectedVersion = 1
        )
        assertArrayEquals(secretPlaintext, decryptedBytes)
    }

    @Test
    fun `aes gcm rejects tampered ciphertext and AAD record transplant`() {
        val vek = PassAnderCryptoEngine.generateVaultEncryptionKey()
        val plaintext = "Sensitive Persian متن محرمانه & Token #99".toByteArray(StandardCharsets.UTF_8)

        val envelope = PassAnderCryptoEngine.encryptPayload(
            vek = vek,
            entryId = "entry_alpha",
            recordVersion = 3,
            plaintextBytes = plaintext
        )

        // Ensure ciphertext & envelope contain no plaintext leak
        assertFalse(envelope.ciphertext.contains("Sensitive"))
        assertFalse(envelope.aad.contains("Sensitive"))

        // Roundtrip succeeds with exact AAD context
        val decrypted = PassAnderCryptoEngine.decryptPayload(vek, envelope, "entry_alpha", 3)
        assertArrayEquals(plaintext, decrypted)

        // Transplanting ciphertext to a different entryId or version fails AAD verification
        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.decryptPayload(vek, envelope, "entry_beta", 3)
        }
        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.decryptPayload(vek, envelope, "entry_alpha", 4)
        }

        // Modifying ciphertext fails GCM auth tag check
        val ctBytes = PassAnderCryptoEngine.decodeBase64Url(envelope.ciphertext)
        ctBytes[0] = (ctBytes[0].toInt() xor 0xFF).toByte()
        val tampered = envelope.copy(ciphertext = PassAnderCryptoEngine.encodeBase64Url(ctBytes))
        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.decryptPayload(vek, tampered, "entry_alpha", 3)
        }
    }

    @Test
    fun `encryptPayload produces unique nonces and salts on every invocation`() {
        val vek = PassAnderCryptoEngine.generateVaultEncryptionKey()
        val pt = "identical-secret".toByteArray(StandardCharsets.UTF_8)
        val nonces = mutableSetOf<String>()
        val salts = mutableSetOf<String>()
        val ciphertexts = mutableSetOf<String>()

        repeat(20) { i ->
            val env = PassAnderCryptoEngine.encryptPayload(vek, "entry_$i", 1, pt)
            nonces += env.nonce
            salts += env.recordSalt
            ciphertexts += env.ciphertext
        }

        assertEquals(20, nonces.size)
        assertEquals(20, salts.size)
        assertEquals(20, ciphertexts.size)
    }

    @Test
    fun `ephemeral X25519 QR pairing transfers VEK only to intended target device`() {
        val vek = PassAnderCryptoEngine.generateVaultEncryptionKey()
        val master = "MasterPairingKey#2026".toCharArray()
        val bundle = PassAnderCryptoEngine.wrapVekWithMasterPassword(
            vek = vek,
            masterPassword = master,
            vaultId = "vault_pair",
            kdfParams = fastTestKdf
        )

        val targetKeyPair = PassAnderCryptoEngine.generateX25519KeyPair()
        val attackerKeyPair = PassAnderCryptoEngine.generateX25519KeyPair()
        val nonce = PassAnderCryptoEngine.encodeBase64Url(PassAnderCryptoEngine.generateRandomBytes(16))

        val request = QrPairingRequest(
            version = 1,
            pairingId = "pair_101",
            targetDeviceId = "dev_target",
            targetDeviceName = "Pixel Tablet",
            ephemeralPublicKey = targetKeyPair.publicKeyBase64(),
            pairingNonce = nonce,
            expiresAtEpochMs = System.currentTimeMillis() + 60_000L
        )

        val encryptedTransfer = PassAnderCryptoEngine.encryptVekForQrPairing(
            vek = vek,
            wrappedVaultKeyBundle = bundle,
            pairingRequest = request
        )

        val (pairedVek, pairedBundle) = PassAnderCryptoEngine.decryptVekFromQrPairing(
            encryptedBundle = encryptedTransfer,
            myPrivateKeyBytes = targetKeyPair.privateKeyBytes,
            pairingNonceBase64 = nonce,
            myDeviceId = "dev_target"
        )
        assertArrayEquals(vek, pairedVek)
        assertEquals(bundle.vaultId, pairedBundle.vaultId)

        // Wrong device ID fails
        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.decryptVekFromQrPairing(
                encryptedBundle = encryptedTransfer,
                myPrivateKeyBytes = targetKeyPair.privateKeyBytes,
                pairingNonceBase64 = nonce,
                myDeviceId = "dev_other"
            )
        }

        // Wrong ephemeral private key fails
        assertThrows(ZeroKnowledgeException::class.java) {
            PassAnderCryptoEngine.decryptVekFromQrPairing(
                encryptedBundle = encryptedTransfer,
                myPrivateKeyBytes = attackerKeyPair.privateKeyBytes,
                pairingNonceBase64 = nonce,
                myDeviceId = "dev_target"
            )
        }
    }

    @Test
    fun `account auth verifier is deterministic and domain separated per email`() {
        val v1 = PassAnderCryptoEngine.deriveAccountAuthVerifier("User@Example.com", "AccountPass!1".toCharArray())
        val v2 = PassAnderCryptoEngine.deriveAccountAuthVerifier("user@example.com ", "AccountPass!1".toCharArray())
        val v3 = PassAnderCryptoEngine.deriveAccountAuthVerifier("other@example.com", "AccountPass!1".toCharArray())

        assertEquals(v1, v2)
        assertNotEquals(v1, v3)
        assertTrue(v1.length >= 32)
    }

    @Test
    fun `rfc 6238 totp produces valid 6 digit codes`() {
        // Test vector from RFC 6238 / Google Authenticator standard Base32 secret
        val codeAt59s = PassAnderCryptoEngine.generateTotpCode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", 59_000L)
        assertEquals("287082", codeAt59s)
    }
}

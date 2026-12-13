package com.example.domain.audit

import com.example.crypto.PassAnderCryptoEngine
import com.example.domain.model.AuditFinding
import com.example.domain.model.AuditReason
import com.example.domain.model.EntryType
import com.example.domain.model.SecurityAuditReport
import com.example.domain.model.VaultEntry
import com.example.domain.model.VaultEntryPayload
import java.security.MessageDigest

/**
 * Evaluates password strength, duplicate reuse, and age strictly on-device.
 * Never transmits passwords or hashes to external checking services.
 */
object LocalSecurityAuditor {

    private const val OUTDATED_THRESHOLD_MS = 180L * 24L * 60L * 60L * 1000L

    private val commonWeakPatterns = setOf(
        "password", "123456", "12345678", "qwerty", "admin", "letmein",
        "welcome", "passander", "111111", "abc123", "iloveyou", "000000"
    )

    fun analyze(entries: List<VaultEntry>, nowMillis: Long = System.currentTimeMillis()): SecurityAuditReport {
        val secretEntries = entries.filter {
            it.secret.isNotBlank() && it.entryType != EntryType.SENSITIVE_NOTE
        }

        val weak = mutableListOf<AuditFinding>()
        val outdated = mutableListOf<AuditFinding>()
        val hashBuckets = LinkedHashMap<String, MutableList<AuditFinding>>()

        for (entry in secretEntries) {
            val chars = entry.secret.toCharArray()
            try {
                if (isWeakPasswordChars(chars)) {
                    weak += AuditFinding(entry.id, entry.title, AuditReason.WEAK_PASSWORD)
                }
                if (nowMillis - entry.passwordUpdatedAt > OUTDATED_THRESHOLD_MS) {
                    outdated += AuditFinding(entry.id, entry.title, AuditReason.OUTDATED_PASSWORD)
                }
                val digest = sha256HexChars(chars)
                hashBuckets.getOrPut(digest) { mutableListOf() }
                    .add(AuditFinding(entry.id, entry.title, AuditReason.DUPLICATE_PASSWORD))
            } finally {
                chars.fill('\u0000')
            }
        }

        val duplicateGroups = hashBuckets.values.filter { it.size > 1 }.map { it.toList() }

        val score = computeScore(
            total = secretEntries.size,
            weakCount = weak.size,
            duplicateEntryCount = duplicateGroups.sumOf { it.size },
            outdatedCount = outdated.size
        )

        return SecurityAuditReport(
            totalChecked = secretEntries.size,
            score = score,
            weakEntries = weak,
            duplicateGroups = duplicateGroups,
            outdatedEntries = outdated
        )
    }

    fun analyzePayloads(
        payloads: List<VaultEntryPayload>,
        nowMillis: Long = System.currentTimeMillis()
    ): SecurityAuditReport {
        val secretPayloads = payloads.filter {
            it.secret.isNotBlank() && it.entryType != EntryType.SENSITIVE_NOTE
        }

        val weak = mutableListOf<AuditFinding>()
        val outdated = mutableListOf<AuditFinding>()
        val hashBuckets = LinkedHashMap<String, MutableList<AuditFinding>>()

        for (payload in secretPayloads) {
            val chars = payload.secret.toCharArray()
            try {
                if (isWeakPasswordChars(chars)) {
                    weak += AuditFinding(payload.id, payload.title, AuditReason.WEAK_PASSWORD)
                }
                if (nowMillis - payload.passwordUpdatedAt > OUTDATED_THRESHOLD_MS) {
                    outdated += AuditFinding(payload.id, payload.title, AuditReason.OUTDATED_PASSWORD)
                }
                val digest = sha256HexChars(chars)
                hashBuckets.getOrPut(digest) { mutableListOf() }
                    .add(AuditFinding(payload.id, payload.title, AuditReason.DUPLICATE_PASSWORD))
            } finally {
                chars.fill('\u0000')
            }
        }

        val duplicateGroups = hashBuckets.values.filter { it.size > 1 }.map { it.toList() }
        val score = computeScore(
            total = secretPayloads.size,
            weakCount = weak.size,
            duplicateEntryCount = duplicateGroups.sumOf { it.size },
            outdatedCount = outdated.size
        )

        return SecurityAuditReport(
            totalChecked = secretPayloads.size,
            score = score,
            weakEntries = weak,
            duplicateGroups = duplicateGroups,
            outdatedEntries = outdated
        )
    }

    fun isWeakPassword(password: String): Boolean {
        val chars = password.toCharArray()
        return try {
            isWeakPasswordChars(chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    fun isWeakPasswordChars(password: CharArray): Boolean {
        if (password.size < 10) return true
        if (matchesCommonWeakPattern(password)) return true
        var classes = 0
        if (password.any { it.isLowerCase() }) classes++
        if (password.any { it.isUpperCase() }) classes++
        if (password.any { it.isDigit() }) classes++
        if (password.any { !it.isLetterOrDigit() }) classes++
        val uniqueChars = password.toSet().size
        return classes < 3 || uniqueChars < 6
    }

    enum class PasswordStrength { WEAK, FAIR, STRONG }

    fun evaluateMasterPasswordStrength(password: CharArray): PasswordStrength {
        if (password.size < 10) return PasswordStrength.WEAK
        if (matchesCommonWeakPattern(password)) return PasswordStrength.WEAK
        var classes = 0
        if (password.any { it.isLowerCase() }) classes++
        if (password.any { it.isUpperCase() }) classes++
        if (password.any { it.isDigit() }) classes++
        if (password.any { !it.isLetterOrDigit() }) classes++
        return when {
            password.size >= 14 && classes >= 3 -> PasswordStrength.STRONG
            password.size >= 12 && classes >= 2 -> PasswordStrength.FAIR
            else -> PasswordStrength.WEAK
        }
    }

    private fun matchesCommonWeakPattern(chars: CharArray): Boolean {
        for (pattern in commonWeakPatterns) {
            if (chars.size == pattern.length) {
                var allEqual = true
                for (i in chars.indices) {
                    if (chars[i].lowercaseChar() != pattern[i]) {
                        allEqual = false
                        break
                    }
                }
                if (allEqual) return true
            }
        }
        return false
    }

    private fun computeScore(
        total: Int,
        weakCount: Int,
        duplicateEntryCount: Int,
        outdatedCount: Int
    ): Int {
        if (total == 0) return 100
        val penalty = ((weakCount * 20) + (duplicateEntryCount * 14) + (outdatedCount * 8))
            .toDouble() / total.coerceAtLeast(1)
        return (100.0 - penalty).toInt().coerceIn(5, 100)
    }

    private fun sha256HexChars(chars: CharArray): String {
        val utf8 = PassAnderCryptoEngine.charsToUtf8Bytes(chars)
        return try {
            val bytes = MessageDigest.getInstance("SHA-256").digest(utf8)
            bytes.joinToString("") { "%02x".format(it) }
        } finally {
            utf8.fill(0)
        }
    }
}

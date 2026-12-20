package com.example.shield

import java.security.MessageDigest
import java.security.SecureRandom

object AntiTamperGuard {

    private const val SALT_BYTES = 16
    private val secureRandom = SecureRandom()

    fun isValidNewPin(pin: String): Boolean {
        val trimmed = pin.trim()
        return trimmed.length in 4..12 && trimmed.all { it.isDigit() }
    }

    fun hashPin(pin: String): String {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val digest = computeHash(salt, pin.trim())
        return "${salt.toHex()}:${digest.toHex()}"
    }

    fun verifyPin(pin: String, storedRecord: String): Boolean {
        val parts = storedRecord.split(':')
        if (parts.size != 2) return false
        val salt = parts[0].fromHexOrNull() ?: return false
        val expected = parts[1].fromHexOrNull() ?: return false
        val actual = computeHash(salt, pin.trim())
        return MessageDigest.isEqual(expected, actual)
    }

    fun remainingCooldownMillis(approvedAtMillis: Long, cooldownMinutes: Int, nowMillis: Long): Long {
        if (cooldownMinutes <= 0 || approvedAtMillis <= 0L) return 0L
        val targetMillis = approvedAtMillis + (cooldownMinutes * 60_000L)
        return (targetMillis - nowMillis).coerceAtLeast(0L)
    }

    fun formatCooldown(remainingMillis: Long): String {
        val totalSeconds = ((remainingMillis + 999L) / 1000L).coerceAtLeast(0L)
        val mins = totalSeconds / 60L
        val secs = totalSeconds % 60L
        return if (mins > 0L) {
            String.format("%d:%02d", mins, secs)
        } else {
            "${secs}s"
        }
    }

    /**
     * Escalating lockout delay after consecutive wrong PIN attempts:
     * 1-2: none, 3-4: 30s, 5-6: 2m, 7-8: 10m, 9+: 30m.
     */
    fun computePinLockoutDurationMillis(failedAttempts: Int): Long = when {
        failedAttempts >= 9 -> 30 * 60_000L
        failedAttempts >= 7 -> 10 * 60_000L
        failedAttempts >= 5 -> 2 * 60_000L
        failedAttempts >= 3 -> 30_000L
        else -> 0L
    }

    fun remainingPinLockoutMillis(lockedUntilMillis: Long, nowMillis: Long): Long {
        if (lockedUntilMillis <= 0L) return 0L
        return (lockedUntilMillis - nowMillis).coerceAtLeast(0L)
    }

    private fun computeHash(salt: ByteArray, pin: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(pin.toByteArray(Charsets.UTF_8))
        var hash = md.digest()
        // Lightweight key stretching suitable for local PIN checking on mobile
        repeat(2048) {
            md.reset()
            md.update(salt)
            md.update(hash)
            hash = md.digest()
        }
        return hash
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.fromHexOrNull(): ByteArray? {
        if (length % 2 != 0 || isEmpty()) return null
        return runCatching {
            ByteArray(length / 2) { idx ->
                substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }.getOrNull()
    }
}

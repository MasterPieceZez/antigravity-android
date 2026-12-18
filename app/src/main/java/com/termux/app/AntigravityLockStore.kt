package com.termux.app

import android.content.Context
import android.os.Build
import android.util.Base64
import androidx.biometric.BiometricManager
import java.security.MessageDigest
import java.security.SecureRandom

enum class AppLockMethod(val prefValue: String) {
    NONE("NONE"),
    BIOMETRIC_ONLY("BIOMETRIC"),
    NUMERIC_PIN("PIN"),
    PATTERN("PATTERN");

    companion object {
        fun fromPref(raw: String?): AppLockMethod =
            entries.firstOrNull { it.prefValue.equals(raw, ignoreCase = true) } ?: NONE
    }
}

sealed class LockVerifyResult {
    data object Success : LockVerifyResult()
    data class Wrong(val attemptsRemaining: Int) : LockVerifyResult()
    data class Cooldown(val secondsRemaining: Long) : LockVerifyResult()
}

/**
 * Stores and verifies App Lock credentials (Biometric, Numeric PIN, 3x3 Pattern)
 * using salted SHA-256 digests and persistent failed-attempt cooldown protection.
 */
object AntigravityLockStore {

    private const val PREFS_NAME = "antigravity_prefs"
    private const val KEY_METHOD = "app_lock_method"
    private const val KEY_BIOMETRIC_QUICK = "app_lock_biometric_quick"
    private const val KEY_SALT = "app_lock_salt"
    private const val KEY_HASH = "app_lock_hash"
    private const val KEY_PIN_LEN = "app_lock_pin_len"
    private const val KEY_FAIL_COUNT = "app_lock_fail_count"
    private const val KEY_COOLDOWN_UNTIL_MS = "app_lock_cooldown_until_ms"
    private const val KEY_RELOCK_TIMEOUT_SEC = "app_lock_relock_timeout_sec"
    private const val KEY_RECENTS_PRIVACY = "app_lock_recents_privacy"

    const val MIN_PIN_LEN = 4
    const val MAX_PIN_LEN = 8
    const val MIN_PATTERN_NODES = 4
    const val MAX_ATTEMPTS_BEFORE_COOLDOWN = 5
    const val COOLDOWN_DURATION_MS = 30_000L
    const val DEFAULT_RELOCK_TIMEOUT_SEC = 15
    val RELOCK_TIMEOUT_OPTIONS_SECONDS = listOf(0, 15, 60, 300)
    private const val HASH_ROUNDS = 1000

    private val random = SecureRandom()

    fun getLockMethod(context: Context): AppLockMethod {
        val raw = prefs(context).getString(KEY_METHOD, null)
        val method = AppLockMethod.fromPref(raw)
        if ((method == AppLockMethod.NUMERIC_PIN || method == AppLockMethod.PATTERN) &&
            prefs(context).getString(KEY_HASH, null).isNullOrBlank()
        ) {
            return AppLockMethod.NONE
        }
        return method
    }

    fun isLockEnabled(context: Context): Boolean = getLockMethod(context) != AppLockMethod.NONE

    fun isBiometricQuickUnlockEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BIOMETRIC_QUICK, true)

    fun setBiometricQuickUnlockEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BIOMETRIC_QUICK, enabled).apply()
    }

    fun getRelockTimeoutSeconds(context: Context): Int {
        val raw = prefs(context).getInt(KEY_RELOCK_TIMEOUT_SEC, DEFAULT_RELOCK_TIMEOUT_SEC)
        return if (raw in RELOCK_TIMEOUT_OPTIONS_SECONDS) raw else DEFAULT_RELOCK_TIMEOUT_SEC
    }

    fun setRelockTimeoutSeconds(context: Context, seconds: Int) {
        val normalized = if (seconds in RELOCK_TIMEOUT_OPTIONS_SECONDS) seconds else DEFAULT_RELOCK_TIMEOUT_SEC
        prefs(context).edit().putInt(KEY_RELOCK_TIMEOUT_SEC, normalized).apply()
    }

    fun getRelockTimeoutMs(context: Context): Long = getRelockTimeoutSeconds(context) * 1000L

    fun isRecentsPrivacyEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_RECENTS_PRIVACY, false)

    fun setRecentsPrivacyEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_RECENTS_PRIVACY, enabled).apply()
    }

    fun getSavedPinLength(context: Context): Int =
        prefs(context).getInt(KEY_PIN_LEN, 0).coerceIn(0, MAX_PIN_LEN)

    fun isValidPin(pin: String): Boolean =
        pin.length in MIN_PIN_LEN..MAX_PIN_LEN && pin.all { it in '0'..'9' }

    fun formatPattern(nodes: List<Int>): String = nodes.joinToString("-")

    fun isValidPattern(nodes: List<Int>): Boolean =
        nodes.size >= MIN_PATTERN_NODES &&
            nodes.distinct().size == nodes.size &&
            nodes.all { it in 0..8 }

    fun setBiometricOnly(context: Context) {
        prefs(context).edit()
            .putString(KEY_METHOD, AppLockMethod.BIOMETRIC_ONLY.prefValue)
            .remove(KEY_SALT)
            .remove(KEY_HASH)
            .remove(KEY_PIN_LEN)
            .putInt(KEY_FAIL_COUNT, 0)
            .putLong(KEY_COOLDOWN_UNTIL_MS, 0L)
            .apply()
    }

    fun setNumericPin(context: Context, pin: String) {
        require(isValidPin(pin)) { "PIN must be $MIN_PIN_LEN-$MAX_PIN_LEN digits" }
        saveHashedCredential(context, AppLockMethod.NUMERIC_PIN, pin, pin.length)
    }

    fun setPattern(context: Context, nodes: List<Int>) {
        require(isValidPattern(nodes)) { "Pattern must contain at least $MIN_PATTERN_NODES unique nodes (0..8)" }
        saveHashedCredential(context, AppLockMethod.PATTERN, formatPattern(nodes), 0)
    }

    fun clearLock(context: Context) {
        prefs(context).edit()
            .putString(KEY_METHOD, AppLockMethod.NONE.prefValue)
            .remove(KEY_SALT)
            .remove(KEY_HASH)
            .remove(KEY_PIN_LEN)
            .putInt(KEY_FAIL_COUNT, 0)
            .putLong(KEY_COOLDOWN_UNTIL_MS, 0L)
            .apply()
    }

    fun getCooldownSecondsRemaining(context: Context, nowMs: Long = System.currentTimeMillis()): Long {
        val until = prefs(context).getLong(KEY_COOLDOWN_UNTIL_MS, 0L)
        val remainingMs = until - nowMs
        if (remainingMs <= 0L) return 0L
        return ((remainingMs + 999L) / 1000L).coerceAtLeast(1L)
    }

    fun resetFailures(context: Context) {
        prefs(context).edit()
            .putInt(KEY_FAIL_COUNT, 0)
            .putLong(KEY_COOLDOWN_UNTIL_MS, 0L)
            .apply()
    }

    fun verifyCredential(
        context: Context,
        secret: String,
        nowMs: Long = System.currentTimeMillis()
    ): LockVerifyResult {
        val cooldownSec = getCooldownSecondsRemaining(context, nowMs)
        if (cooldownSec > 0L) {
            return LockVerifyResult.Cooldown(cooldownSec)
        }

        val p = prefs(context)
        val method = getLockMethod(context)
        val salt = p.getString(KEY_SALT, null)
        val expectedHex = p.getString(KEY_HASH, null)
        if (method == AppLockMethod.NONE || salt.isNullOrBlank() || expectedHex.isNullOrBlank()) {
            return LockVerifyResult.Wrong(MAX_ATTEMPTS_BEFORE_COOLDOWN)
        }

        val actualHash = deriveDigest(salt, method, secret)
        val expectedBytes = expectedHex.toByteArray(Charsets.UTF_8)
        val actualBytes = actualHash.toByteArray(Charsets.UTF_8)
        if (MessageDigest.isEqual(expectedBytes, actualBytes)) {
            resetFailures(context)
            return LockVerifyResult.Success
        }

        val prevFails = if (p.getLong(KEY_COOLDOWN_UNTIL_MS, 0L) in 1L..nowMs) {
            0
        } else {
            p.getInt(KEY_FAIL_COUNT, 0)
        }
        val newFails = prevFails + 1
        return if (newFails >= MAX_ATTEMPTS_BEFORE_COOLDOWN) {
            val until = nowMs + COOLDOWN_DURATION_MS
            p.edit()
                .putInt(KEY_FAIL_COUNT, 0)
                .putLong(KEY_COOLDOWN_UNTIL_MS, until)
                .apply()
            LockVerifyResult.Cooldown(COOLDOWN_DURATION_MS / 1000L)
        } else {
            p.edit()
                .putInt(KEY_FAIL_COUNT, newFails)
                .putLong(KEY_COOLDOWN_UNTIL_MS, 0L)
                .apply()
            LockVerifyResult.Wrong((MAX_ATTEMPTS_BEFORE_COOLDOWN - newFails).coerceAtLeast(1))
        }
    }

    fun canUseBiometricPrompt(context: Context, allowDeviceCredential: Boolean = false): Boolean {
        val bm = BiometricManager.from(context)
        val authenticators = if (allowDeviceCredential && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        return runCatching { bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS }
            .getOrDefault(false)
    }

    private fun saveHashedCredential(
        context: Context,
        method: AppLockMethod,
        secret: String,
        pinLen: Int
    ) {
        val saltBytes = ByteArray(16)
        random.nextBytes(saltBytes)
        val salt = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
        val digest = deriveDigest(salt, method, secret)
        prefs(context).edit()
            .putString(KEY_METHOD, method.prefValue)
            .putString(KEY_SALT, salt)
            .putString(KEY_HASH, digest)
            .putInt(KEY_PIN_LEN, pinLen)
            .putInt(KEY_FAIL_COUNT, 0)
            .putLong(KEY_COOLDOWN_UNTIL_MS, 0L)
            .apply()
    }

    internal fun deriveDigest(salt: String, method: AppLockMethod, secret: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        var bytes = "$salt:${method.prefValue}:$secret".toByteArray(Charsets.UTF_8)
        repeat(HASH_ROUNDS) {
            md.reset()
            bytes = md.digest(bytes)
        }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

package com.meni.wazeonly

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Stores and checks the admin code that releases the kiosk and removes the app.
 *
 * - The code is never stored in plain text: only a salted PBKDF2 hash is kept in app-private storage.
 * - Wrong attempts are counted; after MAX_FREE_ATTEMPTS failures the entry is locked for a growing time,
 *   which makes guessing a long code impractical.
 */
object AdminCode {

    /** Minimum length of the code, so it is always "complicated". */
    const val MIN_LENGTH = 8

    private const val PREFS = "admin_code"
    private const val KEY_SALT = "salt"
    private const val KEY_HASH = "hash"
    private const val KEY_FAILS = "fails"
    private const val KEY_LOCK_UNTIL = "lock_until"

    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val MAX_FREE_ATTEMPTS = 5

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** True once the admin code has been chosen. */
    fun isSet(ctx: Context): Boolean = prefs(ctx).contains(KEY_HASH)

    /** Saves a new code (caller must already have checked the minimum length). */
    fun set(ctx: Context, code: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(ctx).edit()
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_HASH, Base64.encodeToString(hash(code, salt), Base64.NO_WRAP))
            .putInt(KEY_FAILS, 0)
            .putLong(KEY_LOCK_UNTIL, 0L)
            .apply()
    }

    /** Seconds left before another attempt is allowed (0 = allowed now). */
    fun lockoutRemainingSeconds(ctx: Context): Long {
        val until = prefs(ctx).getLong(KEY_LOCK_UNTIL, 0L)
        val left = until - System.currentTimeMillis()
        return if (left > 0) (left + 999) / 1000 else 0L
    }

    /** Number of failed attempts since the last success. */
    fun failedAttempts(ctx: Context): Int = prefs(ctx).getInt(KEY_FAILS, 0)

    /**
     * Checks a code. Returns false (without counting) while locked out.
     * A wrong code increases the failure counter and may start a lockout.
     */
    fun verify(ctx: Context, code: String): Boolean {
        if (lockoutRemainingSeconds(ctx) > 0) return false
        val p = prefs(ctx)
        val saltB64 = p.getString(KEY_SALT, null) ?: return false
        val hashB64 = p.getString(KEY_HASH, null) ?: return false

        val expected = Base64.decode(hashB64, Base64.NO_WRAP)
        val actual = hash(code, Base64.decode(saltB64, Base64.NO_WRAP))
        // Constant-time comparison.
        if (MessageDigest.isEqual(expected, actual)) {
            p.edit().putInt(KEY_FAILS, 0).putLong(KEY_LOCK_UNTIL, 0L).apply()
            return true
        }

        val fails = p.getInt(KEY_FAILS, 0) + 1
        val edit = p.edit().putInt(KEY_FAILS, fails)
        if (fails >= MAX_FREE_ATTEMPTS) {
            // 30s, 60s, 120s ... capped at one hour.
            val seconds = minOf(30L shl (fails - MAX_FREE_ATTEMPTS).coerceAtMost(7), 3600L)
            edit.putLong(KEY_LOCK_UNTIL, System.currentTimeMillis() + seconds * 1000)
        }
        edit.apply()
        return false
    }

    private fun hash(code: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(code.toCharArray(), salt, ITERATIONS, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

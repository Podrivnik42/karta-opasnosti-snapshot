package ru.assistpilot.app.security

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Состояние пин-кода. ПО УМОЛЧАНИЮ ОТКЛЮЧЁН (ТЗ-1 §8). */
data class PinState(
    val enabled: Boolean = false,
    val saltHex: String = "",
    val hashHex: String = "",
) {
    companion object {
        val DEFAULT = PinState()
    }
}

object PinPolicy {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 6
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16

    fun isValid(pin: String): Boolean = pin.length in MIN_LENGTH..MAX_LENGTH && pin.all { it.isDigit() }

    fun newSaltHex(): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        return salt.toHex()
    }

    fun hashPin(pin: String, saltHex: String): String {
        require(isValid(pin)) { "Пин-код должен состоять из 4–6 цифр" }
        val salt = saltHex.hexToBytes()
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded.toHex()
    }

    fun verifyPin(pin: String, state: PinState): Boolean {
        if (!state.enabled || !isValid(pin) || state.saltHex.isEmpty() || state.hashHex.isEmpty()) return false
        val candidate = hashPin(pin, state.saltHex)
        return MessageDigest.isEqual(candidate.toByteArray(), state.hashHex.toByteArray())
    }

    fun createState(pin: String): PinState {
        val salt = newSaltHex()
        return PinState(enabled = true, saltHex = salt, hashHex = hashPin(pin, salt))
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray {
        require(length % 2 == 0) { "Некорректная hex-строка" }
        return ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}

/** Хранилище пин-кода в приватных SharedPreferences приложения (хэш PBKDF2 + соль). */
class PinManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("assist_pilot_pin", Context.MODE_PRIVATE)

    fun state(): PinState = PinState(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        saltHex = prefs.getString(KEY_SALT, "") ?: "",
        hashHex = prefs.getString(KEY_HASH, "") ?: "",
    )

    fun isEnabled(): Boolean = state().enabled

    fun setPin(pin: String) {
        val st = PinPolicy.createState(pin)
        prefs.edit()
            .putBoolean(KEY_ENABLED, true)
            .putString(KEY_SALT, st.saltHex)
            .putString(KEY_HASH, st.hashHex)
            .commit()
    }

    fun verify(pin: String): Boolean = PinPolicy.verifyPin(pin, state())

    fun clear() {
        prefs.edit().putBoolean(KEY_ENABLED, false).putString(KEY_SALT, "").putString(KEY_HASH, "").commit()
    }

    private companion object {
        const val KEY_ENABLED = "pin_enabled"
        const val KEY_SALT = "pin_salt"
        const val KEY_HASH = "pin_hash"
    }
}

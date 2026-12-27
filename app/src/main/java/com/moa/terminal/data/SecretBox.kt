package com.moa.terminal.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Small Android Keystore backed AES-GCM box for saved SSH passwords.
 * Passwords never leave the app in plain text on disk or in Android backups.
 */
object SecretBox {
    private const val PREFS_TAG = "v1:"
    private const val KEY_ALIAS = "moa_terminal_password_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /**
     * Encrypts [plain]. Returns "" if [plain] is empty, or null if Android Keystore fails so
     * callers can distinguish an intentionally blank password from an encryption error.
     */
    @Synchronized
    fun encryptOrNull(plain: String): String? {
        if (plain.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val packed = cipher.iv + encrypted
            PREFS_TAG + Base64.encodeToString(packed, Base64.NO_WRAP)
        } catch (_: Throwable) {
            null
        }
    }

    @Synchronized
    fun encrypt(plain: String): String = encryptOrNull(plain) ?: ""

    @Synchronized
    fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        if (!stored.startsWith(PREFS_TAG)) return ""
        return try {
            val packed = Base64.decode(stored.removePrefix(PREFS_TAG), Base64.NO_WRAP)
            if (packed.size <= 12) return ""
            val iv = packed.copyOfRange(0, 12)
            val ciphertext = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}

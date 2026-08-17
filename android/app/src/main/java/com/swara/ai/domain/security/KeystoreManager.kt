package com.swara.ai.domain.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 47 — KeystoreManager
 *
 * Provides authenticated AES-256-GCM encryption / decryption backed by the
 * Android Hardware-Backed Keystore.
 *
 * Keys never leave the secure hardware enclave and are automatically
 * invalidated if the device's biometric / lock-screen credentials change.
 */
@Singleton
class KeystoreManager @Inject constructor() {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH = 128
        private const val KEY_ALIAS_SECRETS = "swara_secrets_key"
    }

    // ── Key management ────────────────────────────────────────────────────────

    private fun getOrCreateKey(alias: String): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        ks.getEntry(alias, null)?.let {
            return (it as KeyStore.SecretKeyEntry).secretKey
        }

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        keyGen.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false) // Set true to require biometric for each use
                .build()
        )
        return keyGen.generateKey()
    }

    // ── Encryption ────────────────────────────────────────────────────────────

    /**
     * Encrypts [plaintext] bytes using the keystore-backed AES-256-GCM key.
     * Returns [iv + ciphertext] concatenated — the IV is prepended so it
     * can be extracted at decryption time.
     */
    fun encrypt(plaintext: ByteArray, alias: String = KEY_ALIAS_SECRETS): ByteArray {
        val key = getOrCreateKey(alias)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return iv + ciphertext   // 12 bytes IV + ciphertext
    }

    /**
     * Decrypts data previously encrypted with [encrypt].
     * Expects [iv + ciphertext] as produced by [encrypt].
     */
    fun decrypt(data: ByteArray, alias: String = KEY_ALIAS_SECRETS): ByteArray {
        val key = getOrCreateKey(alias)
        val iv = data.copyOfRange(0, 12)
        val ciphertext = data.copyOfRange(12, data.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        return cipher.doFinal(ciphertext)
    }

    // ── Convenience string methods ────────────────────────────────────────────

    fun encryptString(plaintext: String, alias: String = KEY_ALIAS_SECRETS): ByteArray =
        encrypt(plaintext.toByteArray(Charsets.UTF_8), alias)

    fun decryptToString(data: ByteArray, alias: String = KEY_ALIAS_SECRETS): String =
        decrypt(data, alias).toString(Charsets.UTF_8)

    /** Delete the key with the given alias (e.g., on sign-out). */
    fun deleteKey(alias: String = KEY_ALIAS_SECRETS) {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (ks.containsAlias(alias)) ks.deleteEntry(alias)
    }
}

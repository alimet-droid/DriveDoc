package com.example.data.sources.usb

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores remembered encrypted USB disk passwords (APFS / BitLocker) AND Encrypted Folder (Vault)
 * passwords encrypted at rest using an Android Keystore AES-256-GCM key.
 * Passwords are never persisted in plaintext.
 */
class EncryptedDiskPasswordStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun savePassword(partitionKey: String, password: String): Boolean {
        if (partitionKey.isBlank() || password.isEmpty()) return false
        return encryptAndSave(prefKey(partitionKey), password)
    }

    fun getPassword(partitionKey: String): String? {
        if (partitionKey.isBlank()) return null
        return readAndDecrypt(prefKey(partitionKey))
    }

    fun hasPassword(partitionKey: String): Boolean {
        if (partitionKey.isBlank()) return false
        return prefs.contains(prefKey(partitionKey))
    }

    fun deletePassword(partitionKey: String) {
        if (partitionKey.isBlank()) return
        prefs.edit().remove(prefKey(partitionKey)).apply()
    }

    fun getAllSavedKeys(): Set<String> {
        return prefs.all.keys
            .filter { it.startsWith(KEY_PREFIX) }
            .map { it.removePrefix(KEY_PREFIX) }
            .toSet()
    }

    // --- Encrypted Folder (Vault) Remembered Passwords ---

    fun saveVaultPassword(vaultKey: String, password: String): Boolean {
        if (vaultKey.isBlank() || password.isEmpty()) return false
        return encryptAndSave(vaultPrefKey(vaultKey), password)
    }

    fun getVaultPassword(vaultKey: String): String? {
        if (vaultKey.isBlank()) return null
        return readAndDecrypt(vaultPrefKey(vaultKey))
    }

    fun hasVaultPassword(vaultKey: String): Boolean {
        if (vaultKey.isBlank()) return false
        return prefs.contains(vaultPrefKey(vaultKey))
    }

    fun deleteVaultPassword(vaultKey: String) {
        if (vaultKey.isBlank()) return
        prefs.edit().remove(vaultPrefKey(vaultKey)).apply()
    }

    fun getAllSavedVaultKeys(): Set<String> {
        return prefs.all.keys
            .filter { it.startsWith(VAULT_KEY_PREFIX) }
            .map { it.removePrefix(VAULT_KEY_PREFIX) }
            .toSet()
    }

    private fun encryptAndSave(storageKey: String, password: String): Boolean {
        return runCatching {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(password.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            prefs.edit().putString(storageKey, encoded).apply()
            true
        }.getOrDefault(false)
    }

    private fun readAndDecrypt(storageKey: String): String? {
        val encoded = prefs.getString(storageKey, null) ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 14) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen < 12 || combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun prefKey(partitionKey: String): String = "$KEY_PREFIX$partitionKey"
    private fun vaultPrefKey(vaultKey: String): String = "$VAULT_KEY_PREFIX$vaultKey"

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "drivecine_usb_disk_passwords_aes256_gcm"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PREFS_NAME = "drivecine_encrypted_disk_passwords"
        private const val KEY_PREFIX = "pw_"
        private const val VAULT_KEY_PREFIX = "vault_pw_"

        /**
         * Builds a reconnect-stable identifier for an encrypted USB partition using USB hardware
         * VID/PID, partition format, byte offset, APFS volume index, and volume name.
         */
        fun buildPartitionKey(vendorId: Int, productId: Int, partition: UsbDiskPartition): String {
            return "${vendorId}_${productId}_${partition.format.name}_${partition.startByteOffset}_${partition.apfsVolumeIndex}_${partition.name}"
        }

        /**
         * Builds a stable, filesystem-safe key for remembering an Encrypted Folder (Vault) password.
         */
        fun buildVaultKey(folderPathOrUri: String): String {
            val normalized = folderPathOrUri.trim()
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(normalized.toByteArray(StandardCharsets.UTF_8))
            return digest.take(16).joinToString("") { "%02x".format(it) }
        }
    }
}

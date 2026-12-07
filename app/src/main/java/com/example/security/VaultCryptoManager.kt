package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

private val Context.vaultDataStore by preferencesDataStore(name = "ikya_vault_prefs")

class VaultCryptoManager(context: Context) {

    private val appContext = context.applicationContext
    private val keyAlias = "ikya_one_vault_aes_key_v1"
    private val pinHashKey = stringPreferencesKey("vault_pin_hash")
    private val pinSaltKey = stringPreferencesKey("vault_pin_salt")

    companion object {
        const val ENCRYPTION_METADATA_V1 = "AES-256-GCM:AndroidKeyStore:v1"
        private const val GCM_TAG_BITS = 128
        private const val PBKDF2_ITERATIONS = 120_000
    }

    private fun getOrCreateAesKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun encryptJson(payload: JSONObject): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateAesKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(payload.toString().toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val cipherB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        return "$ivB64:$cipherB64"
    }

    fun decryptJson(encryptedPayload: String): Result<JSONObject> = runCatching {
        val parts = encryptedPayload.split(":", limit = 2)
        require(parts.size == 2) { "Malformed encrypted vault payload" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateAesKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = cipher.doFinal(cipherBytes)
        JSONObject(String(plain, Charsets.UTF_8))
    }

    suspend fun hasPinConfigured(): Boolean {
        return appContext.vaultDataStore.data.map { prefs ->
            !prefs[pinHashKey].isNullOrBlank() && !prefs[pinSaltKey].isNullOrBlank()
        }.first()
    }

    suspend fun setVaultPin(pin: String) {
        require(pin.length in 4..8) { "Passcode must be 4 to 8 digits" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(pin, salt)
        appContext.vaultDataStore.edit { prefs ->
            prefs[pinSaltKey] = Base64.encodeToString(salt, Base64.NO_WRAP)
            prefs[pinHashKey] = Base64.encodeToString(hash, Base64.NO_WRAP)
        }
    }

    suspend fun verifyVaultPin(pin: String): Boolean {
        val prefs = appContext.vaultDataStore.data.first()
        val saltB64 = prefs[pinSaltKey] ?: return false
        val expectedB64 = prefs[pinHashKey] ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val actual = pbkdf2(pin, salt)
        val expected = Base64.decode(expectedB64, Base64.NO_WRAP)
        if (actual.size != expected.size) return false
        var diff = 0
        for (i in actual.indices) {
            diff = diff or (actual[i].toInt() xor expected[i].toInt())
        }
        return diff == 0
    }

    suspend fun clearPin() {
        appContext.vaultDataStore.edit { it.clear() }
    }

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }
}

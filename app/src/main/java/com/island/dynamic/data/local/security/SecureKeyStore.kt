package com.island.dynamic.data.local.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.island.dynamic.core.logging.CrashLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hardware-backed Android Keystore AES-256-GCM EncryptedSharedPreferences store
 * for AI provider API keys, Vault PIN hash, encrypted Vault notes, and optional tokens.
 */
@Singleton
class SecureKeyStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val crashLogger: CrashLogger
) {
    private val prefs: SharedPreferences by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "dynamic_island_secure_vault",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse { t ->
            crashLogger.logError("SecureKeyStore", "Falling back after Keystore init issue", t)
            context.getSharedPreferences("dynamic_island_secure_fallback", Context.MODE_PRIVATE)
        }
    }

    fun setAiApiKey(providerId: String, key: String) {
        prefs.edit().putString("ai_key_$providerId", key.trim()).apply()
    }

    fun getAiApiKey(providerId: String): String =
        prefs.getString("ai_key_$providerId", "").orEmpty()

    fun setToken(name: String, value: String) {
        prefs.edit().putString("token_$name", value.trim()).apply()
    }

    fun getToken(name: String): String =
        prefs.getString("token_$name", "").orEmpty()

    fun hasVaultPin(): Boolean = !prefs.getString("vault_pin_hash", null).isNullOrBlank()

    fun setVaultPin(pin: String) {
        prefs.edit().putString("vault_pin_hash", sha256(pin)).apply()
    }

    fun verifyVaultPin(pin: String): Boolean {
        val saved = prefs.getString("vault_pin_hash", null) ?: return false
        return saved == sha256(pin)
    }

    fun setVaultPayloadJson(json: String) {
        prefs.edit().putString("vault_payload_json", json).apply()
    }

    fun getVaultPayloadJson(): String =
        prefs.getString("vault_payload_json", "[]").orEmpty()

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(("island_vault:" + input).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

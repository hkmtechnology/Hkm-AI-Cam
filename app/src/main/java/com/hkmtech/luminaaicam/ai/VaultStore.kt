package com.hkmtech.luminaaicam.ai

import android.content.Context
import java.security.MessageDigest

/**
 * Local SharedPreferences store for Private Vault media URIs and optional fallback passcode hash.
 */
class VaultStore(context: Context) {

    private val prefs = context.getSharedPreferences("hkmtech_private_vault", Context.MODE_PRIVATE)

    fun loadVaultUris(): Set<String> {
        return prefs.getStringSet(KEY_VAULT_URIS, emptySet())?.toSet() ?: emptySet()
    }

    fun addToVault(uriString: String): Set<String> {
        val updated = loadVaultUris() + uriString
        prefs.edit().putStringSet(KEY_VAULT_URIS, updated).apply()
        return updated
    }

    fun removeFromVault(uriString: String): Set<String> {
        val updated = loadVaultUris() - uriString
        prefs.edit().putStringSet(KEY_VAULT_URIS, updated).apply()
        return updated
    }

    fun hasPin(): Boolean = !prefs.getString(KEY_VAULT_PIN_HASH, null).isNullOrBlank()

    fun setPin(pin: String) {
        prefs.edit().putString(KEY_VAULT_PIN_HASH, hashPin(pin)).apply()
    }

    fun verifyPin(pin: String): Boolean {
        val stored = prefs.getString(KEY_VAULT_PIN_HASH, null) ?: return false
        return verifyPinHash(pin, stored)
    }

    companion object {
        private const val KEY_VAULT_URIS = "vault_uris"
        private const val KEY_VAULT_PIN_HASH = "vault_pin_hash"

        internal fun hashPin(pin: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("hkmtech_vault_salt:$pin".toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        internal fun verifyPinHash(pin: String, storedHash: String): Boolean {
            if (pin.length < 4) return false
            return hashPin(pin) == storedHash
        }
    }
}

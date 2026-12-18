package com.magickamy.liquid.utils

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.io.IOException

/** Keeps the Google refresh token encrypted with a key that never leaves the Android Keystore. */
object TokenStore {
    private const val PREFS = "launcher_tokens"
    private const val ALIAS = "liquid_token_key"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        return generator.generateKey()
    }

    fun save(context: Context, name: String, value: String) {
        val stored = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            "enc:" + Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
        } catch (_: Exception) {
            // Some cheap TV boxes ship a broken Keystore; the app-private file is the fallback.
            "plain:" + Base64.encodeToString(value.toByteArray(), Base64.NO_WRAP)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(name, stored).apply()
    }

    /** Strict Keystore-backed storage for platform credentials; never falls back to plaintext. */
    fun saveSecure(context: Context, name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val stored = "enc:" + Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
        if (!context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(name, stored).commit()) {
            throw IOException("Unable to persist the encrypted platform session.")
        }
    }

    fun load(context: Context, name: String): String? {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(name, null) ?: return null
        return try {
            when {
                stored.startsWith("plain:") -> String(Base64.decode(stored.removePrefix("plain:"), Base64.NO_WRAP))
                stored.startsWith("enc:") -> {
                    val raw = Base64.decode(stored.removePrefix("enc:"), Base64.NO_WRAP)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
                    String(cipher.doFinal(raw.copyOfRange(12, raw.size)))
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Returns null for missing, plaintext, malformed, or undecryptable platform credentials. */
    fun loadSecure(context: Context, name: String): String? {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(name, null) ?: return null
        if (!stored.startsWith("enc:")) return null
        return try {
            val raw = Base64.decode(stored.removePrefix("enc:"), Base64.NO_WRAP)
            if (raw.size <= 12) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            String(cipher.doFinal(raw.copyOfRange(12, raw.size)))
        } catch (_: Exception) {
            null
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun clear(context: Context, name: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(name).apply()
    }

    fun clearSecure(context: Context, vararg names: String) {
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        names.forEach(editor::remove)
        if (!editor.commit()) {
            throw IOException("Unable to clear the encrypted platform session.")
        }
    }
}

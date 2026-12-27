package com.example.auth

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

interface SessionStorage {
  fun save(session: AuthSession)
  fun load(): AuthSession?
  fun clear()
}

/**
 * Stores Supabase session tokens encrypted with an Android Keystore AES-256-GCM key.
 * Tokens are never persisted in plaintext and are never logged.
 */
class SecureSessionStorage(context: Context) : SessionStorage {
  private val prefs: SharedPreferences =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  override fun save(session: AuthSession) {
    if (!session.rememberSession) {
      clear()
      return
    }
    val json =
      JSONObject()
        .put("access_token", session.accessToken)
        .put("refresh_token", session.refreshToken)
        .put("expires_at", session.expiresAtEpochSec)
        .put("user_id", session.userId)
        .put("email", session.email)
        .put("email_verified", session.emailVerified)
        .put("remember_session", session.rememberSession)
        .toString()

    val encrypted = runCatching { encrypt(json.toByteArray(Charsets.UTF_8)) }.getOrNull() ?: return
    prefs.edit().putString(KEY_SESSION_BLOB, encrypted).apply()
  }

  override fun load(): AuthSession? {
    val blob = prefs.getString(KEY_SESSION_BLOB, null) ?: return null
    val raw = runCatching { decrypt(blob) }.getOrNull() ?: run {
      clear()
      return null
    }
    return runCatching {
      val json = JSONObject(String(raw, Charsets.UTF_8))
      AuthSession(
        accessToken = json.getString("access_token"),
        refreshToken = json.getString("refresh_token"),
        expiresAtEpochSec = json.getLong("expires_at"),
        userId = json.getString("user_id"),
        email = json.optString("email", ""),
        emailVerified = json.optBoolean("email_verified", false),
        rememberSession = json.optBoolean("remember_session", true),
      )
    }.getOrNull()
  }

  override fun clear() {
    prefs.edit().remove(KEY_SESSION_BLOB).apply()
  }

  private fun getOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val generator =
      KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec =
      KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    generator.init(spec)
    return generator.generateKey()
  }

  private fun encrypt(plaintext: ByteArray): String {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
    val iv = cipher.iv
    val ciphertext = cipher.doFinal(plaintext)
    val combined = ByteArray(iv.size + ciphertext.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  private fun decrypt(encoded: String): ByteArray {
    val combined = Base64.decode(encoded, Base64.NO_WRAP)
    val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
    val ciphertext = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
    return cipher.doFinal(ciphertext)
  }

  companion object {
    private const val PREFS_NAME = "ovobrian_secure_session"
    private const val KEY_SESSION_BLOB = "encrypted_session_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "ovobrian_session_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128
  }
}

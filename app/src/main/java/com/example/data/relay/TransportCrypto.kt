package com.example.data.relay

import android.util.Base64
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Standard NIST AES-256-GCM transport encryption interoperable 1:1 with Web Crypto API (crypto.subtle).
 */
object TransportCrypto {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private val rng = SecureRandom()

    fun encryptPacket(roomKeyBase64: String, plainJson: String): String {
        val keyBytes = Base64.decode(roomKeyBase64, Base64.NO_WRAP)
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        val cipherBytes = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        return JSONObject().apply {
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ct", Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
        }.toString()
    }

    fun decryptPacket(roomKeyBase64: String, envelopeJson: String): String? {
        return try {
            val env = JSONObject(envelopeJson)
            val ivBase64 = env.optString("iv")
            val ctBase64 = env.optString("ct")
            if (ivBase64.isBlank() || ctBase64.isBlank()) return null
            val keyBytes = Base64.decode(roomKeyBase64, Base64.NO_WRAP)
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val cipherBytes = Base64.decode(ctBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}

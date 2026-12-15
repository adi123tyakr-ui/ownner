package com.jarvisx.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AES-256-GCM with keys that live in the Android Keystore (hardware-backed where the phone supports it).
 * Key material never leaves the Keystore. Each blob: version(1) | iv(12) | ciphertext+tag.
 */
@Singleton
class KeystoreCrypto @Inject constructor() {
    private val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(alias: String): SecretKey {
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(alias: String, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(alias))
        aad?.let { c.updateAAD(it) }
        return byteArrayOf(1) + c.iv + c.doFinal(plain)
    }

    fun decrypt(alias: String, blob: ByteArray, aad: ByteArray? = null): ByteArray {
        require(blob.size > 13 && blob[0] == 1.toByte()) { "Unknown format" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(alias), GCMParameterSpec(128, blob, 1, 12))
        aad?.let { c.updateAAD(it) }
        return c.doFinal(blob, 13, blob.size - 13)
    }

    /** Streaming encryption for large vault files. GCM tag is verified when the stream is fully read. */
    fun encryptStream(alias: String, input: InputStream, output: OutputStream, aad: ByteArray) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(alias))
        c.updateAAD(aad)
        output.write(1); output.write(c.iv)
        CipherOutputStream(output, c).use { input.copyTo(it, 64 * 1024) }
    }

    fun decryptStream(alias: String, input: InputStream, aad: ByteArray): InputStream {
        val ver = input.read()
        require(ver == 1) { "Unknown format" }
        val iv = ByteArray(12)
        var n = 0
        while (n < 12) { val k = input.read(iv, n, 12 - n); require(k > 0) { "Truncated" }; n += k }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(alias), GCMParameterSpec(128, iv))
        c.updateAAD(aad)
        return CipherInputStream(input, c)
    }

    fun deleteKey(alias: String) { if (ks.containsAlias(alias)) ks.deleteEntry(alias) }

    companion object {
        const val DB_KEY = "jx_db_wrap"
        const val VAULT_KEY = "jx_vault"
        const val SECRETS_KEY = "jx_secrets"
    }
}

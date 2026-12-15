package com.jarvisx.core.security

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-based crypto (pure JVM, unit-tested). Used for PIN hashing and for backups, which must be
 * restorable on another phone (Keystore keys never leave the device, so backups use a password).
 */
object PasswordCrypto {
    const val ITERATIONS = 210_000
    private val rnd = SecureRandom()
    private val MAGIC = "JXB1".toByteArray()

    fun randomBytes(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }

    /** Hash for PIN verification: "iterations:saltHex:hashHex". */
    fun hashPin(pin: CharArray): String {
        val salt = randomBytes(16)
        return "$ITERATIONS:${salt.hex()}:${deriveKey(pin, salt).hex()}"
    }

    fun verifyPin(pin: CharArray, stored: String): Boolean {
        val p = stored.split(":")
        if (p.size != 3) return false
        val calc = deriveKey(pin, p[1].unhex(), p[0].toInt())
        return MessageDigest.isEqual(calc, p[2].unhex())
    }

    /** Format: MAGIC | salt(16) | iv(12) | AES-256-GCM(ciphertext+tag). Header is authenticated as AAD. */
    fun encrypt(plain: ByteArray, password: CharArray): ByteArray {
        val salt = randomBytes(16)
        val iv = randomBytes(12)
        val key = SecretKeySpec(deriveKey(password, salt), "AES")
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val header = MAGIC + salt + iv
        c.updateAAD(header)
        return header + c.doFinal(plain)
    }

    class WrongPasswordOrCorrupt : Exception("Wrong password or the file is damaged")

    fun decrypt(blob: ByteArray, password: CharArray): ByteArray {
        if (blob.size < 4 + 16 + 12 + 16 || !blob.copyOfRange(0, 4).contentEquals(MAGIC)) throw WrongPasswordOrCorrupt()
        val salt = blob.copyOfRange(4, 20)
        val iv = blob.copyOfRange(20, 32)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(deriveKey(password, salt), "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(blob.copyOfRange(0, 32))
        try { return c.doFinal(blob, 32, blob.size - 32) } catch (e: AEADBadTagException) { throw WrongPasswordOrCorrupt() }
    }

    fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).hex()
}

fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
fun String.unhex(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

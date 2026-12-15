package com.jarvisx

import com.jarvisx.ai.Gguf
import com.jarvisx.core.security.PasswordCrypto
import org.junit.Assert.*
import org.junit.Test

class CryptoTest {
    private val pw = "correct horse 42".toCharArray()
    @Test fun roundTrip() {
        val data = "secret backup ✓".toByteArray()
        assertArrayEquals(data, PasswordCrypto.decrypt(PasswordCrypto.encrypt(data, pw), pw))
    }
    @Test fun randomIvEachTime() {
        val d = ByteArray(32)
        assertFalse(PasswordCrypto.encrypt(d, pw).contentEquals(PasswordCrypto.encrypt(d, pw)))
    }
    @Test fun wrongPasswordFails() {
        val blob = PasswordCrypto.encrypt("x".toByteArray(), pw)
        assertThrows(Exception::class.java) { PasswordCrypto.decrypt(blob, "wrong".toCharArray()) }
    }
    @Test fun tamperDetected() {
        val blob = PasswordCrypto.encrypt("hello world".toByteArray(), pw)
        blob[blob.size - 5] = (blob[blob.size - 5].toInt() xor 1).toByte()
        assertThrows(Exception::class.java) { PasswordCrypto.decrypt(blob, pw) }
    }
    @Test fun pinHashing() {
        val h = PasswordCrypto.hashPin("482913".toCharArray())
        assertFalse(h.contains("482913"))
        assertTrue(PasswordCrypto.verifyPin("482913".toCharArray(), h))
        assertFalse(PasswordCrypto.verifyPin("482914".toCharArray(), h))
    }
    @Test fun ggufMagic() {
        assertTrue(Gguf.looksValid(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 3, 0, 0, 0)))
        assertFalse(Gguf.looksValid("<!DOCTYPE html>".toByteArray()))
        assertFalse(Gguf.looksValid(ByteArray(3)))
    }
}

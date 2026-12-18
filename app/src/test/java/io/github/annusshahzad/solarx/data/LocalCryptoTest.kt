package io.github.annusshahzad.solarx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LocalCryptoTest {

    @Test
    fun `deriveKeyHex produces a 32-char hex AES-128 key from registration SN`() {
        val hex = LocalCrypto.deriveKeyHex("SSFRXPLCGL")
        assertEquals(32, hex.length)
        assertEquals(16, LocalCrypto.deriveKey("SSFRXPLCGL").size)
        // Deterministic and distinct for different registration numbers
        assertEquals(hex, LocalCrypto.deriveKeyHex("SSFRXPLCGL"))
        assertNotEquals(hex, LocalCrypto.deriveKeyHex("SX9999AAAA"))
    }

    @Test
    fun `encrypt and decrypt round-trip UTF-8 query and JSON payloads`() {
        val key = LocalCrypto.deriveKey("SSFRXPLCGL")
        val plain = "optType=ReadRealTimeData&pwd=SSFRXPLCGL"
        val cipher = LocalCrypto.encrypt(plain, key)
        assertNotEquals(plain, cipher)
        assertEquals(plain, LocalCrypto.decrypt(cipher, key))

        val json = """{"code":200,"data":{"token":"Ubl81vMCzJ"}}"""
        assertEquals(json, LocalCrypto.decrypt(LocalCrypto.encrypt(json, key), key))
    }
}

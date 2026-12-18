package io.github.annusshahzad.solarx.data

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Optional AES-128-CBC body encryption for SolaX modules that report `encryption: 1`
 * (see Findings.md section 5.5).
 */
object LocalCrypto {

    private val IV_BYTES = byteArrayOf(
        0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07,
        0x08, 0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x0e, 0x0f,
    )

    val ZERO_KEY: ByteArray = ByteArray(16)

    private val REORDER_INDICES = intArrayOf(5, 2, 1, 4, 3, 0, 7, 6)

    private val PUNCTUATION_CHARS: Set<Char> = setOf(
        '~', '!', '@', '#', '$', '%', '^', '&', '*', '(', ')', '_', '-', '+', '<', '>',
        '?', '/', '{', '}', ';', '\'', '"', '`', '\\', '=', '.', ',', '[', ']', ':',
    )

    /**
     * Derives the 32-char lowercase hex key from a module registration number (`regSn`),
     * matching the legacy local client's `generateKey` algorithm.
     */
    fun deriveKeyHex(regSn: String): String {
        val trimmed = if (regSn.length > 2) regSn.substring(2) else ""
        val reordered = buildString(8) {
            for (idx in REORDER_INDICES) {
                if (idx < trimmed.length) append(trimmed[idx])
            }
        }
        val hex = buildString(32) {
            for (ch in reordered) {
                val xored = (ch.code xor 11).toChar()
                val sanitized = if (xored in PUNCTUATION_CHARS) 'A' else xored
                append(sanitized.code.toString(16))
            }
        }
        return when {
            hex.length >= 32 -> hex.substring(0, 32)
            else -> hex.padEnd(32, '0')
        }
    }

    /** Derives the 16-byte AES-128 key from [regSn]. */
    fun deriveKey(regSn: String): ByteArray = hexToBytes(deriveKeyHex(regSn))

    /** Encrypts UTF-8 [plainText] using AES-128-CBC with PKCS#7 padding and returns Base64. */
    fun encrypt(plainText: String, key: ByteArray): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(IV_BYTES))
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
    }

    /** Decrypts a Base64 AES-128-CBC [cipherTextBase64] payload back to UTF-8 text. */
    fun decrypt(cipherTextBase64: String, key: ByteArray): String {
        val decoded = Base64.getDecoder().decode(cipherTextBase64.trim())
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(IV_BYTES))
        return String(cipher.doFinal(decoded), Charsets.UTF_8)
    }

    internal fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        val length = clean.length / 2
        return ByteArray(length) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

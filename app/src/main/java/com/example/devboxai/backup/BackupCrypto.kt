package com.example.devboxai.backup

import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object BackupCrypto {

    private const val MAGIC = "DBBK"
    private const val VERSION = 1
    private const val ITERATIONS = 200_000
    private const val KEY_BITS = 256

    fun encrypt(inputZip: File, outputEnc: File, password: String) {
        require(password.isNotEmpty()) { "Backup password khaali nahi ho sakta" }
        require(inputZip.isFile) { "Backup source nahi mila" }
        outputEnc.parentFile?.mkdirs()
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            }
            outputEnc.outputStream().use { raw ->
                raw.write(MAGIC.toByteArray()); raw.write(VERSION)
                raw.write(salt); raw.write(iv)
                CipherOutputStream(raw, cipher).use { enc -> inputZip.inputStream().use { it.copyTo(enc) } }
            }
        } catch (e: Exception) {
            // Aadha bana encrypted file kabhi valid backup na lage
            try { outputEnc.delete() } catch (_: Exception) { }
            throw e
        } finally {
            key.fill(0)
        }
    }

    fun decrypt(inputEnc: File, outputZip: File, password: String) {
        require(password.isNotEmpty()) { "Backup password khaali nahi ho sakta" }
        outputZip.parentFile?.mkdirs()
        var key: ByteArray? = null
        try {
            inputEnc.inputStream().use { raw ->
                val magic = ByteArray(4).also { raw.readFully(it) }
                require(String(magic, Charsets.UTF_8) == MAGIC) { "Not a DevBox backup" }
                val version = raw.read()
                require(version == VERSION) { "Backup version support nahi hai ($version)" }
                val salt = ByteArray(16).also { raw.readFully(it) }
                val iv = ByteArray(12).also { raw.readFully(it) }
                val derived = deriveKey(password, salt)
                key = derived
                val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(Cipher.DECRYPT_MODE, SecretKeySpec(derived, "AES"), GCMParameterSpec(128, iv))
                }
                outputZip.outputStream().use { out -> CipherInputStream(raw, cipher).use { it.copyTo(out) } }
            }
        } catch (e: Exception) {
            // Galat password / kharab file par aadha plaintext zip peeche na rahe
            try { outputZip.delete() } catch (_: Exception) { }
            throw e
        } finally {
            key?.fill(0)
        }
    }

    private fun deriveKey(password: String, salt: ByteArray): ByteArray {
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill(0.toChar())
        }
    }

    private fun java.io.InputStream.readFully(buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = read(buf, off, buf.size - off)
            if (n < 0) throw java.io.EOFException()
            off += n
        }
    }
}

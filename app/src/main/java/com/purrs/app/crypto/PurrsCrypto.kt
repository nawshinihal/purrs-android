package com.purrs.app.crypto

import android.util.Base64
import com.purrs.app.data.ReplySnapshot
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedParts(
    val ciphertext: String,
    val iv: String,
)

data class EncryptedBinary(
    val encryptedBytes: ByteArray,
    val iv: String,
)

data class DecodedPayload(
    val text: String,
    val replyTo: ReplySnapshot?,
)

data class MediaMetadata(
    val replyTo: ReplySnapshot? = null,
    val fileName: String? = null,
    val fileSize: Long = 0L,
)

data class DecryptStringResult(
    val plainText: String,
    val error: String? = null,
)

/**
 * 100% protocol-compatible with Purrs Web Crypto implementation:
 * - Room hash: lowercase hex SHA-256(secretCode)
 * - Key derivation: PBKDF2-HMAC-SHA256, salt = "notes-e2ee:<roomHash>", 100,000 iterations, 256-bit AES key
 * - Cipher: AES-GCM-256 with 12-byte random IV and 128-bit authentication tag
 */
object PurrsCrypto {
    private const val PBKDF2_ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val ENVELOPE_PREFIX = "\u001e"
    const val UNABLE_TO_DECRYPT = "[Unable to decrypt]"

    private val secureRandom = SecureRandom()

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xff))
        }
        return sb.toString()
    }

    fun deriveEncryptionKey(secretCode: String, roomHash: String): SecretKey {
        val salt = "notes-e2ee:$roomHash".toByteArray(Charsets.UTF_8)
        val spec = PBEKeySpec(
            secretCode.toCharArray(),
            salt,
            PBKDF2_ITERATIONS,
            KEY_LENGTH_BITS,
        )
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val keyBytes = factory.generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun encryptStringParts(plainText: String, key: SecretKey): EncryptedParts {
        val iv = ByteArray(GCM_IV_BYTES).also(secureRandom::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return EncryptedParts(
            ciphertext = Base64.encodeToString(cipherBytes, Base64.NO_WRAP),
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
        )
    }

    fun decryptStringPartsWithError(ciphertext: String?, iv: String?, key: SecretKey?): DecryptStringResult {
        if (ciphertext.isNullOrEmpty() || iv.isNullOrEmpty()) {
            return DecryptStringResult(plainText = "", error = null)
        }
        if (key == null) {
            return DecryptStringResult(plainText = UNABLE_TO_DECRYPT, error = "Encryption key not initialized")
        }
        return try {
            val ivBytes = Base64.decode(iv, Base64.DEFAULT)
            val cipherBytes = Base64.decode(ciphertext, Base64.DEFAULT)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, ivBytes))
            val plainBytes = cipher.doFinal(cipherBytes)
            DecryptStringResult(plainText = String(plainBytes, Charsets.UTF_8), error = null)
        } catch (e: Exception) {
            val reason = e.javaClass.simpleName + (e.message?.let { ": $it" } ?: "")
            DecryptStringResult(plainText = UNABLE_TO_DECRYPT, error = reason)
        }
    }

    fun decryptStringParts(ciphertext: String?, iv: String?, key: SecretKey?): String {
        return decryptStringPartsWithError(ciphertext, iv, key).plainText
    }

    fun encryptBinaryBytes(plainBytes: ByteArray, key: SecretKey): EncryptedBinary {
        val iv = ByteArray(GCM_IV_BYTES).also(secureRandom::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plainBytes)
        return EncryptedBinary(
            encryptedBytes = encrypted,
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
        )
    }

    fun decryptBinaryBytes(encryptedBytes: ByteArray, ivB64: String, key: SecretKey): ByteArray {
        val ivBytes = Base64.decode(ivB64, Base64.DEFAULT)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, ivBytes))
        return cipher.doFinal(encryptedBytes)
    }

    /**
     * Streams file-to-file AES-GCM-256 encryption using a 64 KB buffer so large raw photos,
     * documents (up to 100 MB), and videos (up to 150 MB) never OOM the app heap.
     */
    fun encryptFileStreaming(sourceFile: File, destFile: File, key: SecretKey): String {
        val iv = ByteArray(GCM_IV_BYTES).also(secureRandom::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val buf = ByteArray(64 * 1024)
        FileInputStream(sourceFile).use { inp ->
            FileOutputStream(destFile).use { out ->
                while (true) {
                    val read = inp.read(buf)
                    if (read <= 0) break
                    val chunk = cipher.update(buf, 0, read)
                    if (chunk != null && chunk.isNotEmpty()) out.write(chunk)
                }
                val tail = cipher.doFinal()
                if (tail != null && tail.isNotEmpty()) out.write(tail)
            }
        }
        return Base64.encodeToString(iv, Base64.NO_WRAP)
    }

    /**
     * Streams file-to-file AES-GCM-256 decryption using a 64 KB buffer with full GCM tag verification.
     */
    fun decryptFileStreaming(encryptedFile: File, destFile: File, ivB64: String, key: SecretKey) {
        val ivBytes = Base64.decode(ivB64, Base64.DEFAULT)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, ivBytes))
        val buf = ByteArray(64 * 1024)
        FileInputStream(encryptedFile).use { inp ->
            FileOutputStream(destFile).use { out ->
                while (true) {
                    val read = inp.read(buf)
                    if (read <= 0) break
                    val chunk = cipher.update(buf, 0, read)
                    if (chunk != null && chunk.isNotEmpty()) out.write(chunk)
                }
                val tail = cipher.doFinal()
                if (tail != null && tail.isNotEmpty()) out.write(tail)
            }
        }
    }

    fun encodePlainPayload(text: String, replyTo: ReplySnapshot?): String {
        if (replyTo == null) return text
        val replyObj = JSONObject()
            .put("id", replyTo.id)
            .put("s", replyTo.sender.ifEmpty { "me" })
            .put("t", truncateSnippet(replyTo.text, 110))
        val envelope = JSONObject()
            .put("t", text)
            .put("r", replyObj)
        return ENVELOPE_PREFIX + envelope.toString()
    }

    fun decodePlainPayload(plainText: String): DecodedPayload {
        if (plainText.startsWith(ENVELOPE_PREFIX)) {
            try {
                val parsed = JSONObject(plainText.substring(ENVELOPE_PREFIX.length))
                if (parsed.has("t") && !parsed.isNull("t")) {
                    val text = parsed.optString("t", "")
                    val r = parsed.optJSONObject("r")
                    val replyTo = if (r != null && r.has("t")) {
                        ReplySnapshot(
                            id = r.optString("id", ""),
                            sender = r.optString("s", "me").ifEmpty { "me" },
                            text = r.optString("t", ""),
                        )
                    } else {
                        null
                    }
                    return DecodedPayload(text = text, replyTo = replyTo)
                }
            } catch (_: Exception) {
                // Fall back to raw plaintext
            }
        }
        return DecodedPayload(text = plainText, replyTo = null)
    }

    fun encodeMediaReplyMetadata(replyTo: ReplySnapshot?, key: SecretKey): String {
        return encodeMediaMetadata(replyTo = replyTo, fileName = null, fileSize = 0L, key = key)
    }

    fun encodeMediaMetadata(
        replyTo: ReplySnapshot?,
        fileName: String?,
        fileSize: Long,
        key: SecretKey,
    ): String {
        val cleanName = fileName?.trim()?.takeIf { it.isNotEmpty() }?.take(180)
        if (replyTo == null && cleanName == null && fileSize <= 0L) return ""
        val envelope = JSONObject().put("t", "")
        if (replyTo != null) {
            val replyObj = JSONObject()
                .put("id", replyTo.id)
                .put("s", replyTo.sender.ifEmpty { "me" })
                .put("t", truncateSnippet(replyTo.text, 110))
            envelope.put("r", replyObj)
        }
        if (cleanName != null) {
            envelope.put("fn", cleanName)
        }
        if (fileSize > 0L) {
            envelope.put("fs", fileSize)
        }
        val encMeta = encryptStringParts(ENVELOPE_PREFIX + envelope.toString(), key)
        return "${encMeta.iv}:${encMeta.ciphertext}"
    }

    fun decodeMediaReplyMetadata(ciphertext: String?, key: SecretKey?): ReplySnapshot? {
        return decodeMediaMetadata(ciphertext, key).replyTo
    }

    fun decodeMediaMetadata(ciphertext: String?, key: SecretKey?): MediaMetadata {
        if (ciphertext.isNullOrEmpty() || key == null) return MediaMetadata()
        val sep = ciphertext.indexOf(':')
        if (sep <= 0 || sep >= ciphertext.length - 1) return MediaMetadata()
        val iv = ciphertext.substring(0, sep)
        val ct = ciphertext.substring(sep + 1)
        val plain = decryptStringParts(ct, iv, key)
        if (plain.startsWith(ENVELOPE_PREFIX)) {
            try {
                val parsed = JSONObject(plain.substring(ENVELOPE_PREFIX.length))
                val r = parsed.optJSONObject("r")
                val replyTo = if (r != null && r.has("t")) {
                    ReplySnapshot(
                        id = r.optString("id", ""),
                        sender = r.optString("s", "me").ifEmpty { "me" },
                        text = r.optString("t", ""),
                    )
                } else {
                    null
                }
                val fileName = parsed.optString("fn", "").takeIf { it.isNotEmpty() }
                val fileSize = parsed.optLong("fs", 0L).coerceAtLeast(0L)
                return MediaMetadata(
                    replyTo = replyTo,
                    fileName = fileName,
                    fileSize = fileSize,
                )
            } catch (_: Exception) {
                // Fall back to legacy decoder
            }
        }
        return MediaMetadata(replyTo = decodePlainPayload(plain).replyTo)
    }

    fun truncateSnippet(text: String, maxLen: Int = 110): String {
        val singleLine = text.replace(Regex("\\s+"), " ").trim()
        return if (singleLine.length <= maxLen) singleLine else "${singleLine.take(maxLen - 1)}…"
    }
}

package com.purrs.app.data

import android.content.Context
import com.purrs.app.crypto.PurrsCrypto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey

/**
 * Handles downloading, decrypting, and caching R2 encrypted media files locally so both
 * Coil (images/stickers) and Media3 ExoPlayer (voice notes) play/render instantaneously.
 */
class MediaRepository(
    context: Context,
    private val apiClient: PurrsApiClient,
) {
    private val appContext = context.applicationContext
    private val cacheDir: File by lazy {
        File(appContext.cacheDir, "purrs_decrypted_media").also { runCatching { it.mkdirs() } }
    }
    private val savedDir: File by lazy {
        File(appContext.filesDir, "purrs_saved_media").also { runCatching { it.mkdirs() } }
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<File>>()
    private val expiredMediaKeys = ConcurrentHashMap<String, Boolean>()

    @Volatile
    private var currentSession: ActiveSession? = null

    fun setSession(session: ActiveSession?) {
        currentSession = session
    }

    fun markExpired(mediaKey: String) {
        try {
            if (mediaKey.isNotBlank()) expiredMediaKeys[mediaKey] = true
        } catch (_: Throwable) {
            // Safe guard
        }
    }

    fun isMarkedExpired(mediaKey: String): Boolean = try {
        mediaKey.isNotBlank() && expiredMediaKeys.containsKey(mediaKey)
    } catch (_: Throwable) {
        false
    }

    fun getPersistentSavedFile(mediaKey: String): File? = try {
        val file = savedFileFor(mediaKey)
        if (file.exists() && file.length() > 0L) file else null
    } catch (_: Throwable) {
        null
    }

    suspend fun savePersistentCopy(mediaKey: String, sourceFile: File): File = withContext(Dispatchers.IO) {
        if (!savedDir.exists()) savedDir.mkdirs()
        val target = savedFileFor(mediaKey)
        if (target.exists() && target.length() == sourceFile.length() && target.length() > 0L) {
            return@withContext target
        }
        val tmp = File(savedDir, "${target.name}.tmp")
        try {
            sourceFile.inputStream().use { inp ->
                tmp.outputStream().use { out ->
                    inp.copyTo(out, bufferSize = 64 * 1024)
                }
            }
            if (!tmp.renameTo(target)) {
                sourceFile.copyTo(target, overwrite = true)
                runCatching { tmp.delete() }
            }
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
        target
    }

    fun getCachedFileIfExists(mediaKey: String): File? = try {
        val saved = getPersistentSavedFile(mediaKey)
        if (saved != null) {
            saved
        } else {
            val file = cacheFileFor(mediaKey)
            if (file.exists() && file.length() > 0L) file else null
        }
    } catch (_: Throwable) {
        null
    }

    /**
     * Seeds the decrypted cache with already-available local bytes (e.g., right after optimistic upload)
     * so images, stickers, and voice notes never flicker or re-download.
     */
    suspend fun cachePlainBytes(mediaKey: String, bytes: ByteArray): File = withContext(Dispatchers.IO) {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val target = cacheFileFor(mediaKey)
        val tmp = File(cacheDir, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
        target
    }

    /**
     * Streams a local plaintext file into the decrypted cache without loading it into memory.
     */
    suspend fun cachePlainFile(mediaKey: String, sourceFile: File): File = withContext(Dispatchers.IO) {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val target = cacheFileFor(mediaKey)
        val tmp = File(cacheDir, "${target.name}.tmp")
        sourceFile.inputStream().use { inp ->
            tmp.outputStream().use { out ->
                inp.copyTo(out, bufferSize = 64 * 1024)
            }
        }
        if (!tmp.renameTo(target)) {
            sourceFile.copyTo(target, overwrite = true)
            tmp.delete()
        }
        target
    }

    fun createTempFile(prefix: String, suffix: String): File {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        return File(cacheDir, "${prefix}_${System.nanoTime()}.$suffix")
    }

    /**
     * Saves temporary local bytes for an optimistic message before the server assigns a media_key.
     */
    suspend fun writeOptimisticFile(tempKey: String, bytes: ByteArray, extension: String): File =
        withContext(Dispatchers.IO) {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val file = File(cacheDir, "opt_${PurrsCrypto.sha256Hex(tempKey)}.$extension")
            file.writeBytes(bytes)
            file
        }

    suspend fun getOrFetchDecryptedFile(
        mediaKey: String,
        iv: String,
        sessionOverride: ActiveSession? = null,
    ): File {
        val existing = getCachedFileIfExists(mediaKey)
        if (existing != null) return existing

        val session = sessionOverride ?: currentSession
            ?: throw IllegalStateException("No active Purrs session for media decryption.")

        val newDeferred = CompletableDeferred<File>()
        val activeDeferred = inFlight.putIfAbsent(mediaKey, newDeferred)
        if (activeDeferred != null) {
            return activeDeferred.await()
        }

        return try {
            val file = fetchAndDecryptToCache(
                mediaKey = mediaKey,
                iv = iv,
                roomHash = session.roomHash,
                key = session.encryptionKey,
            )
            expiredMediaKeys.remove(mediaKey)
            newDeferred.complete(file)
            file
        } catch (t: Throwable) {
            if (t.isMediaExpiredError()) {
                markExpired(mediaKey)
            }
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlight.remove(mediaKey)
        }
    }

    private suspend fun fetchAndDecryptToCache(
        mediaKey: String,
        iv: String,
        roomHash: String,
        key: SecretKey,
    ): File = withContext(Dispatchers.IO) {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val target = cacheFileFor(mediaKey)
        val encTmp = File(cacheDir, "${target.name}.enc")
        val decTmp = File(cacheDir, "${target.name}.dec")
        try {
            apiClient.downloadEncryptedMediaToFile(mediaKey, roomHash, encTmp)
            PurrsCrypto.decryptFileStreaming(encTmp, decTmp, iv, key)
            if (!decTmp.renameTo(target)) {
                decTmp.copyTo(target, overwrite = true)
            }
            target
        } finally {
            runCatching { encTmp.delete() }
            runCatching { decTmp.delete() }
        }
    }

    fun clearCache() {
        currentSession = null
        inFlight.clear()
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun clearAllSavedMedia() {
        try {
            expiredMediaKeys.clear()
            savedDir.listFiles()?.forEach { runCatching { it.delete() } }
        } catch (_: Throwable) {
            // Best-effort cleanup
        }
    }

    private fun cacheFileFor(mediaKey: String): File {
        val hash = PurrsCrypto.sha256Hex(mediaKey)
        return File(cacheDir, "$hash.media")
    }

    private fun savedFileFor(mediaKey: String): File {
        val hash = PurrsCrypto.sha256Hex(mediaKey)
        return File(savedDir, "$hash.saved")
    }
}

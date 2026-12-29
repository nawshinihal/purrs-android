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
    private val cacheDir = File(context.cacheDir, "purrs_decrypted_media").apply { mkdirs() }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<File>>()

    @Volatile
    private var currentSession: ActiveSession? = null

    fun setSession(session: ActiveSession?) {
        currentSession = session
    }

    fun getCachedFileIfExists(mediaKey: String): File? {
        val file = cacheFileFor(mediaKey)
        return if (file.exists() && file.length() > 0L) file else null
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
            newDeferred.complete(file)
            file
        } catch (t: Throwable) {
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
        val encrypted = apiClient.downloadEncryptedMedia(mediaKey, roomHash)
        val plain = PurrsCrypto.decryptBinaryBytes(encrypted, iv, key)
        cachePlainBytes(mediaKey, plain)
    }

    fun clearCache() {
        currentSession = null
        inFlight.clear()
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun cacheFileFor(mediaKey: String): File {
        val hash = PurrsCrypto.sha256Hex(mediaKey)
        return File(cacheDir, "$hash.media")
    }
}

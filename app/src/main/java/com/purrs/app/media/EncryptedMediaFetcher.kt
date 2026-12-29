package com.purrs.app.media

import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.key.Keyer
import coil.request.Options
import com.purrs.app.data.MediaRepository
import okio.buffer
import okio.source

/**
 * Coil model representing an AES-GCM encrypted image or sticker stored on Purrs R2.
 */
data class EncryptedMediaRequest(
    val mediaKey: String,
    val iv: String,
    val mimeType: String?,
)

class EncryptedMediaKeyer : Keyer<EncryptedMediaRequest> {
    override fun key(data: EncryptedMediaRequest, options: Options): String {
        return "purrs_media:${data.mediaKey}:${data.iv}"
    }
}

class EncryptedMediaFetcher(
    private val data: EncryptedMediaRequest,
    private val options: Options,
    private val mediaRepository: MediaRepository,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val wasCached = mediaRepository.getCachedFileIfExists(data.mediaKey) != null
        val decryptedFile = mediaRepository.getOrFetchDecryptedFile(
            mediaKey = data.mediaKey,
            iv = data.iv,
        )
        return SourceResult(
            source = ImageSource(
                source = decryptedFile.source().buffer(),
                context = options.context,
            ),
            mimeType = data.mimeType,
            dataSource = if (wasCached) DataSource.DISK else DataSource.NETWORK,
        )
    }

    class Factory(
        private val mediaRepository: MediaRepository,
    ) : Fetcher.Factory<EncryptedMediaRequest> {
        override fun create(
            data: EncryptedMediaRequest,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher {
            return EncryptedMediaFetcher(data, options, mediaRepository)
        }
    }
}

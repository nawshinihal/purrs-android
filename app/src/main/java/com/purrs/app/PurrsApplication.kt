package com.purrs.app

import android.app.Application
import android.graphics.Bitmap
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.purrs.app.data.CrashRecorder
import com.purrs.app.data.MediaRepository
import com.purrs.app.data.PurrsApiClient
import com.purrs.app.data.PurrsSocketClient
import com.purrs.app.data.SessionStore
import com.purrs.app.media.EncryptedMediaFetcher
import com.purrs.app.media.EncryptedMediaKeyer
import com.purrs.app.media.StickerStudioEngine
import com.purrs.app.notify.PurrsNotificationManager
import com.purrs.app.update.AppUpdater
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class PurrsApplication : Application(), ImageLoaderFactory {

    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var socketOkHttpClient: OkHttpClient
        private set
    lateinit var apiClient: PurrsApiClient
        private set
    lateinit var socketClient: PurrsSocketClient
        private set
    lateinit var mediaRepository: MediaRepository
        private set
    lateinit var sessionStore: SessionStore
        private set
    lateinit var appUpdater: AppUpdater
        private set
    lateinit var notificationManager: PurrsNotificationManager
        private set

    override fun onCreate() {
        super.onCreate()
        CrashRecorder.install(this)

        // Standard REST / media OkHttpClient with bounded request timeouts (supports up to 20MB encrypted attachments)
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        // Dedicated Socket.IO OkHttpClient: readTimeout=0 prevents OkHttp from killing
        // idle WebSocket / long-polling connections between Engine.IO heartbeats.
        socketOkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()

        apiClient = PurrsApiClient(BuildConfig.PURRS_BASE_URL, okHttpClient)
        socketClient = PurrsSocketClient(BuildConfig.PURRS_BASE_URL, socketOkHttpClient)
        mediaRepository = MediaRepository(this, apiClient)
        sessionStore = SessionStore(this)
        appUpdater = AppUpdater(this, okHttpClient)
        notificationManager = PurrsNotificationManager(this)
        notificationManager.ensureChannel()

        // Proactively check/trigger ML Kit Subject Segmentation module download via Play Services
        StickerStudioEngine.prefetchSegmentationModule(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .allowHardware(false)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .components {
                add(EncryptedMediaKeyer())
                add(EncryptedMediaFetcher.Factory(mediaRepository))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "purrs_coil_cache"))
                    .maxSizeBytes(50L * 1024L * 1024L)
                    .build()
            }
            .crossfade(120)
            .build()
    }
}

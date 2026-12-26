package com.aleix.tvfornas

import android.app.Application
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.aleix.tvfornas.data.local.AppDatabase
import com.aleix.tvfornas.data.local.MediaLibraryRepository
import com.aleix.tvfornas.data.metadata.TmdbApiClient
import com.aleix.tvfornas.data.nas.CompositeNasDataSourceFactory
import com.aleix.tvfornas.data.nas.SmbNasClient
import com.aleix.tvfornas.data.settings.AppSettingsRepository
import com.aleix.tvfornas.data.subtitle.AssrtSubtitleClient
import com.aleix.tvfornas.data.subtitle.OnlineSubtitleRepository
import com.aleix.tvfornas.data.subtitle.OpenSubtitlesClient
import com.aleix.tvfornas.player.DeviceMediaCapabilities
import com.aleix.tvfornas.player.DolbyCapabilityDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AppContainer(private val application: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val settingsRepository = AppSettingsRepository(application)
    val database = AppDatabase.getInstance(application)
    val smbNasClient = SmbNasClient()
    val tmdbApiClient = TmdbApiClient(okHttpClient)

    val mediaLibraryRepository = MediaLibraryRepository(
        nasServerDao = database.nasServerDao(),
        mediaItemDao = database.mediaItemDao(),
        smbNasClient = smbNasClient,
        tmdbApiClient = tmdbApiClient
    )

    val assrtSubtitleClient = AssrtSubtitleClient(okHttpClient)
    val openSubtitlesClient = OpenSubtitlesClient(okHttpClient)

    val onlineSubtitleRepository = OnlineSubtitleRepository(
        context = application,
        assrtClient = assrtSubtitleClient,
        openSubtitlesClient = openSubtitlesClient,
        smbNasClient = smbNasClient,
        serverResolver = { id -> mediaLibraryRepository.getServerConfig(id) }
    )

    val compositeDataSourceFactory = CompositeNasDataSourceFactory(
        context = application,
        okHttpClient = okHttpClient,
        smbNasClient = smbNasClient,
        serverResolver = { id -> mediaLibraryRepository.resolveCachedServer(id) }
    )

    private val _capabilitiesFlow = MutableStateFlow(
        DeviceMediaCapabilities(
            supportsDolbyVisionDisplay = false,
            supportsHdr10Display = false,
            supportsHdr10PlusDisplay = false,
            supportsHlgDisplay = false,
            hardwareDolbyVisionDecoders = emptyList(),
            hardwareHevcDecoders = emptyList(),
            hardwareAv1Decoders = emptyList(),
            supportsDolbyAtmosPassthrough = false,
            supportsDolbyDigitalPlusPassthrough = false,
            supportsTrueHdPassthrough = false,
            supportsDtsPassthrough = false,
            supportsDtsHdPassthrough = false,
            ffmpegAvailable = true,
            ffmpegVersion = "检测中..."
        )
    )
    val capabilitiesFlow: StateFlow<DeviceMediaCapabilities> = _capabilitiesFlow.asStateFlow()

    init {
        appScope.launch(Dispatchers.IO) {
            mediaLibraryRepository.warmServerCache()
        }
        refreshDeviceCapabilitiesAsync()
    }

    fun refreshDeviceCapabilitiesAsync() {
        appScope.launch(Dispatchers.Default) {
            _capabilitiesFlow.value = DolbyCapabilityDetector.inspect(application)
        }
    }
}

class TvForNasApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /**
     * Low-RAM Android TV optimized Coil ImageLoader:
     * Uses RGB_565 (50% less bitmap RAM & GPU upload bandwidth), disables heavy crossfade
     * animations on list cells, and caps memory cache to 12% of heap to avoid GC pauses.
     */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { container.okHttpClient }
            .allowRgb565(true)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "poster_image_cache"))
                    .maxSizeBytes(96L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}

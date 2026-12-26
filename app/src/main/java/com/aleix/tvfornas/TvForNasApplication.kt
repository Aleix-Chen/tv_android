package com.aleix.tvfornas

import android.app.Application
import com.aleix.tvfornas.data.local.AppDatabase
import com.aleix.tvfornas.data.local.MediaLibraryRepository
import com.aleix.tvfornas.data.metadata.TmdbApiClient
import com.aleix.tvfornas.data.metadata.DoubanClient
import com.aleix.tvfornas.data.settings.LibraryOption
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.aleix.tvfornas.data.nas.CompositeNasDataSourceFactory
import com.aleix.tvfornas.data.nas.SmbNasClient
import com.aleix.tvfornas.data.settings.AppSettingsRepository
import com.aleix.tvfornas.data.subtitle.AssrtSubtitleClient
import com.aleix.tvfornas.data.subtitle.OnlineSubtitleRepository
import com.aleix.tvfornas.data.subtitle.OpenSubtitlesClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(application: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val settingsRepository = AppSettingsRepository(application)
    val database = AppDatabase.getInstance(application)
    val smbNasClient = SmbNasClient()
    val tmdbApiClient = TmdbApiClient(okHttpClient.newBuilder().callTimeout(7, TimeUnit.SECONDS).build())

    val mediaLibraryRepository = MediaLibraryRepository(
        nasServerDao = database.nasServerDao(),
        mediaItemDao = database.mediaItemDao(),
        smbNasClient = smbNasClient,
        scope = appScope,
        settingsRepository = settingsRepository,
        doubanClient = DoubanClient(okHttpClient),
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

    init {
        appScope.launch {
            mediaLibraryRepository.warmServerCache()
            var initial = true
            settingsRepository.settingsFlow.map {
                Triple(LibraryOption.AUTO_SCAN in it.library, it.tmdbApiKey, LibraryOption.DOUBAN in it.library)
            }.distinctUntilChanged().collect { (enabled, _, _) ->
                if (enabled) database.nasServerDao().getAll().forEach {
                    mediaLibraryRepository.refresh(it.toConfig(), force = !initial)
                }
                initial = false
            }
        }
    }
}

class TvForNasApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

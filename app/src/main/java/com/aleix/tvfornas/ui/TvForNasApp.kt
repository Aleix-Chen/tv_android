package com.aleix.tvfornas.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.aleix.tvfornas.AppContainer
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.screens.HomeScreen
import com.aleix.tvfornas.ui.screens.MediaDetailScreen
import com.aleix.tvfornas.ui.screens.NasFilesScreen
import com.aleix.tvfornas.ui.screens.PlayerScreen
import com.aleix.tvfornas.ui.screens.SettingsScreen
import com.aleix.tvfornas.ui.theme.InfuseColors
import com.aleix.tvfornas.ui.theme.InfuseTvTheme
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val FOCUS_LOG_TAG = "TvFocusDebug"

private object Routes {
    const val HOME = "home"
    const val FILES_BASE = "files"
    const val FILES = "files?autoScan={autoScan}"
    const val SETTINGS = "settings"
    const val DETAIL = "detail/{mediaId}"
    const val PLAYER = "player/{mediaId}?fromStart={fromStart}"

    fun files(autoScan: Boolean = false) = "files?autoScan=$autoScan"
    fun detail(mediaId: Long) = "detail/$mediaId"
    fun player(mediaId: Long, fromStart: Boolean) = "player/$mediaId?fromStart=$fromStart"
}

@Composable
fun TvForNasApp(container: AppContainer) {
    InfuseTvTheme {
        val navController = rememberNavController()
        val scope = rememberCoroutineScope()

        val settings by container.settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
        val allMedia by container.mediaLibraryRepository.allMediaFlow.collectAsState(initial = emptyList())
        val continueWatching by container.mediaLibraryRepository.continueWatchingFlow.collectAsState(initial = emptyList())
        val servers by container.mediaLibraryRepository.serversFlow.collectAsState(initial = emptyList())

        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route
        val isFilesRoute = currentRoute?.startsWith(Routes.FILES_BASE) == true
        val showTopBar = isFilesRoute || currentRoute in setOf(Routes.HOME, Routes.SETTINGS)

        // Explicit FocusRequesters bridging Top Navigation Bar <-> Active Screen Content
        val homeTabRequester = remember { FocusRequester() }
        val filesTabRequester = remember { FocusRequester() }
        val settingsTabRequester = remember { FocusRequester() }

        val homeContentRequester = remember { FocusRequester() }
        val filesContentRequester = remember { FocusRequester() }
        val settingsContentRequester = remember { FocusRequester() }

        val activeContentRequester = when {
            isFilesRoute -> filesContentRequester
            currentRoute == Routes.SETTINGS -> settingsContentRequester
            else -> homeContentRequester
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(InfuseColors.BackgroundObsidian)
                .onPreviewKeyEvent { event ->
                    if (com.aleix.tvfornas.BuildConfig.DEBUG && event.type == KeyEventType.KeyDown) {
                        Log.d(FOCUS_LOG_TAG, "route=$currentRoute keyDown=${event.key}")
                    }
                    false
                }
        ) {
            if (showTopBar) {
                InfuseTopNavigationBar(
                    currentRoute = currentRoute,
                    isFilesRoute = isFilesRoute,
                    homeTabRequester = homeTabRequester,
                    filesTabRequester = filesTabRequester,
                    settingsTabRequester = settingsTabRequester,
                    downTargetRequester = activeContentRequester,
                    onSelectRoute = { target ->
                        val alreadyThere = (target == Routes.FILES_BASE && isFilesRoute) || currentRoute == target
                        if (!alreadyThere) {
                            val actualRoute = if (target == Routes.FILES_BASE) Routes.files(false) else target
                            Log.d(FOCUS_LOG_TAG, "Navigating top tab -> $actualRoute")
                            navController.navigate(actualRoute) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 48.dp, vertical = 18.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            allMedia = allMedia,
                            continueWatching = continueWatching,
                            settings = settings,
                            settingsRepository = container.settingsRepository,
                            libraryRepository = container.mediaLibraryRepository,
                            entryFocusRequester = homeContentRequester,
                            topBarFocusRequester = homeTabRequester,
                            onOpenMediaDetail = { id -> navController.navigate(Routes.detail(id)) },
                            onQuickPlayMedia = { id -> navController.navigate(Routes.player(id, fromStart = false)) },
                            onNavigateToNasSetup = {
                                navController.navigate(Routes.files(autoScan = true)) {
                                    launchSingleTop = true
                                }
                            },
                            onSeedDemoLibrary = {
                                scope.launch {
                                    container.mediaLibraryRepository.seedShowcaseDemoLibrary()
                                }
                            }
                        )
                    }

                    composable(
                        route = Routes.FILES,
                        arguments = listOf(
                            navArgument("autoScan") {
                                type = NavType.BoolType
                                defaultValue = false
                            }
                        )
                    ) { backStack ->
                        val autoScan = backStack.arguments?.getBoolean("autoScan") ?: false
                        NasFilesScreen(
                            servers = servers,
                            tmdbApiKey = settings.tmdbApiKey,
                            smbNasClient = container.smbNasClient,
                            lanNasDiscoveryScanner = container.lanNasDiscoveryScanner,
                            libraryRepository = container.mediaLibraryRepository,
                            entryFocusRequester = filesContentRequester,
                            topBarFocusRequester = filesTabRequester,
                            autoOpenDiscovery = autoScan,
                            onOpenMediaDetail = { id -> navController.navigate(Routes.detail(id)) }
                        )
                    }

                    composable(Routes.SETTINGS) {
                        val capabilities by container.capabilitiesFlow.collectAsState()
                        SettingsScreen(
                            settings = settings,
                            capabilities = capabilities,
                            onRefreshCapabilities = { container.refreshDeviceCapabilitiesAsync() },
                            onClearContinueWatching = {
                                scope.launch {
                                    container.mediaLibraryRepository.clearContinueWatchingHistory()
                                }
                            },
                            settingsRepository = container.settingsRepository,
                            entryFocusRequester = settingsContentRequester,
                            topBarFocusRequester = settingsTabRequester
                        )
                    }

                    composable(
                        route = Routes.DETAIL,
                        arguments = listOf(navArgument("mediaId") { type = NavType.LongType })
                    ) { backStack ->
                        val mediaId = backStack.arguments?.getLong("mediaId") ?: 0L
                        val mediaItem by container.mediaLibraryRepository
                            .observeMediaById(mediaId)
                            .collectAsState(initial = null)

                        MediaDetailScreen(
                            mediaItem = mediaItem,
                            settings = settings,
                            libraryRepository = container.mediaLibraryRepository,
                            subtitleRepository = container.onlineSubtitleRepository,
                            onPlayMedia = { targetId, fromStart ->
                                navController.navigate(Routes.player(targetId, fromStart))
                            },
                            onSelectEpisode = { episodeId ->
                                navController.navigate(Routes.detail(episodeId)) {
                                    popUpTo(Routes.DETAIL) { inclusive = true }
                                }
                            },
                            onToggleWatched = { item ->
                                scope.launch {
                                    container.mediaLibraryRepository.setWatched(item.id, !item.isWatched)
                                }
                            },
                            onAttachSubtitlePath = { subPath ->
                                scope.launch {
                                    container.mediaLibraryRepository.attachExternalSubtitle(mediaId, subPath)
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = Routes.PLAYER,
                        arguments = listOf(
                            navArgument("mediaId") { type = NavType.LongType },
                            navArgument("fromStart") {
                                type = NavType.BoolType
                                defaultValue = false
                            }
                        )
                    ) { backStack ->
                        val mediaId = backStack.arguments?.getLong("mediaId") ?: 0L
                        val fromStart = backStack.arguments?.getBoolean("fromStart") ?: false
                        val mediaItem by container.mediaLibraryRepository
                            .observeMediaById(mediaId)
                            .collectAsState(initial = null)

                        val seriesFlow = remember(mediaItem?.isTvShow, mediaItem?.effectiveSeriesKey, mediaItem?.title) {
                            val item = mediaItem
                            if (item != null && item.isTvShow) {
                                container.mediaLibraryRepository.observeSeriesEpisodes(item.effectiveSeriesKey, item.title)
                            } else {
                                flowOf(emptyList())
                            }
                        }
                        val seriesEpisodes by seriesFlow.collectAsState(initial = emptyList())

                        val nextEpisode = remember(mediaItem?.id, seriesEpisodes) {
                            val idx = seriesEpisodes.indexOfFirst { it.id == mediaItem?.id }
                            if (idx >= 0 && idx + 1 < seriesEpisodes.size) {
                                seriesEpisodes[idx + 1]
                            } else {
                                null
                            }
                        }

                        PlayerScreen(
                            mediaItem = mediaItem,
                            startFromBeginning = fromStart,
                            settings = settings,
                            dataSourceFactory = container.compositeDataSourceFactory,
                            subtitleRepository = container.onlineSubtitleRepository,
                            nextEpisode = nextEpisode,
                            onPlayNextEpisode = { nextId ->
                                navController.navigate(Routes.player(nextId, fromStart = true)) {
                                    popUpTo(Routes.PLAYER) { inclusive = true }
                                }
                            },
                            onSaveProgress = { pos, dur ->
                                scope.launch {
                                    container.mediaLibraryRepository.updateProgress(mediaId, pos, dur)
                                }
                            },
                            onAttachSubtitlePath = { subPath ->
                                scope.launch {
                                    container.mediaLibraryRepository.attachExternalSubtitle(mediaId, subPath)
                                }
                            },
                            onExitPlayer = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfuseTopNavigationBar(
    currentRoute: String?,
    isFilesRoute: Boolean,
    homeTabRequester: FocusRequester,
    filesTabRequester: FocusRequester,
    settingsTabRequester: FocusRequester,
    downTargetRequester: FocusRequester,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        // Brand Logo on the left
        Row(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(InfuseColors.AmberPrimary)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "▶",
                    color = Color(0xFF0E1117),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "tv_for_nas",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        // Centered Apple TV / Infuse Glassmorphic Pill Bar with explicit Down focus routing
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .clip(RoundedCornerShape(16.dp))
                .background(InfuseColors.SurfaceGlass)
                .border(1.dp, InfuseColors.BorderSubtle, RoundedCornerShape(16.dp))
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TvFocusButton(
                text = "媒体库",
                icon = Icons.Default.VideoLibrary,
                isSelected = currentRoute == Routes.HOME,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp),
                onClick = { onSelectRoute(Routes.HOME) },
                modifier = Modifier
                    .focusRequester(homeTabRequester)
                    .focusProperties { down = downTargetRequester }
            )
            TvFocusButton(
                text = "共享网盘 (NAS)",
                icon = Icons.Default.Folder,
                isSelected = isFilesRoute,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp),
                onClick = { onSelectRoute(Routes.FILES_BASE) },
                modifier = Modifier
                    .focusRequester(filesTabRequester)
                    .focusProperties { down = downTargetRequester }
            )
            TvFocusButton(
                text = "设置与杜比诊断",
                icon = Icons.Default.Settings,
                isSelected = currentRoute == Routes.SETTINGS,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp),
                onClick = { onSelectRoute(Routes.SETTINGS) },
                modifier = Modifier
                    .focusRequester(settingsTabRequester)
                    .focusProperties { down = downTargetRequester }
            )
        }
    }
}

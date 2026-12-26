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
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import com.aleix.tvfornas.data.local.nextAfter
import com.aleix.tvfornas.data.settings.LibraryOption

private const val FOCUS_LOG_TAG = "TvFocusDebug"

private object Routes {
    const val HOME = "home"
    const val FILES = "files"
    const val SETTINGS = "settings"
    const val DETAIL = "detail/{mediaId}"
    const val PLAYER = "player/{mediaId}?fromStart={fromStart}"

    fun detail(mediaId: Long) = "detail/$mediaId"
    fun player(mediaId: Long, fromStart: Boolean) = "player/$mediaId?fromStart=$fromStart"
}

@Composable
fun TvForNasApp(container: AppContainer) {
    InfuseTvTheme {
        val navController = rememberNavController()
        val scope = rememberCoroutineScope()

        val settings by container.settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
        val repository = container.mediaLibraryRepository
        val servers by container.mediaLibraryRepository.serversFlow.collectAsState(initial = emptyList())

        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route
        val showTopBar = currentRoute in setOf(Routes.HOME, Routes.FILES, Routes.SETTINGS)

        // Explicit FocusRequesters bridging Top Navigation Bar <-> Active Screen Content
        val homeTabRequester = remember { FocusRequester() }
        val filesTabRequester = remember { FocusRequester() }
        val settingsTabRequester = remember { FocusRequester() }

        val homeContentRequester = remember { FocusRequester() }
        val filesContentRequester = remember { FocusRequester() }
        val settingsContentRequester = remember { FocusRequester() }

        val activeContentRequester = when (currentRoute) {
            Routes.FILES -> filesContentRequester
            Routes.SETTINGS -> settingsContentRequester
            else -> homeContentRequester
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(InfuseColors.BackgroundObsidian)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        Log.d(FOCUS_LOG_TAG, "route=$currentRoute keyDown=${event.key}")
                    }
                    false
                }
        ) {
            if (showTopBar) {
                InfuseTopNavigationBar(
                    currentRoute = currentRoute,
                    homeTabRequester = homeTabRequester,
                    filesTabRequester = filesTabRequester,
                    settingsTabRequester = settingsTabRequester,
                    downTargetRequester = activeContentRequester,
                    onSelectRoute = { target ->
                        if (currentRoute != target) {
                            Log.d(FOCUS_LOG_TAG, "Navigating top tab -> $target")
                            navController.navigate(target) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 38.dp, vertical = 10.dp)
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
                        val index by repository.library.collectAsState(initial = null)
                        HomeScreen(
                            library = index,
                            settings = settings,
                            onSwitchView = { scope.launch { container.settingsRepository.toggle(LibraryOption.LIST) } },
                            entryFocusRequester = homeContentRequester,
                            topBarFocusRequester = homeTabRequester,
                            onOpenMediaDetail = { id -> navController.navigate(Routes.detail(id)) },
                            onQuickPlayMedia = { id -> navController.navigate(Routes.player(id, fromStart = false)) },
                            onNavigateToNasSetup = {
                                navController.navigate(Routes.FILES) {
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

                    composable(Routes.FILES) {
                        NasFilesScreen(
                            servers = servers,
                            smbNasClient = container.smbNasClient,
                            libraryRepository = container.mediaLibraryRepository,
                            entryFocusRequester = filesContentRequester,
                            topBarFocusRequester = filesTabRequester,
                            onOpenMediaDetail = { id -> navController.navigate(Routes.detail(id)) }
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            settings = settings,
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
                        val mediaItem by remember(mediaId) { repository.observeMediaById(mediaId) }.collectAsState(initial = null)

                        val show = mediaItem?.takeIf { it.isTvShow }
                        val episodes = if (show == null) emptyList() else {
                            remember(show.tmdbId, show.title, show.year) { repository.episodes(show) }
                                .collectAsState(initial = emptyList()).value
                        }
                        MediaDetailScreen(
                            episodes = episodes,
                            onSelectEpisode = { id ->
                                if (id != mediaId) navController.navigate(Routes.detail(id)) {
                                    popUpTo(Routes.DETAIL) { inclusive = true }
                                }
                            },
                            mediaItem = mediaItem,
                            settings = settings,
                            subtitleRepository = container.onlineSubtitleRepository,
                            onPlay = { fromStart ->
                                navController.navigate(Routes.player(mediaId, fromStart))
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
                        val mediaItem by remember(mediaId) { repository.observeMediaById(mediaId) }.collectAsState(initial = null)

                        PlayerScreen(
                            mediaItem = mediaItem,
                            startFromBeginning = fromStart,
                            settings = settings,
                            dataSourceFactory = container.compositeDataSourceFactory,
                            subtitleRepository = container.onlineSubtitleRepository,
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
                            onEpisodeEnded = { completed ->
                                scope.launch {
                                    val next = repository.episodes(completed).first().nextAfter(completed)
                                    if (navController.currentBackStackEntry == backStack) {
                                        val previous = navController.previousBackStackEntry?.destination?.route
                                        if (next == null && previous == Routes.DETAIL) {
                                            navController.popBackStack()
                                        } else {
                                            navController.navigate(Routes.detail(next?.id ?: mediaId)) {
                                                popUpTo(if (previous == Routes.DETAIL) Routes.DETAIL else Routes.PLAYER) {
                                                    inclusive = true
                                                }
                                            }
                                        }
                                    }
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
                text = "NAS 文件",
                icon = Icons.Default.Folder,
                isSelected = currentRoute == Routes.FILES,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp),
                onClick = { onSelectRoute(Routes.FILES) },
                modifier = Modifier
                    .focusRequester(filesTabRequester)
                    .focusProperties { down = downTargetRequester }
            )
            TvFocusButton(
                text = "设置",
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

package com.aleix.tvfornas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
        val allMedia by container.mediaLibraryRepository.allMediaFlow.collectAsState(initial = emptyList())
        val continueWatching by container.mediaLibraryRepository.continueWatchingFlow.collectAsState(initial = emptyList())
        val servers by container.mediaLibraryRepository.serversFlow.collectAsState(initial = emptyList())

        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route
        val showTopBar = currentRoute in setOf(Routes.HOME, Routes.FILES, Routes.SETTINGS)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(InfuseColors.BackgroundObsidian)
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
                        tmdbApiKey = settings.tmdbApiKey,
                        smbNasClient = container.smbNasClient,
                        libraryRepository = container.mediaLibraryRepository,
                        onOpenMediaDetail = { id -> navController.navigate(Routes.detail(id)) }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        settingsRepository = container.settingsRepository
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
                    val mediaItem by container.mediaLibraryRepository
                        .observeMediaById(mediaId)
                        .collectAsState(initial = null)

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
                        onExitPlayer = { navController.popBackStack() }
                    )
                }
            }

            // Floating Infuse-style Apple TV top pill bar
            if (showTopBar) {
                InfuseTopNavigationBar(
                    currentRoute = currentRoute,
                    onSelectRoute = { target ->
                        if (currentRoute != target) {
                            navController.navigate(target) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(horizontal = 48.dp, vertical = 22.dp)
                )
            }
        }
    }
}

@Composable
private fun InfuseTopNavigationBar(
    currentRoute: String?,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Brand Logo
        Row(verticalAlignment = Alignment.CenterVertically) {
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

        // Glassmorphic Center Nav Pills
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(InfuseColors.SurfaceGlass)
                .border(1.dp, InfuseColors.BorderSubtle, RoundedCornerShape(16.dp))
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TvFocusButton(
                text = "媒体库",
                icon = Icons.Default.VideoLibrary,
                isSelected = currentRoute == Routes.HOME,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                onClick = { onSelectRoute(Routes.HOME) }
            )
            TvFocusButton(
                text = "NAS 文件",
                icon = Icons.Default.Folder,
                isSelected = currentRoute == Routes.FILES,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                onClick = { onSelectRoute(Routes.FILES) }
            )
            TvFocusButton(
                text = "设置与杜比诊断",
                icon = Icons.Default.Settings,
                isSelected = currentRoute == Routes.SETTINGS,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                onClick = { onSelectRoute(Routes.SETTINGS) }
            )
        }
    }
}

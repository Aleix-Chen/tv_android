package com.aleix.tvfornas.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.data.nas.CompositeNasDataSourceFactory
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.data.settings.DecoderPriority
import com.aleix.tvfornas.data.subtitle.OnlineSubtitleRepository
import com.aleix.tvfornas.player.AutoFrameRateHelper
import com.aleix.tvfornas.player.PlaybackDiagnostics
import com.aleix.tvfornas.player.PlayerController
import com.aleix.tvfornas.player.TimedSubtitleCue
import com.aleix.tvfornas.player.TimedSubtitleParser
import com.aleix.tvfornas.player.TrackOption
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.OnlineSubtitleDialog
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.components.formatDurationMs
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    mediaItem: MediaItemEntity?,
    startFromBeginning: Boolean,
    settings: AppSettings,
    dataSourceFactory: CompositeNasDataSourceFactory,
    subtitleRepository: OnlineSubtitleRepository,
    nextEpisode: MediaItemEntity? = null,
    onPlayNextEpisode: ((Long) -> Unit)? = null,
    onSaveProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onAttachSubtitlePath: (String?) -> Unit,
    onExitPlayer: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity

    if (mediaItem == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = InfuseColors.AmberPrimary)
        }
        return
    }

    val controller = remember { PlayerController(context, dataSourceFactory) }

    var activePriority by remember(settings.decoderPriority) { mutableStateOf(settings.decoderPriority) }
    var activePassthrough by remember(settings.enableAudioPassthrough) { mutableStateOf(settings.enableAudioPassthrough) }

    var currentPosMs by remember(mediaItem.id, startFromBeginning) {
        mutableLongStateOf(if (startFromBeginning) 0L else mediaItem.lastPositionMs)
    }
    var durationMs by remember(mediaItem.id) { mutableLongStateOf(mediaItem.durationMs) }
    var completedCurrentMedia by remember(mediaItem.id) { mutableStateOf(false) }

    var showOsd by remember { mutableStateOf(true) }
    var lastUserInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showNerdStats by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubtitleMenuDialog by remember { mutableStateOf(false) }
    var showOnlineSubtitleDialog by remember { mutableStateOf(false) }
    var showDecoderSwitchDialog by remember { mutableStateOf(false) }

    var showAutoNextOverlay by remember(mediaItem.id) { mutableStateOf(false) }
    var autoNextCountdownSec by remember(mediaItem.id) { mutableIntStateOf(6) }

    // External / Online UTF-8 subtitle cues & live sync offset (±200ms steps, zero rebuffer!)
    var externalSubtitleCues by remember(mediaItem.id) { mutableStateOf<List<TimedSubtitleCue>>(emptyList()) }
    var externalSubtitleLabel by remember(mediaItem.id) { mutableStateOf<String?>(null) }
    var subtitleOffsetMs by remember(mediaItem.id) { mutableLongStateOf(0L) }
    var activeExternalCueText by remember(mediaItem.id) { mutableStateOf<String?>(null) }

    val isPlaying by controller.isPlaying.collectAsState()
    val isBuffering by controller.isBuffering.collectAsState()
    val isEnded by controller.isEnded.collectAsState()
    val diagnostics by controller.diagnostics.collectAsState()
    val audioTracks by controller.audioTracks.collectAsState()
    val embeddedSubtitles by controller.embeddedSubtitleTracks.collectAsState()
    val playbackError by controller.playbackError.collectAsState()

    val rootFocusRequester = remember { FocusRequester() }
    val playPauseBtnFocusRequester = remember { FocusRequester() }
    val autoNextBtnFocusRequester = remember { FocusRequester() }

    fun touchOsd() {
        if (!showAutoNextOverlay) {
            showOsd = true
            lastUserInteractionMs = System.currentTimeMillis()
        }
    }

    // Load previously attached external subtitle if present
    LaunchedEffect(mediaItem.id, mediaItem.externalSubtitlePath) {
        val path = mediaItem.externalSubtitlePath
        if (!path.isNullOrBlank()) {
            val loaded = subtitleRepository.loadCachedSubtitleFromPath(path)
            if (loaded != null) {
                externalSubtitleCues = TimedSubtitleParser.parse(loaded.utf8Content, loaded.extension)
                externalSubtitleLabel = loaded.displayTitle
                controller.selectEmbeddedSubtitleTrack(null)
            }
        } else {
            externalSubtitleCues = emptyList()
            externalSubtitleLabel = null
        }
    }

    // Initialize or re-initialize ExoPlayer when media URI or decoder/passthrough mode changes
    val activePlayer = remember(mediaItem.id, mediaItem.uri, activePriority, activePassthrough) {
        controller.initializePlayer(
            uri = mediaItem.uri,
            startPositionMs = currentPosMs,
            decoderPriority = activePriority,
            enableAudioPassthrough = activePassthrough,
            enableDolbyVisionFallback = settings.enableDolbyVisionFallback
        )
    }

    // Event-driven Episode Completion -> Mark Watched + Auto-Next Episode Countdown!
    LaunchedEffect(isEnded, mediaItem.id) {
        if (!isEnded) return@LaunchedEffect
        completedCurrentMedia = true
        val resolvedDur = controller.exoPlayer?.duration?.takeIf { it > 0L }
            ?: durationMs.takeIf { it > 0L }
            ?: 1_000L
        onSaveProgress(resolvedDur, resolvedDur)

        val nextEp = nextEpisode
        val playNext = onPlayNextEpisode
        if (nextEp != null && playNext != null && nextEp.id != mediaItem.id) {
            showOsd = false
            showAutoNextOverlay = true
            autoNextCountdownSec = 6
            delay(80L)
            runCatching { autoNextBtnFocusRequester.requestFocus() }
            while (autoNextCountdownSec > 0 && showAutoNextOverlay) {
                delay(1_000L)
                autoNextCountdownSec -= 1
            }
            if (showAutoNextOverlay) {
                showAutoNextOverlay = false
                playNext(nextEp.id)
            }
        } else {
            onExitPlayer()
        }
    }

    // Apply 24p / native frame rate HDMI refresh matching when video frameRate is detected
    LaunchedEffect(diagnostics.frameRate, settings.enableAutoFrameRate) {
        if (settings.enableAutoFrameRate && activity != null && diagnostics.frameRate > 0f) {
            AutoFrameRateHelper.applyMatchingDisplayMode(activity, diagnostics.frameRate)
        }
    }

    // Keep TV screen awake during movie playback & save progress on exit
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (!completedCurrentMedia) {
                val finalPos = controller.exoPlayer?.currentPosition ?: currentPosMs
                val finalDur = controller.exoPlayer?.duration?.takeIf { it > 0 } ?: durationMs
                onSaveProgress(finalPos, finalDur)
            }
            if (activity != null) {
                activity.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                AutoFrameRateHelper.restoreDefaultDisplayMode(activity)
            }
            controller.release()
        }
    }

    // 1. Quiet background progress auto-save every 15s (mutates ZERO Compose state -> zero recomposition!)
    LaunchedEffect(activePlayer) {
        while (true) {
            delay(15_000L)
            val p = controller.exoPlayer ?: continue
            val dur = p.duration
            if (p.isPlaying && dur > 0L) {
                onSaveProgress(p.currentPosition.coerceAtLeast(0L), dur)
            }
        }
    }

    // 2. OSD timeline updater — runs ONLY while OSD is visible on screen!
    LaunchedEffect(activePlayer, showOsd) {
        if (!showOsd) return@LaunchedEffect
        while (showOsd) {
            val p = controller.exoPlayer
            if (p != null) {
                currentPosMs = p.currentPosition.coerceAtLeast(0L)
                if (p.duration > 0L) durationMs = p.duration
            }
            if (isPlaying &&
                !showAudioDialog && !showSubtitleMenuDialog &&
                !showOnlineSubtitleDialog && !showDecoderSwitchDialog &&
                System.currentTimeMillis() - lastUserInteractionMs > 5_500L
            ) {
                showOsd = false
                break
            }
            delay(500L)
        }
    }

    // 3. External / Online subtitle cue matcher — runs ONLY when an external subtitle is active!
    LaunchedEffect(activePlayer, externalSubtitleCues, subtitleOffsetMs) {
        if (externalSubtitleCues.isEmpty()) {
            activeExternalCueText = null
            return@LaunchedEffect
        }
        while (true) {
            val p = controller.exoPlayer
            if (p != null) {
                val nextText = TimedSubtitleParser.findActiveText(
                    cues = externalSubtitleCues,
                    playbackPositionMs = p.currentPosition.coerceAtLeast(0L),
                    offsetMs = subtitleOffsetMs
                )
                if (nextText != activeExternalCueText) {
                    activeExternalCueText = nextText
                }
            }
            delay(250L)
        }
    }

    LaunchedEffect(showOsd, showAutoNextOverlay) {
        if (showAutoNextOverlay) {
            runCatching { autoNextBtnFocusRequester.requestFocus() }
        } else if (showOsd) {
            runCatching { playPauseBtnFocusRequester.requestFocus() }
        } else {
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    BackHandler {
        when {
            showAutoNextOverlay -> {
                showAutoNextOverlay = false
                onExitPlayer()
            }
            showOsd -> showOsd = false
            else -> {
                if (!completedCurrentMedia) {
                    onSaveProgress(currentPosMs, durationMs)
                }
                onExitPlayer()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .clickable {
                if (showOsd) showOsd = false else touchOsd()
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.MediaPlayPause -> {
                        activePlayer.playWhenReady = !activePlayer.playWhenReady
                        touchOsd()
                        true
                    }

                    Key.DirectionLeft -> {
                        if (!showOsd) {
                            val target = (activePlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            activePlayer.seekTo(target)
                            currentPosMs = target
                            touchOsd()
                            true
                        } else {
                            touchOsd()
                            false
                        }
                    }

                    Key.DirectionRight -> {
                        if (!showOsd) {
                            val maxDur = activePlayer.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                            val target = (activePlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                            activePlayer.seekTo(target)
                            currentPosMs = target
                            touchOsd()
                            true
                        } else {
                            touchOsd()
                            false
                        }
                    }

                    Key.DirectionUp, Key.DirectionDown, Key.Menu -> {
                        if (!showOsd) {
                            touchOsd()
                            true
                        } else {
                            lastUserInteractionMs = System.currentTimeMillis()
                            false
                        }
                    }

                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!showOsd) {
                            activePlayer.playWhenReady = !activePlayer.playWhenReady
                            touchOsd()
                            true
                        } else {
                            lastUserInteractionMs = System.currentTimeMillis()
                            false
                        }
                    }

                    else -> false
                }
            }
    ) {
        // 1. Hardware SurfaceView / Media3 PlayerView for 4K HDR10 & Dolby Vision plane rendering
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                    player = activePlayer
                }
            },
            update = { view ->
                if (view.player !== activePlayer) {
                    view.player = activePlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Cinema External / Online Subtitle Overlay (supports live ±0.2s sync offset without rebuffer!)
        activeExternalCueText?.let { subText ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = if (showOsd) 178.dp else 46.dp,
                        start = 64.dp,
                        end = 64.dp
                    )
                    .background(Color(0xAA080A0F), RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(
                    text = subText,
                    color = Color.White,
                    fontSize = settings.subtitleFontSizeSp.sp,
                    lineHeight = (settings.subtitleFontSizeSp * 1.35f).sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }

        // 3. Buffering Spinner
        if (isBuffering) {
            CircularProgressIndicator(
                color = InfuseColors.AmberPrimary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // 4. Error Banner with one-click FFmpeg Software Fallback rescue!
        playbackError?.let { errText ->
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(36.dp)
                    .widthIn(max = 620.dp),
                shape = RoundedCornerShape(18.dp),
                color = InfuseColors.SurfaceDark,
                border = BorderStroke(1.dp, InfuseColors.ErrorCoral)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("播放遇到解码或网络问题", color = InfuseColors.ErrorCoral, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(errText, color = InfuseColors.TextSecondary, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (activePriority != DecoderPriority.FFMPEG_FIRST) {
                            TvFocusButton(
                                text = "切换 FFmpeg 软解重试",
                                isPrimary = true,
                                onClick = {
                                    activePriority = DecoderPriority.FFMPEG_FIRST
                                    activePassthrough = false
                                }
                            )
                        }
                        TvFocusButton(text = "返回详情页", onClick = onExitPlayer)
                    }
                }
            }
        }

        // 5. Top-Left Dolby Vision / HDR / Codec Diagnostic Panel ("音画诊断 Nerd Stats")
        AnimatedVisibility(
            visible = showNerdStats,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(28.dp)
        ) {
            NerdStatsOverlayCard(
                diagnostics = diagnostics,
                decoderPriority = activePriority,
                subtitleOffsetMs = subtitleOffsetMs
            )
        }

        // 6. Infuse Glassmorphic Top Header & Bottom Cinema OSD
        AnimatedVisibility(
            visible = showOsd,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top title & dynamic range status bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xDD080A0F), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 42.dp, vertical = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = mediaItem.title,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = buildString {
                                append(diagnostics.resolution)
                                if (diagnostics.frameRate > 0f) {
                                    append(" · %.3f fps".format(diagnostics.frameRate))
                                }
                                externalSubtitleLabel?.let { append(" · 外挂字幕: $it") }
                                if (subtitleOffsetMs != 0L) {
                                    append(" · 字幕偏移 %+.1fs".format(subtitleOffsetMs / 1000.0))
                                }
                            },
                            color = InfuseColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormatBadgePill(diagnostics.dynamicRange)
                        FormatBadgePill(diagnostics.audioCodec)
                        FormatBadgePill(diagnostics.outputMode)
                    }
                }

                // Bottom Playback Timeline & Remote Pill Bar
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xEE080A0F))
                            )
                        )
                        .padding(horizontal = 42.dp, vertical = 26.dp)
                ) {
                    val fraction = if (durationMs > 0L) {
                        (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = formatDurationMs(currentPosMs),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp),
                            color = InfuseColors.AmberPrimary,
                            trackColor = Color(0x44FFFFFF)
                        )
                        Text(
                            text = formatDurationMs(durationMs),
                            color = InfuseColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvFocusButton(
                            text = if (isPlaying) "暂停" else "播放",
                            icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            isPrimary = true,
                            onClick = {
                                activePlayer.playWhenReady = !activePlayer.playWhenReady
                                touchOsd()
                            },
                            modifier = Modifier.focusRequester(playPauseBtnFocusRequester)
                        )
                        TvFocusButton(
                            text = "-10s",
                            icon = Icons.Default.Replay10,
                            onClick = {
                                activePlayer.seekTo((activePlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                touchOsd()
                            }
                        )
                        TvFocusButton(
                            text = "+10s",
                            icon = Icons.Default.Forward10,
                            onClick = {
                                val maxDur = activePlayer.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                                activePlayer.seekTo((activePlayer.currentPosition + 10_000L).coerceAtMost(maxDur))
                                touchOsd()
                            }
                        )
                        if (nextEpisode != null && onPlayNextEpisode != null && nextEpisode.id != mediaItem.id) {
                            TvFocusButton(
                                text = "下一集 (${nextEpisode.episodeTag ?: "续播"})",
                                icon = Icons.Default.SkipNext,
                                onClick = { onPlayNextEpisode(nextEpisode.id) }
                            )
                        }
                        TvFocusButton(
                            text = "音轨 (${audioTracks.size})",
                            icon = Icons.Default.Audiotrack,
                            onClick = { showAudioDialog = true }
                        )
                        TvFocusButton(
                            text = "字幕与在线搜字幕",
                            icon = Icons.Default.Subtitles,
                            onClick = { showSubtitleMenuDialog = true }
                        )
                        TvFocusButton(
                            text = "字幕偏移 (%+.1fs)".format(subtitleOffsetMs / 1000.0),
                            icon = Icons.Default.Schedule,
                            onClick = {
                                // Cycle or open fine sync dialog
                                showSubtitleMenuDialog = true
                            }
                        )
                        TvFocusButton(
                            text = "解码与直通",
                            icon = Icons.Default.Memory,
                            onClick = { showDecoderSwitchDialog = true }
                        )
                        TvFocusButton(
                            text = if (showNerdStats) "隐藏诊断" else "杜比诊断",
                            icon = Icons.Default.Info,
                            isSelected = showNerdStats,
                            onClick = {
                                showNerdStats = !showNerdStats
                                touchOsd()
                            }
                        )
                    }
                }
            }
        }

        // 7. Infuse Episode Finished -> Auto-Next Countdown Card
        if (showAutoNextOverlay && nextEpisode != null && onPlayNextEpisode != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(40.dp)
                    .widthIn(max = 460.dp),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xF0131824),
                border = BorderStroke(1.5.dp, InfuseColors.AmberPrimary)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "本集已播放完毕 · ${autoNextCountdownSec} 秒后自动连播下一集",
                        color = InfuseColors.AmberGlow,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = buildString {
                            append(nextEpisode.episodeTag ?: "下一集")
                            if (!settings.hideSpoilers && !nextEpisode.episodeTitle.isNullOrBlank()) {
                                append(" · ${nextEpisode.episodeTitle}")
                            } else {
                                append(" · ${nextEpisode.title}")
                            }
                        },
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvFocusButton(
                            text = "立即播放下一集",
                            icon = Icons.Default.SkipNext,
                            isPrimary = true,
                            onClick = {
                                showAutoNextOverlay = false
                                onPlayNextEpisode(nextEpisode.id)
                            },
                            modifier = Modifier.focusRequester(autoNextBtnFocusRequester)
                        )
                        TvFocusButton(
                            text = "返回详情页",
                            onClick = {
                                showAutoNextOverlay = false
                                onExitPlayer()
                            }
                        )
                    }
                }
            }
        }
    }

    // Audio Track Selection Modal
    if (showAudioDialog) {
        TrackPickerDialog(
            title = "切换音轨",
            options = audioTracks,
            onSelect = { opt ->
                controller.selectAudioTrack(opt)
                showAudioDialog = false
            },
            onDismiss = { showAudioDialog = false }
        )
    }

    // Subtitle Selection, Sync Offset (±0.2s), and Online Search Modal
    if (showSubtitleMenuDialog) {
        SubtitleControlDialog(
            embeddedTracks = embeddedSubtitles,
            externalSubtitleLabel = externalSubtitleLabel,
            subtitleOffsetMs = subtitleOffsetMs,
            onAdjustOffset = { deltaMs ->
                subtitleOffsetMs = if (deltaMs == 0L) 0L else (subtitleOffsetMs + deltaMs).coerceIn(-15_000L, 15_000L)
            },
            onSelectEmbedded = { track ->
                externalSubtitleCues = emptyList()
                externalSubtitleLabel = null
                onAttachSubtitlePath(null)
                controller.selectEmbeddedSubtitleTrack(track)
                showSubtitleMenuDialog = false
            },
            onDisableAllSubtitles = {
                externalSubtitleCues = emptyList()
                externalSubtitleLabel = null
                controller.selectEmbeddedSubtitleTrack(null)
                showSubtitleMenuDialog = false
            },
            onOpenOnlineSearch = {
                showSubtitleMenuDialog = false
                showOnlineSubtitleDialog = true
            },
            onDismiss = { showSubtitleMenuDialog = false }
        )
    }

    // Live In-Player Online Subtitle Search Modal
    if (showOnlineSubtitleDialog) {
        OnlineSubtitleDialog(
            mediaItem = mediaItem,
            settings = settings,
            subtitleRepository = subtitleRepository,
            onSubtitleDownloaded = { downloaded ->
                externalSubtitleCues = TimedSubtitleParser.parse(downloaded.utf8Content, downloaded.extension)
                externalSubtitleLabel = downloaded.displayTitle
                subtitleOffsetMs = 0L
                controller.selectEmbeddedSubtitleTrack(null)
                onAttachSubtitlePath(downloaded.localFilePath)
                showOnlineSubtitleDialog = false
            },
            onDismiss = { showOnlineSubtitleDialog = false }
        )
    }

    // Live Decoder Mode & HDMI Passthrough Switch Modal
    if (showDecoderSwitchDialog) {
        DecoderSwitchDialog(
            currentPriority = activePriority,
            passthroughEnabled = activePassthrough,
            onApply = { newPriority, newPassthrough ->
                currentPosMs = activePlayer.currentPosition.coerceAtLeast(0L)
                activePriority = newPriority
                activePassthrough = newPassthrough
                showDecoderSwitchDialog = false
            },
            onDismiss = { showDecoderSwitchDialog = false }
        )
    }
}

@Composable
private fun NerdStatsOverlayCard(
    diagnostics: PlaybackDiagnostics,
    decoderPriority: DecoderPriority,
    subtitleOffsetMs: Long
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xD90D111A),
        border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "tv_for_nas 音画链路实时诊断",
                color = InfuseColors.AmberGlow,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text("视频编码: ${diagnostics.videoCodec} (${diagnostics.resolution} @ ${"%.3f".format(diagnostics.frameRate)} fps)", color = Color.White, fontSize = 12.sp)
            Text("动态范围: ${diagnostics.dynamicRange}", color = if (diagnostics.isDolbyVision) InfuseColors.DolbyGold else InfuseColors.AtmosCyan, fontSize = 12.sp)
            Text("视频解码器: ${diagnostics.videoDecoder}", color = InfuseColors.TextSecondary, fontSize = 12.sp)
            Text("音频编码: ${diagnostics.audioCodec} · ${diagnostics.audioChannels}", color = Color.White, fontSize = 12.sp)
            Text("音频解码/输出: ${diagnostics.audioDecoder} → ${diagnostics.outputMode}", color = InfuseColors.TextSecondary, fontSize = 12.sp)
            Text("解码策略: ${decoderPriority.label} · 丢帧: ${diagnostics.droppedVideoFrames} · 字幕偏移: ${subtitleOffsetMs}ms", color = InfuseColors.TextMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun TrackPickerDialog(
    title: String,
    options: List<TrackOption>,
    onSelect: (TrackOption) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.95f),
            shape = RoundedCornerShape(18.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                if (options.isEmpty()) {
                    Text("当前片源未检测到可选音轨", color = InfuseColors.TextSecondary, fontSize = 14.sp)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(options, key = { it.id }) { opt ->
                            TvFocusButton(
                                text = "${if (opt.isSelected) "✓ " else ""}${opt.label}  (${opt.detail})",
                                isSelected = opt.isSelected,
                                onClick = { onSelect(opt) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                TvFocusButton(text = "关闭", onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun SubtitleControlDialog(
    embeddedTracks: List<TrackOption>,
    externalSubtitleLabel: String?,
    subtitleOffsetMs: Long,
    onAdjustOffset: (Long) -> Unit,
    onSelectEmbedded: (TrackOption) -> Unit,
    onDisableAllSubtitles: () -> Unit,
    onOpenOnlineSearch: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.98f),
            shape = RoundedCornerShape(20.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("字幕控制与在线匹配", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)

                TvFocusButton(
                    text = "在线搜索并下载字幕 (射手网 / OpenSubtitles / NAS 同目录)",
                    icon = Icons.Default.Subtitles,
                    isPrimary = true,
                    onClick = onOpenOnlineSearch,
                    modifier = Modifier.fillMaxWidth()
                )

                externalSubtitleLabel?.let { activeExt ->
                    Text(
                        text = "当前外挂字幕：$activeExt",
                        color = InfuseColors.SuccessGreen,
                        fontSize = 13.sp
                    )
                }

                // Live ±0.2s / ±1.0s sync offset controls
                Text(
                    text = "外挂字幕时间轴微调（当前：%+.1f 秒，正值延后，负值提前）：".format(subtitleOffsetMs / 1000.0),
                    color = InfuseColors.TextSecondary,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvFocusButton(text = "-1.0s", onClick = { onAdjustOffset(-1000L) })
                    TvFocusButton(text = "-0.2s", onClick = { onAdjustOffset(-200L) })
                    TvFocusButton(text = "重置 0.0s", onClick = { onAdjustOffset(0L) })
                    TvFocusButton(text = "+0.2s", onClick = { onAdjustOffset(+200L) })
                    TvFocusButton(text = "+1.0s", onClick = { onAdjustOffset(+1000L) })
                }

                if (embeddedTracks.isNotEmpty()) {
                    Text("片源内封字幕轨：", color = InfuseColors.TextSecondary, fontSize = 13.sp)
                    LazyColumn(
                        modifier = Modifier.height(140.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(embeddedTracks, key = { it.id }) { opt ->
                            val selected = externalSubtitleLabel == null && opt.isSelected
                            TvFocusButton(
                                text = "${if (selected) "✓ " else ""}${opt.label} (${opt.detail})",
                                isSelected = selected,
                                onClick = { onSelectEmbedded(opt) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TvFocusButton(text = "关闭字幕显示", onClick = onDisableAllSubtitles)
                    TvFocusButton(text = "返回播放", onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun DecoderSwitchDialog(
    currentPriority: DecoderPriority,
    passthroughEnabled: Boolean,
    onApply: (DecoderPriority, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("当前播放解码器与 HDMI 源码直通", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                DecoderPriority.entries.forEach { mode ->
                    TvFocusButton(
                        text = "${if (currentPriority == mode) "✓ " else ""}${mode.label}",
                        isSelected = currentPriority == mode,
                        onClick = { onApply(mode, passthroughEnabled) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                TvFocusButton(
                    text = if (passthroughEnabled) "HDMI 源码直通：已开启 (点击切换为 PCM 软解)" else "HDMI 源码直通：已关闭 (点击开启全景声/DTS 直通)",
                    isSelected = passthroughEnabled,
                    onClick = { onApply(currentPriority, !passthroughEnabled) },
                    modifier = Modifier.fillMaxWidth()
                )
                TvFocusButton(text = "关闭", onClick = onDismiss)
            }
        }
    }
}

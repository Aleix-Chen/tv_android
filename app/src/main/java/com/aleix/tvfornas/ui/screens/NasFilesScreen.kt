package com.aleix.tvfornas.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aleix.tvfornas.data.local.MediaLibraryRepository
import com.aleix.tvfornas.data.local.NasServerEntity
import com.aleix.tvfornas.data.metadata.MediaFilenameParser
import com.aleix.tvfornas.data.nas.DiscoveredNasHost
import com.aleix.tvfornas.data.nas.DiscoveredSmbShare
import com.aleix.tvfornas.data.nas.LanNasDiscoveryScanner
import com.aleix.tvfornas.data.nas.NasFileEntry
import com.aleix.tvfornas.data.nas.NasServerConfig
import com.aleix.tvfornas.data.nas.SmbNasClient
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.components.formatFileSize
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.launch

@Composable
fun NasFilesScreen(
    servers: List<NasServerEntity>,
    tmdbApiKey: String,
    smbNasClient: SmbNasClient,
    lanNasDiscoveryScanner: LanNasDiscoveryScanner,
    libraryRepository: MediaLibraryRepository,
    entryFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    autoOpenDiscovery: Boolean = false,
    onOpenMediaDetail: (Long) -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedServer by remember(servers) { mutableStateOf(servers.firstOrNull()) }
    var currentPath by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<NasFileEntry>>(emptyList()) }
    var isLoadingDir by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var isScanningLibrary by remember { mutableStateOf(false) }
    var scanProgressText by remember { mutableStateOf("") }
    var scanProgressFraction by remember { mutableFloatStateOf(0f) }

    var showLanDiscoveryDialog by remember { mutableStateOf(false) }
    var showAddServerDialog by remember { mutableStateOf(false) }
    var prefillConfig by remember { mutableStateOf<NasServerConfig?>(null) }
    var showDirectUrlDialog by remember { mutableStateOf(false) }
    var consumedAutoOpen by rememberSaveable { mutableStateOf(false) }

    fun loadFolder(server: NasServerEntity, path: String) {
        scope.launch {
            isLoadingDir = true
            statusBanner = null
            smbNasClient.listDirectory(server.toConfig(), path)
                .onSuccess { list ->
                    currentPath = path
                    entries = list
                }
                .onFailure { err ->
                    statusBanner = "读取共享目录失败：${err.message}"
                    entries = emptyList()
                }
            isLoadingDir = false
        }
    }

    fun triggerFullScrape(config: NasServerConfig) {
        if (isScanningLibrary) return
        scope.launch {
            isScanningLibrary = true
            scanProgressFraction = 0f
            scanProgressText = "正在扫描 ${config.name}..."
            libraryRepository.scanAndScrapeServer(
                config = config,
                tmdbApiKey = tmdbApiKey,
                onProgress = { cur, total, title ->
                    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                        scanProgressFraction = if (total > 0) cur.toFloat() / total else 0f
                        scanProgressText = "正在联网拉取豆瓣评分与封面 ($cur/$total): $title"
                    }
                }
            ).onSuccess { summary ->
                statusBanner = "扫描完成：共入库 ${summary.totalDiscovered} 部视频，自动刮削豆瓣评分与海报 ${summary.metadataMatchedCount} 部"
            }.onFailure { err ->
                statusBanner = "扫描失败：${err.message}"
            }
            isScanningLibrary = false
        }
    }

    LaunchedEffect(autoOpenDiscovery) {
        if (autoOpenDiscovery && !consumedAutoOpen) {
            consumedAutoOpen = true
            showLanDiscoveryDialog = true
        }
    }

    LaunchedEffect(selectedServer?.id) {
        val srv = selectedServer
        if (srv != null) {
            loadFolder(srv, srv.basePath)
        } else {
            entries = emptyList()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp, start = 48.dp, end = 48.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Left Sidebar: Automatic LAN Discovery + Saved SMB NAS Servers
        Surface(
            modifier = Modifier
                .width(340.dp)
                .fillMaxHeight(),
            shape = RoundedCornerShape(18.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "局域网共享网盘 (NAS)",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "支持自动发现群晖 / 飞牛 fnOS / 威联通 / 极空间 / 绿联 / Windows SMB",
                    color = InfuseColors.TextMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(14.dp))

                TvFocusButton(
                    text = "自动搜索局域网 NAS",
                    icon = Icons.Default.TravelExplore,
                    isPrimary = true,
                    onClick = { showLanDiscoveryDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(entryFocusRequester)
                        .focusProperties { up = topBarFocusRequester }
                )

                Spacer(Modifier.height(8.dp))

                TvFocusButton(
                    text = "手动添加 SMB 服务器",
                    icon = Icons.Default.Add,
                    onClick = {
                        prefillConfig = null
                        showAddServerDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                TvFocusButton(
                    text = "播放直链 URL (HTTP/Alist)",
                    icon = Icons.Default.Link,
                    onClick = { showDirectUrlDialog = true },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(16.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(servers, key = { it.id }) { srv ->
                        val isSelected = selectedServer?.id == srv.id
                        ServerListRow(
                            server = srv,
                            isSelected = isSelected,
                            onSelect = {
                                selectedServer = srv
                                loadFolder(srv, srv.basePath)
                            },
                            onDelete = {
                                scope.launch {
                                    libraryRepository.deleteServer(srv)
                                    if (selectedServer?.id == srv.id) {
                                        selectedServer = servers.firstOrNull { it.id != srv.id }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Right Pane: Folder Browser & Scrape Controls
        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            shape = RoundedCornerShape(18.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                val activeServer = selectedServer
                if (activeServer == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TravelExplore,
                                contentDescription = null,
                                tint = InfuseColors.AmberPrimary,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "自动搜索局域网内的 NAS 共享网盘",
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "无需手动输入 IP 地址和共享文件夹名，一键扫描同一 Wi-Fi/有线网段内的所有 NAS 与电脑共享目录。",
                                color = InfuseColors.TextSecondary,
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            TvFocusButton(
                                text = "立即扫描局域网共享服务器",
                                icon = Icons.Default.TravelExplore,
                                isPrimary = true,
                                onClick = { showLanDiscoveryDialog = true },
                                modifier = Modifier.focusProperties { up = topBarFocusRequester }
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${activeServer.name}  (smb://${activeServer.host}/${activeServer.shareName})",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "当前路径：/${currentPath.ifBlank { "" }}",
                                color = InfuseColors.AmberGlow,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (currentPath.isNotBlank() && currentPath != activeServer.basePath) {
                                TvFocusButton(
                                    text = "上一级",
                                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                                    onClick = {
                                        val parent = currentPath.trim('/').substringBeforeLast('/', "")
                                        loadFolder(activeServer, parent)
                                    },
                                    modifier = Modifier.focusProperties { up = topBarFocusRequester }
                                )
                            }
                            TvFocusButton(
                                text = if (isScanningLibrary) "豆瓣刮削中..." else "扫描刮削至海报墙",
                                icon = Icons.Default.Refresh,
                                modifier = Modifier.focusProperties { up = topBarFocusRequester },
                                onClick = { triggerFullScrape(activeServer.toConfig()) }
                            )
                        }
                    }

                    if (isScanningLibrary) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { scanProgressFraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = InfuseColors.AmberPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(text = scanProgressText, color = InfuseColors.TextSecondary, fontSize = 12.sp)
                    }

                    statusBanner?.let { msg ->
                        Spacer(Modifier.height(10.dp))
                        Text(text = msg, color = InfuseColors.AtmosCyan, fontSize = 13.sp)
                    }

                    Spacer(Modifier.height(14.dp))

                    if (isLoadingDir) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = InfuseColors.AmberPrimary)
                        }
                    } else if (entries.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("此目录下暂无视频或子文件夹", color = InfuseColors.TextMuted)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(entries, key = { it.relativePath }) { entry ->
                                FileBrowserRow(
                                    entry = entry,
                                    onClick = {
                                        if (entry.isDirectory) {
                                            loadFolder(activeServer, entry.relativePath)
                                        } else if (entry.isVideo) {
                                            scope.launch {
                                                val item = libraryRepository.ensureMediaItemForFile(
                                                    entry = entry,
                                                    tmdbApiKey = tmdbApiKey
                                                )
                                                onOpenMediaDetail(item.id)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLanDiscoveryDialog) {
        LanNasDiscoveryDialog(
            scanner = lanNasDiscoveryScanner,
            smbNasClient = smbNasClient,
            onDismiss = { showLanDiscoveryDialog = false },
            onMountShare = { config, autoScrape ->
                scope.launch {
                    val saved = libraryRepository.saveServer(config)
                    selectedServer = NasServerEntity.fromConfig(saved)
                    showLanDiscoveryDialog = false
                    statusBanner = "已自动连接 ${saved.name} (smb://${saved.host}/${saved.shareName})"
                    if (autoScrape) {
                        triggerFullScrape(saved)
                    }
                }
            },
            onFallbackManualConfig = { partialConfig ->
                showLanDiscoveryDialog = false
                prefillConfig = partialConfig
                showAddServerDialog = true
            }
        )
    }

    if (showAddServerDialog) {
        AddSmbServerDialog(
            smbNasClient = smbNasClient,
            initialConfig = prefillConfig,
            onDismiss = { showAddServerDialog = false },
            onSave = { config ->
                scope.launch {
                    val saved = libraryRepository.saveServer(config)
                    selectedServer = NasServerEntity.fromConfig(saved)
                    showAddServerDialog = false
                    statusBanner = "已添加服务器 ${saved.name}，可浏览目录或点击右上角「扫描刮削至海报墙」"
                }
            }
        )
    }

    if (showDirectUrlDialog) {
        DirectStreamUrlDialog(
            onDismiss = { showDirectUrlDialog = false },
            onPlayUrl = { title, url ->
                scope.launch {
                    val syntheticEntry = NasFileEntry(
                        name = title.ifBlank { url.substringAfterLast('/').ifBlank { "DirectStream.mp4" } },
                        relativePath = url,
                        uri = url.trim(),
                        isDirectory = false,
                        serverId = 0L
                    )
                    val item = libraryRepository.ensureMediaItemForFile(syntheticEntry, tmdbApiKey)
                    showDirectUrlDialog = false
                    onOpenMediaDetail(item.id)
                }
            }
        )
    }
}

/**
 * Two-step TV Remote-friendly LAN NAS Auto-Discovery & Share Folder Picker Dialog:
 * Step 1: Automatically scans local LAN via mDNS + WS-Discovery + /24 SMB/NetBIOS sweep.
 * Step 2: Clicking any discovered NAS automatically lists its SMB shared folders (Guest first, or Account login),
 *         allowing 1-click mount + automatic Douban poster wall scraping!
 */
@Composable
private fun LanNasDiscoveryDialog(
    scanner: LanNasDiscoveryScanner,
    smbNasClient: SmbNasClient,
    onDismiss: () -> Unit,
    onMountShare: (config: NasServerConfig, autoScrapeNow: Boolean) -> Unit,
    onFallbackManualConfig: (NasServerConfig) -> Unit
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var isScanningLan by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableFloatStateOf(0f) }
    var scanStatusText by remember { mutableStateOf("准备扫描局域网...") }
    var discoveredHosts by remember { mutableStateOf<List<DiscoveredNasHost>>(emptyList()) }

    var selectedHost by remember { mutableStateOf<DiscoveredNasHost?>(null) }
    var isFetchingShares by remember { mutableStateOf(false) }
    var discoveredShares by remember { mutableStateOf<List<DiscoveredSmbShare>>(emptyList()) }
    var shareMessage by remember { mutableStateOf<String?>(null) }

    var showCredentialInputs by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    val loginBtnRequester = remember { FocusRequester() }

    fun startLanScan() {
        if (isScanningLan) return
        scope.launch {
            isScanningLan = true
            scanProgress = 0.04f
            scanStatusText = "正在搜索局域网内的 NAS 服务器与共享网盘..."
            scanner.scanLan { progress, status, currentList ->
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                    scanProgress = progress
                    scanStatusText = status
                    discoveredHosts = currentList
                }
            }
            isScanningLan = false
        }
    }

    fun fetchSharesForHost(host: DiscoveredNasHost, asGuest: Boolean) {
        if (!host.supportsSmb) {
            shareMessage = "该设备仅检测到 HTTP/Alist/WebDAV 服务 (${host.httpEndpoint ?: host.ip})，无 SMB 445 共享"
            discoveredShares = emptyList()
            return
        }
        scope.launch {
            isFetchingShares = true
            shareMessage = if (asGuest) {
                "正在尝试免密读取 ${host.displayTitle} 的共享文件夹列表..."
            } else {
                "正在使用账号 $username 读取 ${host.displayTitle} 的共享文件夹..."
            }
            smbNasClient.listServerShares(
                host = host.ip,
                port = host.smbPort,
                username = if (asGuest) "" else username.trim(),
                password = if (asGuest) "" else password,
                isGuest = asGuest
            ).onSuccess { shares ->
                discoveredShares = shares
                if (shares.isEmpty()) {
                    showCredentialInputs = true
                    shareMessage = "匿名登录未看到公开目录，请输入该 NAS 的 SMB 用户名与密码以显示私有共享目录"
                } else {
                    shareMessage = "共自动识别到 ${shares.size} 个共享文件夹，按确定键即可一键挂载："
                }
            }.onFailure { err ->
                discoveredShares = emptyList()
                showCredentialInputs = true
                shareMessage = "需要 NAS 登录权限（或未开放匿名枚举）：请输入 SMB 用户名与密码后点击「读取共享列表」"
            }
            isFetchingShares = false
        }
    }

    LaunchedEffect(Unit) {
        startLanScan()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.76f),
            shape = RoundedCornerShape(22.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            val activeHost = selectedHost
            if (activeHost == null) {
                // STEP 1: Discovered LAN NAS Devices List
                Column(
                    modifier = Modifier.padding(26.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "自动搜索局域网共享网盘 (NAS)",
                                color = Color.White,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = scanStatusText,
                                color = InfuseColors.AmberGlow,
                                fontSize = 13.sp
                            )
                        }

                        TvFocusButton(
                            text = if (isScanningLan) "扫描中..." else "重新扫描",
                            icon = Icons.Default.Refresh,
                            onClick = { startLanScan() }
                        )
                    }

                    if (isScanningLan) {
                        LinearProgressIndicator(
                            progress = { scanProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp),
                            color = InfuseColors.AmberPrimary
                        )
                    }

                    if (discoveredHosts.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isScanningLan) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = InfuseColors.AmberPrimary)
                                    Spacer(Modifier.height(12.dp))
                                    Text("正在通过 mDNS、WSD 与局域网段探测 NAS 设备...", color = InfuseColors.TextSecondary, fontSize = 13.sp)
                                }
                            } else {
                                Text(
                                    text = "未在同一网段发现开启 SMB (445) 的 NAS，请确认电视与 NAS 处于同一局域网或使用手动添加",
                                    color = InfuseColors.TextMuted,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(discoveredHosts, key = { it.ip }) { host ->
                                DiscoveredHostCard(
                                    host = host,
                                    onClick = {
                                        selectedHost = host
                                        discoveredShares = emptyList()
                                        showCredentialInputs = false
                                        fetchSharesForHost(host, asGuest = username.isBlank())
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TvFocusButton(text = "关闭", onClick = onDismiss)
                    }
                }
            } else {
                // STEP 2: Automatic SMB Shared Folders Picker for Selected NAS Host
                Column(
                    modifier = Modifier.padding(26.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TvFocusButton(
                                text = "返回设备列表",
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                onClick = { selectedHost = null }
                            )
                            Column {
                                Text(
                                    text = activeHost.displayTitle,
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${activeHost.vendorLabel} · ${activeHost.discoveryMethod}",
                                    color = InfuseColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        TvFocusButton(
                            text = if (showCredentialInputs) "收起账号登录" else "输入账号密码登录",
                            icon = Icons.Default.LockOpen,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            onClick = { showCredentialInputs = !showCredentialInputs }
                        )
                    }

                    if (showCredentialInputs) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("NAS 用户名") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                                            runCatching { loginBtnRequester.requestFocus() }
                                                .onFailure { focusManager.moveFocus(FocusDirection.Down) }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("NAS 密码") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier
                                    .weight(1f)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown) {
                                            runCatching { loginBtnRequester.requestFocus() }
                                                .onFailure { focusManager.moveFocus(FocusDirection.Down) }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            )
                            TvFocusButton(
                                text = if (isFetchingShares) "读取中..." else "读取共享列表",
                                isPrimary = true,
                                onClick = { fetchSharesForHost(activeHost, asGuest = username.isBlank()) },
                                modifier = Modifier.focusRequester(loginBtnRequester)
                            )
                        }
                    }

                    shareMessage?.let {
                        Text(text = it, color = InfuseColors.AmberGlow, fontSize = 13.sp)
                    }

                    if (isFetchingShares) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = InfuseColors.AmberPrimary)
                        }
                    } else if (discoveredShares.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(discoveredShares, key = { it.name }) { share ->
                                fun buildShareConfig(): NasServerConfig {
                                    val cleanHostName = activeHost.hostName.takeIf { it.isNotBlank() && it != activeHost.ip }
                                        ?: activeHost.vendorLabel.substringBefore(" ")
                                    val guestMode = username.isBlank()
                                    return NasServerConfig(
                                        name = "$cleanHostName · ${share.name}",
                                        host = activeHost.ip,
                                        port = activeHost.smbPort,
                                        shareName = share.name,
                                        basePath = "",
                                        username = if (guestMode) "" else username.trim(),
                                        password = if (guestMode) "" else password,
                                        isGuest = guestMode
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    DiscoveredShareRow(
                                        share = share,
                                        onClick = { onMountShare(buildShareConfig(), true) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    TvFocusButton(
                                        text = "仅挂载",
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                        onClick = { onMountShare(buildShareConfig(), false) }
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvFocusButton(
                            text = "手动输入隐藏共享目录名",
                            onClick = {
                                val guestMode = username.isBlank()
                                onFallbackManualConfig(
                                    NasServerConfig(
                                        name = activeHost.hostName.ifBlank { "家庭 NAS" },
                                        host = activeHost.ip,
                                        port = activeHost.smbPort,
                                        shareName = "",
                                        username = if (guestMode) "" else username.trim(),
                                        password = if (guestMode) "" else password,
                                        isGuest = guestMode
                                    )
                                )
                            }
                        )
                        TvFocusButton(text = "关闭", onClick = onDismiss)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveredHostCard(
    host: DiscoveredNasHost,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = if (focused) 1.02f else 1f
                scaleX = s
                scaleY = s
            }
            .onFocusChanged { focused = it.hasFocus }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = RoundedCornerShape(14.dp),
        color = if (focused) Color(0xFF263047) else InfuseColors.SurfaceElevated,
        border = BorderStroke(
            width = if (focused) 2.5.dp else 1.dp,
            color = if (focused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Dns,
                    contentDescription = null,
                    tint = InfuseColors.AmberPrimary,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = host.displayTitle,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FormatBadgePill(host.vendorLabel)
                        if (host.supportsSmb) {
                            FormatBadgePill("SMB:${host.smbPort}")
                        }
                        host.httpEndpoint?.let { FormatBadgePill("Web/Alist") }
                        FormatBadgePill(host.discoveryMethod)
                    }
                }
            }

            Text(
                text = "连接并读取目录 →",
                color = if (focused) InfuseColors.AmberGlow else InfuseColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun DiscoveredShareRow(
    share: DiscoveredSmbShare,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .onFocusChanged { focused = it.hasFocus }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = RoundedCornerShape(12.dp),
        color = if (focused) Color(0xFF263047) else InfuseColors.SurfaceElevated,
        border = BorderStroke(
            width = if (focused) 2.dp else 1.dp,
            color = if (focused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Default.FolderShared,
                    contentDescription = null,
                    tint = InfuseColors.AmberPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = share.name,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (share.remark.isNotBlank()) {
                        Text(
                            text = share.remark,
                            color = InfuseColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Text(
                text = "一键挂载并刮削海报 →",
                color = if (focused) InfuseColors.AmberGlow else InfuseColors.AtmosCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ServerListRow(
    server: NasServerEntity,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { focused = it.hasFocus }
                .clickable { onSelect() },
            shape = RoundedCornerShape(12.dp),
            color = when {
                focused -> Color(0xFF273046)
                isSelected -> Color(0x28F5A623)
                else -> InfuseColors.SurfaceElevated
            },
            border = BorderStroke(
                width = if (focused || isSelected) 2.dp else 1.dp,
                color = when {
                    focused -> InfuseColors.AmberGlow
                    isSelected -> InfuseColors.AmberPrimary
                    else -> InfuseColors.BorderSubtle
                }
            )
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Dns,
                    contentDescription = null,
                    tint = InfuseColors.AmberPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = server.name,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${server.host}/${server.shareName}",
                        color = InfuseColors.TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        TvFocusButton(
            text = "删",
            icon = Icons.Default.Delete,
            onClick = onDelete
        )
    }
}

@Composable
private fun FileBrowserRow(
    entry: NasFileEntry,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val badges = remember(entry.name) {
        if (entry.isVideo) MediaFilenameParser.parse(entry.name).allBadges.take(4) else emptyList()
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.hasFocus }
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = if (focused) Color(0xFF242D40) else InfuseColors.SurfaceElevated,
        border = BorderStroke(
            width = if (focused) 2.dp else 1.dp,
            color = if (focused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = when {
                        entry.isDirectory -> Icons.Default.Folder
                        entry.isSubtitle -> Icons.Default.Subtitles
                        else -> Icons.Default.Movie
                    },
                    contentDescription = null,
                    tint = when {
                        entry.isDirectory -> InfuseColors.AmberPrimary
                        entry.isSubtitle -> InfuseColors.AtmosCyan
                        else -> InfuseColors.TextPrimary
                    },
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = entry.name,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                badges.forEach { FormatBadgePill(it) }
                if (!entry.isDirectory) {
                    Text(
                        text = formatFileSize(entry.sizeBytes),
                        color = InfuseColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun AddSmbServerDialog(
    smbNasClient: SmbNasClient,
    initialConfig: NasServerConfig? = null,
    onDismiss: () -> Unit,
    onSave: (NasServerConfig) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initialConfig?.name ?: "家庭 NAS") }
    var host by remember { mutableStateOf(initialConfig?.host ?: "192.168.31.") }
    var port by remember { mutableStateOf((initialConfig?.port ?: 445).toString()) }
    var shareName by remember { mutableStateOf(initialConfig?.shareName ?: "video") }
    var basePath by remember { mutableStateOf(initialConfig?.basePath ?: "") }
    var isGuest by remember { mutableStateOf(initialConfig?.isGuest ?: false) }
    var username by remember { mutableStateOf(initialConfig?.username ?: "") }
    var password by remember { mutableStateOf(initialConfig?.password ?: "") }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var isTesting by remember { mutableStateOf(false) }

    fun buildConfig() = NasServerConfig(
        name = name.ifBlank { host },
        host = host.trim(),
        port = port.toIntOrNull() ?: 445,
        shareName = shareName.trim().trim('/'),
        basePath = basePath.trim().trim('/'),
        username = username.trim(),
        password = password,
        isGuest = isGuest
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.66f),
            shape = RoundedCornerShape(20.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("手动添加 SMB v2/v3 局域网共享", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("显示名称") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("NAS IP 或主机名 (如 192.168.31.100)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text("端口") },
                        singleLine = true,
                        modifier = Modifier.width(100.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = shareName,
                        onValueChange = { shareName = it },
                        label = { Text("SMB 共享名 (如 video / Media / Movies)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = basePath,
                        onValueChange = { basePath = it },
                        label = { Text("可选子目录 (留空为根目录)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isGuest, onCheckedChange = { isGuest = it })
                    Text("使用匿名访客 (Guest) 登录", color = InfuseColors.TextPrimary, fontSize = 14.sp)
                }

                if (!isGuest) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("SMB 用户名") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("SMB 密码") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                testMessage?.let { msg ->
                    Text(
                        text = msg,
                        color = if (msg.startsWith("连接成功")) InfuseColors.SuccessGreen else InfuseColors.ErrorCoral,
                        fontSize = 13.sp
                    )
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TvFocusButton(
                        text = if (isTesting) "正在连接..." else "测试连接",
                        onClick = {
                            if (isTesting) return@TvFocusButton
                            scope.launch {
                                isTesting = true
                                testMessage = "正在通过 SMB2/3 握手..."
                                smbNasClient.testConnection(buildConfig())
                                    .onSuccess { testMessage = it }
                                    .onFailure { testMessage = "连接失败：${it.message}" }
                                isTesting = false
                            }
                        }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvFocusButton(text = "取消", onClick = onDismiss)
                        TvFocusButton(
                            text = "保存共享",
                            isPrimary = true,
                            onClick = {
                                if (host.isNotBlank() && shareName.isNotBlank()) {
                                    onSave(buildConfig())
                                } else {
                                    testMessage = "请填写 NAS IP 地址和 SMB 共享文件夹名称"
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectStreamUrlDialog(
    onDismiss: () -> Unit,
    onPlayUrl: (title: String, url: String) -> Unit
) {
    var title by remember { mutableStateOf("4K 局域网测试流.mkv") }
    var url by remember { mutableStateOf("http://") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.6f),
            shape = RoundedCornerShape(20.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("直链视频流测试 (HTTP / HTTPS / Alist 直链)", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("影片文件名（用于自动刮削豆瓣海报与在线字幕）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("视频流 URL (支持 MKV / MP4 / HLS m3u8 / TS)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TvFocusButton(text = "取消", onClick = onDismiss)
                    Spacer(Modifier.width(12.dp))
                    TvFocusButton(
                        text = "添加并打开详情页",
                        isPrimary = true,
                        onClick = {
                            if (url.startsWith("http")) {
                                onPlayUrl(title, url)
                            }
                        }
                    )
                }
            }
        }
    }
}

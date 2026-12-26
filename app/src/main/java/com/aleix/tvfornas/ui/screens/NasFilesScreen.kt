package com.aleix.tvfornas.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Subtitles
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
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
import com.aleix.tvfornas.data.nas.NasFileEntry
import com.aleix.tvfornas.data.nas.NasServerConfig
import com.aleix.tvfornas.data.nas.SmbNasClient
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.components.formatFileSize
import com.aleix.tvfornas.ui.components.isConfirmKey
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.launch

@Composable
fun NasFilesScreen(
    servers: List<NasServerEntity>,
    tmdbApiKey: String,
    smbNasClient: SmbNasClient,
    libraryRepository: MediaLibraryRepository,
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
    var scanProgressFraction by remember { mutableStateOf(0f) }

    var showAddServerDialog by remember { mutableStateOf(false) }
    var showDirectUrlDialog by remember { mutableStateOf(false) }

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
            .padding(top = 88.dp, start = 48.dp, end = 48.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Left Sidebar: SMB NAS Servers & Actions
        Surface(
            modifier = Modifier
                .width(330.dp)
                .fillMaxHeight(),
            shape = RoundedCornerShape(18.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "NAS 存储源 (SMB)",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "支持群晖 / 飞牛 fnOS / 威联通 / 极空间 / Windows SMB v2/v3",
                    color = InfuseColors.TextMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(14.dp))

                TvFocusButton(
                    text = "添加 SMB 共享服务器",
                    icon = Icons.Default.Add,
                    isPrimary = true,
                    onClick = { showAddServerDialog = true },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))

                TvFocusButton(
                    text = "播放直链 URL (HTTP/WebDAV)",
                    icon = Icons.Default.Link,
                    onClick = { showDirectUrlDialog = true },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(18.dp))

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
                        Text(
                            text = "请先在左侧添加一台局域网 SMB NAS 共享，或使用直链 URL 测试播放",
                            color = InfuseColors.TextSecondary,
                            fontSize = 15.sp
                        )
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
                                    }
                                )
                            }
                            TvFocusButton(
                                text = if (isScanningLibrary) "刮削中..." else "扫描刮削至海报墙",
                                icon = Icons.Default.Refresh,
                                onClick = {
                                    if (isScanningLibrary) return@TvFocusButton
                                    scope.launch {
                                        isScanningLibrary = true
                                        scanProgressFraction = 0f
                                        scanProgressText = "正在扫描 ${activeServer.name}..."
                                        libraryRepository.scanAndScrapeServer(
                                            config = activeServer.toConfig(),
                                            tmdbApiKey = tmdbApiKey,
                                            onProgress = { cur, total, title ->
                                                scanProgressFraction = if (total > 0) cur.toFloat() / total else 0f
                                                scanProgressText = "正在匹配 ($cur/$total): $title"
                                            }
                                        ).onSuccess { summary ->
                                            statusBanner = "扫描完成：共入库 ${summary.totalDiscovered} 部视频，TMDB 海报刮削成功 ${summary.tmdbScrapedCount} 部"
                                        }.onFailure { err ->
                                            statusBanner = "扫描失败：${err.message}"
                                        }
                                        isScanningLibrary = false
                                    }
                                }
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

    if (showAddServerDialog) {
        AddSmbServerDialog(
            smbNasClient = smbNasClient,
            onDismiss = { showAddServerDialog = false },
            onSave = { config ->
                scope.launch {
                    val saved = libraryRepository.saveServer(config)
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

@Composable
private fun ServerListRow(
    server: NasServerEntity,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && isConfirmKey(event.key)) {
                    onSelect()
                    true
                } else {
                    false
                }
            }
            .focusable()
            .clickable { onSelect() },
        shape = RoundedCornerShape(12.dp),
        color = when {
            focused -> Color(0xFF273046)
            isSelected -> Color(0x28F5A623)
            else -> InfuseColors.SurfaceElevated
        },
        border = BorderStroke(
            width = if (focused || isSelected) 1.8.dp else 1.dp,
            color = when {
                focused -> InfuseColors.AmberGlow
                isSelected -> InfuseColors.AmberPrimary
                else -> InfuseColors.BorderSubtle
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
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
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "删除服务器",
                tint = InfuseColors.TextMuted,
                modifier = Modifier
                    .size(20.dp)
                    .clickable { onDelete() }
            )
        }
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
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && isConfirmKey(event.key)) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .focusable()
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
    onDismiss: () -> Unit,
    onSave: (NasServerConfig) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("家庭 NAS") }
    var host by remember { mutableStateOf("192.168.1.") }
    var port by remember { mutableStateOf("445") }
    var shareName by remember { mutableStateOf("video") }
    var basePath by remember { mutableStateOf("") }
    var isGuest by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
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
                Text("添加 SMB v2/v3 局域网共享", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)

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
                    label = { Text("影片文件名（用于匹配 TMDB 海报与在线字幕）") },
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

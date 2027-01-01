# Orson_TV

**[下载 0.6.2 公开版](https://github.com/Aleix-Chen/tv_android/releases/tag/v0.6.2-public)** · [公开版代码与构建说明](https://github.com/Aleix-Chen/tv_android/tree/public)

适用于支持 armeabi-v7a 的 Android TV。公开版采用独立应用 ID `org.orson.tvplayer.standard`，可与其他版本并存。首次启动需自行添加媒体库，按需在设置中填写 TMDB、Assrt、OpenSubtitles 凭据。安装包不附带账号、密钥或媒体数据。新版本支持文件夹剧集识别、拼音缩写、NFO、匹配中心、字幕校时和自适应缓冲。

0.6.2 增强射手网和 OpenSubtitles 字幕搜索。系统结合多语片名、季集号、文件指纹和发行版本筛选字幕，下载整季包时会复核集数。已安装 0.6.1 公开版可直接升级，无需重扫媒体库。

0.6.1 可在「更新影片资料 → 智能影片匹配中心 → 整剧」一次匹配同组未识别剧集。MKV 启动时会分别处理读取超时和无首帧，使用顺序读取时可能限制快进。已安装 0.6.0 公开版可直接升级。

请从 `public` 分支或 `v0.6.2-public` 标签构建公开版。下文及本分支的 Gradle 工程用于维护早期版本。

## tv_for_nas 早期 Gradle 工程

面向 **Android TV** 的家庭影院级 NAS 视频播放器，界面与交互参考 macOS / Apple TV 上的 **Infuse** 设计，支持局域网 **SMB v2/v3** 高码率蓝光原盘流式直连、**TMDB 海报墙自动刮削**、**4K 杜比视界 (Dolby Vision) / 杜比全景声 (Dolby Atmos) 硬件直通 + 内置 FFmpeg 全格式软解兜底**，以及 **射手网 (Assrt) + OpenSubtitles 双源在线字幕搜索**。

---

## 核心特性

1. **Infuse 风格 10-Foot 电视大屏交互 (`Compose for TV`)**
   - 遥控器焦点移动时全屏动态渐变切换电影 4K 背景画报（Hero Backdrop Crossfade）
   - 「继续观看」断点续播横卡、「4K 杜比视界与高动态典藏」专区、电影/剧集海报墙
   - 自动从文件名提取并展示 `4K`、`Dolby Vision`、`HDR10+`、`Dolby Atmos`、`TrueHD`、`DTS-HD`、`HEVC`、`REMUX` 技术标签
   - 内置一键加载 **开源 4K / HD 测试演示片源**，无需先配置 NAS 即可在电视上直接测试完整播控与字幕流程

2. **4K 杜比视界 / 全景声 + 多格式兼容播放内核 (`Media3 ExoPlayer 1.8 + FFmpeg Native Extension`)**
   - **硬解优先点亮电视原生杜比**：优先调用电视 SoC 硬件 `MediaCodec` 触发电视原生 **Dolby Vision / HDR10 / HLG** 显示管线
   - **杜比视界 Profile 7/8 自动兼容回退**：当部分电视缺乏特定杜比视界 Profile 硬解器时，自动平滑回退至硬件 `HEVC Main10 HDR10` 基础层解码，避免黑屏报错
   - **HDMI eARC 音频源码直通 + FFmpeg 多声道软解兜底**：支持向回音壁/功放源码直通 `Dolby Atmos (E-AC-3 JOC)`、`Dolby TrueHD`、`DTS-HD`；若使用电视自带扬声器不支持 DTS/TrueHD，内置 `libffmpeg`（支持 `arm64-v8a` / `armeabi-v7a` / `x86` / `x86_64`）自动软解输出 PCM，杜绝“有画无声”
   - **24p 自动帧率匹配** 与 **实时音画链路诊断面板（Nerd Stats）**

3. **局域网 SMB v2/v3 随机寻址流式引擎 (`SMBJ` + 自定义 `SmbMedia3DataSource`)**
   - 适配群晖、飞牛 fnOS、威联通、极空间、Unraid、Windows 共享等 SMB v2/v3 存储
   - 支持字节级随机偏移读取（Random-Access Byte-Range Seeking），数十 GB 的 4K Remux `MKV`/`MP4` 秒开与丝滑快进快退
   - 自动过滤 `@eaDir`、`.DS_Store`、`#recycle` 等 NAS 系统杂项目录，并支持 HTTP/Alist 直链测试

4. **双源在线字幕搜索与零黑屏时间轴微调**
   - 并发聚合 **NAS 同目录外挂字幕**、**射手网 (Assrt API)** 与 **OpenSubtitles REST API v1**
   - 支持通过 SMB 仅读取首尾各 64KB 秒级计算 **OpenSubtitles 64 位特征哈希** 进行帧级精准匹配
   - 自动解压 `.zip` 多集字幕包并智能匹配当前 `SxxExx` 集数，自动识别 `GB18030 / GBK / Big5 / UTF-16` 转码为 `UTF-8` 彻底告别中文字幕乱码
   - 播放中随时呼出 OSD 在线搜字幕，并支持 `±0.2s / ±1.0s` 零重缓冲实时字幕同步偏移（不中断电视 HDMI 杜比视界握手）

---

## 目录结构

```text
app/src/main/java/com/aleix/tvfornas/
├── TvForNasApplication.kt          # 全局依赖容器 AppContainer
├── MainActivity.kt                 # 沉浸式横屏 Android TV 入口
├── data/
│   ├── local/                      # Room 数据库 (NAS 服务器、海报墙元数据、观看进度)
│   ├── metadata/                   # 文件名技术标签解析器 & TMDB 海报刮削客户端
│   ├── nas/                        # SMB v2/v3 客户端、64位远程哈希 & Media3 DataSource
│   ├── settings/                   # DataStore 持久化偏好 (杜比直通、解码策略、API 密钥)
│   └── subtitle/                   # 射手网 Assrt + OpenSubtitles 客户端 & ZIP/编码转换器
├── player/
│   ├── DolbyCapabilityDetector.kt  # 电视 HDR/杜比视界/HDMI 直通/FFmpeg 硬件能力实时探测器
│   ├── TvForNasRenderersFactory.kt # 杜比视界 HEVC 回退 + HDMI 直通 + FFmpeg 软解渲染工厂
│   ├── AutoFrameRateHelper.kt      # 23.976p / 24p 电视 HDMI 刷新率自动匹配
│   ├── TimedSubtitleParser.kt      # SRT / VTT / ASS 零黑屏热加载与时间轴偏移解析器
│   └── PlayerController.kt         # Media3 播控、音轨/内封字幕切换与实时音画诊断
└── ui/
    ├── TvForNasApp.kt              # 顶栏悬浮胶囊导航与页面路由
    ├── theme/InfuseTheme.kt        # Infuse 曜石黑 + 琥珀金影院主题配色
    ├── components/                 # 遥控器焦点缩放按钮、海报卡、在线字幕搜索弹窗
    └── screens/                    # 海报墙首页、NAS 文件浏览、影视详情、影院播放器、设置诊断页
```

---

## 媒体库使用指南（0.2.0）

- 在「NAS 文件」中添加 SMB 共享。默认在应用进程启动、保存共享后扫描，先显示文件，再后台匹配资料。在共享目录点「更新媒体库」可强制刷新。自动扫描对成功获取的资料缓存 7 天，未找到的旧文件不会因 NAS 暂时离线而被删除。
- 在「设置 → 媒体库与海报墙」可以关闭自动扫描、豆瓣查询或背景图。默认按片名向豆瓣查询公开条目，年份不符、结果不唯一、无评分或服务限制访问时不新增豆瓣分数。豆瓣页面格式变化可能影响匹配。配置 TMDB Key 或 Read Access Token 可额外获取剧照、海报、简介、演职员、类型和电影系列。两种评分分开显示。
- 「电影」与「电视剧」按文件名识别。建议使用 `片名.年份.mkv`、`剧名.S02E03.mkv` 或 `剧名第2季第03集.mkv`。剧集按剧名或 TMDB 编号归组，详情页可切换季、集，播完后跳到下一未看集的详情页。媒体库「接着看」保留电影续播和追剧入口。
- 应用内顶部媒体架可切换最近观看、最近新增或关闭。清空最近观看不会删掉播放进度。首页右侧切换清单与海报。在设置中调整标题、文件名、扩展名、已看标记与防剧透。低配置电视可关闭背景图并改用清单。
- 「找字幕」会自动查询已启用的来源。搜索结果支持方向键上下滚动，确定键加载选中字幕。

### Android TV 32 位 ARM 并排测试

以下命令构建独立包 `com.aleix.tvfornas.preview`（家庭影院 · 预览版）。它与原包分别保存 NAS、设置和进度。升级原包需使用原签名，构建时去掉 `-PtvPreview=true`。

```bash
./gradlew testDebugUnitTest assembleDebug -PabiFilter=armeabi-v7a -PtvPreview=true
mkdir -p dist
cp app/build/outputs/apk/debug/app-debug.apk dist/tv_for_nas-0.2.0-armeabi-v7a-preview.apk
read -r -p "电视地址 " TV_IP
adb connect "${TV_IP}:5555"
adb -s "${TV_IP}:5555" install -r dist/tv_for_nas-0.2.0-armeabi-v7a-preview.apk
adb -s "${TV_IP}:5555" shell am start -n com.aleix.tvfornas.preview/com.aleix.tvfornas.MainActivity
```

若电视限制 ADB 安装，可使用 U 盘或电视端文件管理器安装预览包。仓库原有 `scripts/adb_tv_debug.sh` 默认指向原包，预览版请使用上面的命令。

## 编译与局域网 Android TV 无线 ADB 调试指南

### 1. 本地编译 Debug APK

```bash
./gradlew testDebugUnitTest assembleDebug
```

编译产物位于：`app/build/outputs/apk/debug/app-debug.apk`。

在电视设置中填写自己的服务密钥。构建不读取本地服务凭据。

### 2. 中后期连接电视 ADB 无线调试

将电视与电脑连接到同一个局域网，在电视上启用 ADB 调试，按提示输入电视地址。

```bash
read -r -p "电视地址 " TV_IP
# 连接电视、编译安装并自动启动 tv_for_nas
chmod +x scripts/adb_tv_debug.sh
./scripts/adb_tv_debug.sh "$TV_IP" install

# 实时查看电视上的杜比硬解 MediaCodec / HDMI AudioSink / FFmpeg / SMB 流日志
./scripts/adb_tv_debug.sh "$TV_IP" logs

```
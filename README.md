# tv_for_nas

面向 **Android TV** 的家庭影院级 NAS 视频播放器，界面与交互参考 macOS / Apple TV 上的 **Infuse** 设计，支持 **局域网共享网盘 (NAS) 免输入自动发现与共享目录枚举**、**豆瓣评分与中文海报免密钥自动刮削**、**SMB v2/v3** 高码率蓝光原盘流式直连、**4K 杜比视界 (Dolby Vision) / 杜比全景声 (Dolby Atmos) 硬件直通 + 内置 FFmpeg 全格式软解兜底**，以及 **射手网 (Assrt) + OpenSubtitles 双源在线字幕搜索**。

---

## 核心特性

1. **Infuse 风格媒体架与影视海报库 (`Compose for TV` + 32 位低内存电视专项流畅度优化)**
   - **顶部媒体架 (Top Shelf)**：支持切换「最近观看 / 下一个清单」、「最近新增」或「精简隐藏」
   - **多维分类与双视图**：内置 **媒体架 / 电影 / 剧集（自动按季集聚合） / 合集 / 下一个清单**，默认 5 列海报网格，支持一键切换带右侧实时海报详情预览的 **清单视图 (List View)**
   - **免密钥豆瓣自动刮削**：入库或浏览时自动拉取 **豆瓣评分、评价人数、高清中文海报、16:9 剧照扇形背景图 (Fanart)、剧情简介与导演/主演圆形头像**（同时兼容可选 TMDB API 增强与手动校准豆瓣条目）
   - **Infuse 浏览细节开关**：可自由开关海报下方标题、完整原始文件名、文件扩展名 (`.mkv`/`.mp4`)、琥珀色未观看圆点/未看集数指示器、背景扇形大图，以及 **未观看剧集防剧透毛玻璃模糊（隐藏破坏者）**
   - **剧集季/集选集与自动连播**：详情页展示完整季/集剧照条，单集播完自动倒计时连播下一集，并在返回详情页与「下一个清单」时自动高亮下一集

2. **局域网共享网盘 (NAS) 自动搜索与一键挂载 (`mDNS + WS-Discovery + NetBIOS + SMB srvsvc RPC`)**
   - **免输 IP 自动发现**：并发结合 Android `NsdManager` (`_smb._tcp.` / `_webdav._tcp.`)、Windows/Linux `WS-Discovery` 组播、局域网 `/24` 网段高速异步探测与 `NetBIOS (NBSTAT)` 主机名解析，自动识别群晖、飞牛 fnOS、威联通、极空间、绿联、TrueNAS、路由器网盘与 Windows/macOS 共享
   - **免输目录名自动列出共享文件夹**：内置轻量级 `MS-SRVS (\pipe\srvsvc NetrShareEnum)` 协议解析与常用媒体目录探测，点击发现的 NAS 即可直接列出所有共享文件夹，一键挂载并自动刮削至海报墙

3. **4K 杜比视界 / 全景声 + 多格式兼容播放内核 (`Media3 ExoPlayer 1.8 + FFmpeg Native Extension`)**
   - **硬解优先点亮电视原生杜比**：优先调用电视 SoC 硬件 `MediaCodec` 触发电视原生 **Dolby Vision / HDR10 / HLG** 显示管线
   - **杜比视界 Profile 7/8 自动兼容回退**：当部分电视缺乏特定杜比视界 Profile 硬解器时，自动平滑回退至硬件 `HEVC Main10 HDR10` 基础层解码，避免黑屏报错
   - **HDMI eARC 音频源码直通 + FFmpeg 多声道软解兜底**：支持向回音壁/功放源码直通 `Dolby Atmos (E-AC-3 JOC)`、`Dolby TrueHD`、`DTS-HD`；若使用电视自带扬声器不支持 DTS/TrueHD，内置 `libffmpeg` 自动软解输出 PCM，杜绝“有画无声”
   - **24p 自动帧率匹配**、**SMB 会话连接池 + 512KB 内存预读缓冲** 与 **实时音画链路诊断面板（Nerd Stats）**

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

## 编译与局域网 Android TV 无线 ADB 调试指南

### 1. 本地编译 Debug APK

```bash
./gradlew testDebugUnitTest assembleDebug
```

编译产物位于：`app/build/outputs/apk/debug/app-debug.apk`。

> **可选预置密钥**：你可以在项目根目录的 `local.properties` 中预先写入以下配置（免去在电视上手动输入）：
> ```properties
> TMDB_API_KEY=你的TMDB密钥或v4_Bearer_Token
> ASSRT_TOKEN=你的射手网Assrt_Token
> OPENSUBTITLES_API_KEY=你的OpenSubtitles_API_Key
> ```

### 2. 中后期连接电视 ADB 无线调试

确保电脑与 Android TV 处于同一局域网，并在电视 **设置 → 关于本机 → 连续点击「版本号」7 次开启开发者选项 → 开启「网络调试 / ADB 调试」**，记下电视的局域网 IP（例如 `192.168.31.88`）：

```bash
# 一键连接电视、编译安装并自动启动 tv_for_nas
chmod +x scripts/adb_tv_debug.sh
./scripts/adb_tv_debug.sh 192.168.31.88 install

# 实时查看电视上的杜比硬解 MediaCodec / HDMI AudioSink / FFmpeg / SMB 流日志
./scripts/adb_tv_debug.sh 192.168.31.88 logs

# 在电视「设置」页聚焦密钥输入框时，从电脑一键隔空输入长 API Key
./scripts/adb_tv_debug.sh 192.168.31.88 input "你的API_KEY"
```
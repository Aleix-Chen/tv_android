# Orson_TV 公开版

Android TV 局域网媒体播放器，支持 SMB 文件浏览、海报墙、断点续播、影片识别、字幕检索与时间轴校正。适用于 Android 7.0 及以上、支持 32 位 ARM 应用的电视。

**[获取 0.6.2 公开版 APK](dist/Orson_TV-0.6.2-public-armeabi-v7a.apk)** · [SHA-256 校验文件](dist/SHA256SUMS.txt)

在 GitHub 文件页选择「Download raw file」即可下载。也可在 Releases 的版本说明中直接下载。

## 第一次使用

1. 安装后打开「Orson_TV 公开版」。应用 ID 为 `org.orson.tvplayer.standard`，与其他版本分开保存数据。
2. 在「NAS 文件」中选择共享，填写自己的连接信息。可选「记住账号」供本机再次添加相同服务器时使用。
3. 按需在设置里填写 TMDB、Assrt 或 OpenSubtitles 的密钥。三个字段默认都为空，清空并保存即可撤销本机设置。浏览局域网文件、播放、读取本地 NFO 和使用本地字幕无需上述密钥。
4. 扫描媒体目录，在「更新影片资料」中补全资料。配置 TMDB 后可在「智能影片匹配中心」批量检索，核对候选后再保存。

## 媒体识别

- 电影推荐使用 `电影/片名 (年份)/正片.mkv`。也支持文件名中的 TMDB、IMDb 编号、拼音、首字母与地区译名。多个可信结果留待确认。
- 电视剧推荐使用 `剧名/Season 02/01.mkv`。纯数字集可结合父目录及相邻集的名称识别。合并集按单一文件保留进度。
- 本地资料支持同名 NFO、`movie.nfo`、`tvshow.nfo` 和本地海报，详见 [NFO 说明](nfo/README.md)。
- 批量重试每次最多处理 12 部或组。保存时可关闭匹配记忆，也可在匹配中心清除已有记忆。

## 搜索在线字幕

在详情页或播放时打开字幕搜索。无需重新扫描片库。已配置的射手网和 OpenSubtitles 会分别查找，再与同目录外挂字幕合并。请勿把 API 密钥填进片名框。

- **先看季集号。** 例如《鬼怪》第 5 集可以使用 `Goblin.S01E05.mkv`，也可放在 `韩剧/Goblin/Season 01/05.mkv`。若页面显示的剧名不对，可以只改搜索词。手动换片名后不再携带原来的影片编号和文件指纹，仍按当前集筛选。
- **按结果决定是否换词。** 已有可靠的中文同集结果或文件指纹匹配时就停止。首轮只有无关结果时会尝试别名或整季搜索。已识别的《鬼怪》可识别 Goblin、鬼怪、孤单又灿烂的神、도깨비 和 Guardian: The Lonely and Great God 等写法。其他片名结合原名、现有译名词表和文件夹线索。
- **看候选标记。** 「同集」表示集号相符，「整季/合集」表示可能包含多集，「集号待核对」表示片名相符但信息不足。「同版线索」依据发布组、片源和分辨率等判断，不能保证逐帧同步。选择字幕包后会检查内部文件名，找不到相符集数时可换另一个包。
- **限制联网开销。** 每个已配置的在线来源最多尝试 3 个检索条件，服务拒绝密钥或限流后不继续换词。搜索在后台执行，只在搜索字幕时触发。没有新增常驻服务，不上传视频内容。

## 一次匹配整剧

1. 在「更新影片资料 → 智能影片匹配中心 → 整剧」中查找剧名。每部剧只显示一行，旁边是本次可匹配的集数。已有明确编号或本地 NFO 的条目会跳过。
2. 选中候选并核对剧名、年份。以《First Love》为例，9 集都未匹配时，按「整剧 9 集」，再按右上角「保存已选」。同一剧集不需要每集重新搜索。
3. 也可以从任一未匹配剧集的详情页发起匹配，选好电视剧候选后直接选择范围。只有一季时可选整剧或仅本集。存在其他季且本季还有未匹配集时，另有「本季」选项。详情页确认后直接保存，按返回可停止后续写入。
4. 以同一服务器上的片库分组为准，保留每集的文件、季集编号和观看进度。同季有不同年份时按年份拆分。没有可靠分组的条目仍可逐集选择。请先核对剧名和集数，误归组的条目可按「仅本集」单独调整。

## MKV 播放

- 正常打开时使用系统默认视频队列，保留索引、断点和拖动进度。首帧显示后立即取消启动检查。普通视频播放不增加轮询。
- 起播 15 秒仍在加载且没有缓冲数据，或首帧前发生读取超时、越界或容器结构错误时，会尝试一次从头顺序读取，跳过文件尾部索引。此时会有提示，快进和续播可能受限。不会改写媒体文件。
- 已取得视频格式但没有首帧，或播放器明确报告硬件视频解码失败时，最多切换一次解码方式。内置 FFmpeg 支持、无加密、非 HDR、分辨率不高于 1920 × 1088 且帧率不高于 60 的视频可尝试软解。其他符合条件的视频在 Android 12 及以上可尝试同步队列。不会强制 4K、HDR、杜比视界或加密视频转软解。
- 出现彩块但没有报错时，可在播放时打开「解码」，选择「FFmpeg 优先（花屏时试用）」。如果软解卡顿，可切回「硬解优先」。若乱码来自覆盖画面的文字，可先关闭内封字幕对比。

## 联网与隐私

安装包不包含预置服务凭据、NAS 地址、账号、片库或观看历史。系统备份已关闭。填写的设置、媒体库和进度由本机应用保存，清除应用数据会移除本机记录。

网络服务根据操作和设置访问相应的提供方。媒体匹配可能把检索片名、年份或外部编号发送给 TMDB、豆瓣或备用资料源。字幕检索可能提交片名、文件名、语言或文件特征信息。无密钥的资料源也可能联网。局域网发现和 SMB 播放会访问本地网络。请使用自己的服务账号，遵守相应服务条款。

## 从本分支构建

本分支为独立维护工程。`runtime/engine.zip` 包含清理后的 Smali 代码、应用资源及运行库。`match`、`nfo`、`mkv`、`av` 和 `subs` 包含 Java 代码与补丁。构建时校验底包，编译功能模块，组装并签名 APK。构建不需要已有安装包、线上服务密钥或其他分支。

在 Linux 上准备 Python 3.10+、JDK 17、Android SDK Platform 35、Build Tools 34.0.0、Apktool 2.12.1。设置 ANDROID_HOME，将 Build Tools 和 JDK 的可执行文件加入 PATH。签名文件须放在仓库外，以下命令仅用于首次生成自己的签名。

```bash
umask 077
mkdir -p ../signing
openssl rand -base64 36 > ../signing/public.pass
keytool -genkeypair -keystore ../signing/public.p12 -storetype PKCS12 \
  -storepass:file ../signing/public.pass -alias orson-public \
  -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Orson TV Public"
```

请单独保管密钥及口令。后续覆盖安装需要相同的签名。自行签名构建的包与官方发布包签名不同。

```bash
python3 build.py /path/to/apktool_2.12.1.jar ../signing ../Orson_TV-public.apk
python3 qa/public.py ../Orson_TV-public.apk
bash match/tests/check.sh
bash nfo/tests/run.sh
bash mkv/tests/check.sh
bash subs/tests/check.sh
```

脚本验证公开版包名、备份开关、启动设置、安装包内容、签名和文件对齐。词表来源、许可和派生方式详见 [数据声明](match/data/NOTICE.txt) 和 [许可文本](match/data/LICENSE.txt)。第三方组件各自保留原有许可。

## 0.6.2 字幕搜索

- `match/src/tv/orson/SubTarget.java` 复用片库片名、目录、别名与季集识别。检索只使用经过筛选的片名，手动改词时不复用原编号和指纹。
- `SubtitleSearch.java` 沿用射手网已选线路、HTTPS 校验和短期缓存。OpenSubtitles 使用 HTTPS，按电影编号或剧集父编号分流，回退到片名时去除编号。两路在原有协程的 IO 调度器内运行，独立处理失败。每个来源最多尝试 3 个条件，超过 6.5 秒不再启动新的尝试。进行中的网络请求使用自身的超时值。
- `SubRank.java` 核对类型、父编号、年份和季集号，按指纹、片名、季集、语言及版本线索排序。下载量只提供少量加分。`SubEpisode.java` 同时用于候选、同目录字幕边界和包内选集。`subs/patch.py` 对接搜索与下载，保留原有字幕显示、校时、缓存及播放器。
- 参考 [Kodi 的 OpenSubtitles 插件检索测试](https://github.com/opensubtitles-dev/service.subtitles.opensubtitles-com/blob/fafd43e0a019b1904fdda8c3c44b62e5da150a1c/tests/test_search_chain.py)、[Jellyfin 的媒体过滤](https://github.com/jellyfin/jellyfin-plugin-opensubtitles/blob/3e1ea6408e3f60502b9222bee0fd741f9963693a/Jellyfin.Plugin.OpenSubtitles/OpenSubtitleDownloader.cs)、[Bazarr 的匹配评分](https://github.com/morpheus65535/bazarr/blob/5406d98d5efa630f7f491216133d81905a819431/custom_libs/subliminal_patch/score.py) 和 [Subliminal 的版本匹配](https://github.com/Diaoul/subliminal/blob/9904d0894739c073baa5b8a3a4c8edf0ac56c85f/src/subliminal/matches.py)。本实现使用项目已有的片名和本地资料规则。

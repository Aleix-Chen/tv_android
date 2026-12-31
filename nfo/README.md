# Orson_TV 本地 NFO

在 SMB 媒体库执行扫描，或对尚未绑定来源的影片执行「补全影片资料」。详情页来源显示 NFO。确认过的外部来源和显式影片编号优先，已有绑定不会在下次扫描时被自动改成另一部影片。重新手动匹配可覆盖 NFO。此功能只读取文件。

- 电影优先使用与影片同名的 `影片名.nfo`，单影片目录还支持 `movie.nfo`。在同一目录放多部电影时，每一部使用独立的同名文件。
- 剧集支持已识别为剧集的影片同目录下的 `tvshow.nfo` 和单集同名 `剧名.S01E01.nfo`。分季放在不同文件夹时，可在剧名根目录放置整剧 tvshow.nfo、poster.jpg 和 fanart.jpg。直下的 Season 02、S02、第二季等目录可继承这些资料。若季目录已有 tvshow.nfo，则使用本季资料。此规则不跨越多层目录。
- XML 根元素为 `movie`、`tvshow` 或 `episodedetails`，需要填写 `title`。读取片名、原名、年份、简介、时长、评分、类型、演员角色、合集及 TMDB / IMDb 标识等。单集编号不会串用为整部剧编号。支持 UTF-8、有 BOM 的 UTF-16，及声明了编码的 GBK、GB2312、GB18030 和 Big5。NFO 上限 512 KiB，禁用 DTD 和外部实体。
- 有效 NFO 可搭配同目录下的 `影片名-poster.jpg`、`影片名.jpg`、`影片名-fanart.jpg`。在单影片目录或有整剧 NFO 的剧集目录中，支持 `poster.jpg`、`cover.jpg`、`fanart.jpg`、`backdrop.jpg`。还支持 jpeg、png、webp。图片读取上限 5 MiB，解码前缩小采样，电视本地缩略图缓存上限 96 MiB。未指定本地图片时，可使用 NFO 内指向 image.tmdb.org 的标准 HTTPS 图片链接。
- 仅在资料处理流程中读取，目录扫描复用已有 SMB 文件列表。使用目录时间、大小和名称估算 NFO 和图片变化。NFO 不完整、XML 无效或读取失败时，新影片沿用原在线识别流程，已经入库的 NFO 条目保留原有资料。已有 NFO 的影片不会在每次进入主页时查询网络或 NAS。

## 离线验证

在当前目录运行 `bash tests/run.sh` 进行 JVM 模拟，需 JDK 17 并已设置 `ANDROID_HOME`。运行 `bash tests/check-patch.sh <解压后的 engine 目录> <apktool-2.12.1.jar路径>` 验证补丁组装及 Java 调用签名。测试使用模拟 SMB 共享和模拟 Android 图像接口，实际目录权限、解码与展示需在设备上确认。

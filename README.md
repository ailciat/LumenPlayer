# 流明播放器 / Lumen Player

Android 本地视频播放器，带 DLNA / UPnP 投屏。Jetpack Compose + Media3 ExoPlayer，另配一套 libVLC 兼容模式兜底，包名 `com.lumen.player`，`minSdk 26`（Android 8.0+）/ `targetSdk 36`，中文与英文界面。

设计取向很窄：把「本机播放」和「把这个视频推给客厅的设备播放」这两件事做干净，不做媒体服务器、不做云盘、不做下载。

## 功能

**媒体库**
- 全库 / 按文件夹两种视图，一键切换；按时间、名称、大小、时长排序（升降序），支持标题与文件夹名搜索。
- 顶部「继续观看」焦点横滑区：最多 3 张，按最后一次播放的时间排序，播到 97% 以上视为看完、不再出现。
- 卡片统一 16:9 缩略图，画面上只留四类信息：HDR 标记（仅 HDR 片出现）、右上角区分已播未播的轻量记号、右下角时长、底部一条续播进度；分辨率 / 容器格式 / 体积 / 修改日期挪到标题下面，收成一行小字，截不下由省略号收尾。
- 回到前台自动补扫，列表下拉可手动刷新，顶栏也保留一颗刷新按钮；Android 14+ 处于「仅所选视频」授权时给出提示条与扩大授权入口。
- 长按任意卡片唤出操作面板：用兼容模式播放（照同一份队列建队，连播与进度记忆不变）、清除这一条的播放进度、查看视频信息（分辨率 / MIME / 体积 / 时长 / 修改时间 / 文件路径）。媒体库与文件夹详情页都能长按。
- 顶栏是浮层：列表停在顶部时背板完全透明（画面铺到状态栏），一旦滚起来就铺成整块实色 `surface` 并带一条 1dp 底边线，卡片被栏的下缘干净切住。强度取自网格自己的 `LazyGridState.canScrollBackward`，不再靠嵌套滚动累计。
- 搜索框展开即自动聚焦并弹键盘；收起后若筛选还在生效，下方浮出一颗「筛选：关键词」胶囊，点它重新展开、点右侧叉号立即清除。

**播放**
- Media3 ExoPlayer：倍速、内嵌字幕与多音轨切换、画面比例五档（适应 / 放大 / 填满 / 16:9 / 4:3）、双指捏合自由缩放加单指平移。
- 队列里不止一个文件时，底栏多出一颗「选集」：面板列出这一批的全部文件，自动滚到正在播的那一集并高亮，点任意一集直接切过去（只挪播放指针，不重建队列，所以进度记忆与字幕校准那套按集记账的状态不会被打断）。点正在播的那一行只收起面板，不会把进度抹回片头。
- 兼容模式的底栏与主播放页同构：播放控制、进度、可横滑的功能角标各占一层，不再挤在同一行；刘海 / 挖孔与导航栏的安全区在横屏下逐边取并集，返回键与首末角标都不会被切掉。
- 小窗（PiP）带 `sourceRectHint`，从画面矩形起飞；自动连播、保持屏幕常亮、播放锁定。
- 播放失败按 cause 链分成六种可读文案（文件已不存在 / 无读取权限 / 连不上 / 读取超时 / 解码器不支持该轨 / 容器或编码不支持），认不出来时原样回显错误码。
- 兼容模式（libVLC 3.7.8，自带全套软件解码器）：系统解码器报「解码 / 封装」类错误时自动换引擎重播，也可在设置里设为默认。RM / RMVB、WMV / ASF、DivX·Xvid 的老 AVI、VOB、DTS·TrueHD 音轨、头尾残缺的容器基本都靠它兜住。边界见「兼容模式的边界」。
- 兼容模式整套 App 只用一份进程级 LibVLC（首次进兼容模式时创建，之后每次只建 / 放自己的 MediaPlayer）：反复 new LibVLC 会在几次进出之后让 libvlc_new 返回 NULL、直接把进程带走，这是 v1.4.2 治的闪退根因。
- 兼容模式自带飞行记录：libvlc-all 3.7.8 没有 `LibVLC.setLogListener`，native 侧的 `android_logger` 又要找 AAR 里并不存在的 `org.videolan.Logger`，VLC 自己的日志到不了 logcat。所以由 App 记：引擎与 MediaPlayer 的每步生命周期进一个 64 条环形流水，建实例成功 / 失败、同时活着超过 2 个播放器这三种时刻会连同状态快照（实例状态、MediaPlayer 数、VLC 版本、abi、fd 数、线程数、native heap、`loadLibraries()` 探测结果、VLC 配置目录）一起打出来，过滤 `adb logcat -s VlcEngine` 就是完整现场。
- 引擎起不来时不用 adb：错误弹窗会给「复制诊断」按钮，把上面那份快照加流水复制进剪贴板；同时 `libvlc_new` 失败会自动用「不给任何自有参数」重试一次，用来分清是参数被拒还是资源 / 目录问题。

**字幕**
- 本机播放的同名嗅探：同目录以及 `Subs` / `Subtitles` / `sub` 子目录下的 `.srt` `.vtt` `.ass` `.ssa`，优先级为完全同名 > 子目录同名 > 前缀匹配 > 其他。ASS / SSA 由 Media3 自带的 `SsaParser` 解析（`MimeTypes.TEXT_SSA`，1.11.1 的 media3-extractor 里就在），台词、时间轴、位置与基础样式都能正常渲染；`\N` 之外的复杂特效（卡拉 OK 逐字、多层描边、字体替换）不保证与 VSFilter 一致，这类片子换兼容模式交给 libVLC。
- 投屏时字幕一并作为 `text/plain` 暴露给电视端，由接收端自己渲染。
- 样式面板：字号（15 / 18 / 22sp）、底部边距、深色底衬、时间轴校准（±0.5 秒步进与归零）。时间轴校准通过重排字幕时间戳生成副本再替换媒体项实现（Media3 在 Player 层没有字幕偏移 API），只对外挂字幕生效，选到内嵌轨时会明说。ASS / SSA 只重排 `Dialogue:` 行的前两个时间戳，样式标签与 `\N` 一律照抄；字幕档不是 UTF-8 时（GBK / GB18030 / Big5 最常见）先试出编码再解码，不会把乱码写回文件。

**投屏（DLNA / UPnP）**
- SSDP 发现局域网渲染端，电视类优先；本地文件由手机内置 HTTP 服务推流，网络地址直接把 URL 交给设备播放。
- 推流服务自己实现，Range / 206 / 416 语义按 RFC 7233 来，并在 JVM 上用真实套接字断言过（见下方「自测」）。
- DIDL-Lite 元数据由本机拼装，`res@protocolInfo` 与流服务真实 `Content-Type` 一致，并带 `size` 与 `duration`（很多电视靠 duration 决定进度条能否拖）。字幕作为可选增强一并暴露，设备因此拒绝时自动退回纯视频重投。
- 投上后手机自动切到大屏遥控视图：大进度条、播放/暂停、±跳转、停止、电视音量、状态指示灯、一键重连、一键切回本机、常用设备置顶。
- 兼容模式（libVLC）下字幕走它自己的渲染与 `spu-delay`，延迟同样 ±0.5 秒步进，但不受字号 / 底衬那套样式控制。
- 投屏期间挂 `mediaPlayback` 前台服务并持 PARTIAL_WAKE_LOCK，通知栏可直接暂停 / 停止；断开、退出播放页或远端失联即停服务。
- 设备列表按面板剩余空间自己伸缩：横屏侧栏一路铺满整屏高，竖屏底部弹层仍收在半屏以内，不再被写死的高度截成两行。
- 本机地址优先取 ConnectivityManager 上 Wi-Fi / 以太网（非 VPN）的私有 IPv4，排除回环、链路本地与蜂窝；服务绑全接口，换网不需要重启监听。

## 支持格式

分两层。**默认引擎**是 Media3 ExoPlayer + 系统 MediaCodec：容器我们自己拆，视频 / 音频编码交给手机硬件解码，省电、支持 4K/HDR，小窗与投屏都建立在这一层上。**兼容模式**是内置的 libVLC，编码全靠自己软解，几乎什么都认，但费电、大分辨率可能掉帧，且没有小窗与投屏。

| 层面 | 默认引擎（Media3 + 系统解码器） | 兼容模式（libVLC） |
| --- | --- | --- |
| 容器 | MP4 / M4A / MOV / 3GP、FMP4、MKV / WebM、MP3、Ogg、WAV、FLAC、ADTS(AAC)、AMR、MPEG-TS、MPEG-PS、VOB、FLV、AVI（1.11.1 的 `DefaultExtractorsFactory` 已含 `AviExtractor`）、HLS、DASH、RTSP、SmoothStreaming、RTMP | 以上全部，外加 RM / RMVB、ASF / WMV / WMA、RealAudio、Nut，以及头尾残缺 / 索引丢失的破损文件 |
| 视频编码 | 取决于手机硬件：H.264、HEVC、VP8/VP9、AV1、MPEG-2 / MPEG-4 Part 2 视机型而定 | 自带全套软件解码器，硬件不放行的老编码（DivX / Xvid / RV40 / WMV3 / MPEG-1）也能放 |
| 音频编码 | AAC、MP3、FLAC、Vorbis、Opus、PCM；DTS / TrueHD / AC-3 看机型 | 以上全部 + DTS / DTS-HD、TrueHD、AC-3 / E-AC3、MP2、ALAC、WavPack |
| 字幕 | 外挂 SRT / VTT / ASS / SSA（1.11.1 的 `DefaultSubtitleParserFactory` 里就有 `SsaParser`），内嵌文本轨 SRT / VTT / TTML / TX3G / SSA / DVB / PGS / VobSub | libVLC 自己的渲染，外挂另吃 MicroDVD `.sub`、MPL2、SubViewer、SVT 这些 Media3 不认的老格式 |

默认引擎在建厂时开了 `setConstantBitrateSeekingEnabled(true)` + `...AlwaysEnabled(true)`：没有索引或索引不可靠的容器（TS / PS / FLV、部分下载不完整的 MP4）拖动进度条时按恒定码率估算落点，不至于 seek 直接失败。

## 兼容模式的边界

- 没有小窗（PiP）、没有投屏、没有字幕样式面板与捏合缩放。这些能力绑在 Media3 的 `Player` / `PlayerView` 语义上，libVLC 那一侧要重做一遍，性价比很低，所以只做「播得开」这一件事。
- 只打 `arm64-v8a` 与 `armeabi-v7a` 两个 ABI。x86 / x86_64（模拟器、部分 Chromebook）装不上整个 App——这是为了让包体压在 50MB 以内的取舍。
- 进后台不会自动接着放：`MainActivity.onStop` 那次 `pause()` 管的是 ExoPlayer，兼容页自己挂了 `ON_STOP` 观察来停 libVLC。
- `content://` 来源先还原成 MediaStore 的 `_data` 路径，还原不出来就用 `ParcelFileDescriptor` 喂 fd（libVLC 只认自己的 MRL，不认 Android Uri）。字幕拿不到真实路径时抄进 `cacheDir/subs`，上限 8MB。

## 包体

libVLC 的 `.so` 一个包体就占了绝大部分：`arm64-v8a` 的 `libvlc.so` 45.9MB、`armeabi-v7a` 39.8MB。关键是 `packaging.jniLibs.useLegacyPackaging = true`——AGP 默认会把 `.so` **不压缩**地存进 APK 以便安装后直接 mmap 读取，那样整包约 94MB；改回压缩存储后 `unzip -v` 显示 `Defl:N`，实测整包 **47,819,270 B ≈ 45.6MiB**（v1.4.4），代价是首次安装时系统要解压这些库。

| | 大小 |
| --- | --- |
| release APK（arm64-v8a + armeabi-v7a） | 47,819,270 B ≈ 45.6 MiB |
| 其中 libvlc.so（压缩后，两个 ABI 合计） | 41.96 MB（21,739,278 + 20,216,619） |

如果只要默认引擎、不需要兼容模式，把 `app/build.gradle.kts` 里的 `org.videolan.android:libvlc-all` 与 `ndk { abiFilters ... }` 删掉即可回到 3MB 级别、且不限制 ABI——`CompatPlayer` / `CompatScreen` 会因此编译不过，一并删掉这两个文件。

## 播放页手势

| 操作 | 效果 |
| --- | --- |
| 单击 | 显示 / 隐藏控制层 |
| 双击屏幕左右半区 | 快退 / 快进，步长在设置里调 |
| 长按空白处 | 临时 2.0x 速进，顶部出现脉冲胶囊，松手立即恢复原倍速 |
| 横向拖动 | 调进度，中央显示目标时间与相对偏移，松手才真正 seek |
| 纵向拖动 | 左半屏调亮度、右半屏调音量，推到 0 或满格时震一下（同一次手势只震一次） |
| 双指捏合 | 自由缩放 1.0~4.0，放大态下单指平移 |

仲裁优先级：`多指捏合 > 单指拖动 > 双击跳转 > 单击显隐 > 长按加速`；超过 touchSlop 才定轴，之后不改判。锁定模式与投屏中不触发手势。

## 环境与构建

| 组件 | 版本 |
| --- | --- |
| Gradle | 8.14.3（wrapper 已带） |
| Android Gradle Plugin | 8.13.2 |
| Kotlin | 2.2.20（含 `org.jetbrains.kotlin.plugin.compose`） |
| JDK | 构建实测 JDK 21；字节码与 `jvmTarget` 为 Java 17 |
| compileSdk / targetSdk / minSdk | 36 / 36 / 26 |
| Compose BOM | 2025.10.01 |
| Media3 | 1.11.1（common、exoplayer、ui、extractor、hls、dash、rtsp、smoothstreaming、datasource-rtmp） |
| libVLC | `org.videolan.android:libvlc-all` 3.7.8（兼容模式的引擎，Maven Central） |

依赖解析需要联网访问 `google()`、`mavenCentral()` 与 `https://jitpack.io`（UPnPCast 只发在 JitPack）。

```bash
# 指向自己的 SDK（不要提交这个文件）
echo "sdk.dir=/path/to/Android/sdk" > local.properties

./gradlew :app:assembleDebug      # 调试包
./gradlew :app:assembleRelease    # 混淆 + 资源收缩后的发布包
./gradlew :app:lintRelease        # 当前基线：0 error / 22 warning
```

22 条里 11 条是「有更新版本可升」，6 条未使用资源，其余是 `Modifier` 参数写法、PiP 提示与一条 `ChromeOsAbiSupport`（就是下面 abiFilters 的取舍，明知故犯）。

产物在 `app/build/outputs/apk/release/app-release.apk`。release 开启了 `isMinifyEnabled` 与 `isShrinkResources`，混淆规则见 `app/proguard-rules.pro`（文件里同时写明了哪些库**不需要**补 keep 以及原因）。

## 正式签名

在项目根目录放一个 `keystore.properties`（已在 `.gitignore` 里，不要提交）：

```properties
storeFile=/path/to/lumen.jks
storePassword=...
keyAlias=lumen
keyPassword=...
```

有这个文件就用它签 release，没有则退回 debug 签名，云端 / CI 上照样出包。**注意**：从 debug 密钥换成自己的密钥后，之前装的包必须先卸载才能装新包（签名不一致）。

## 自测

```bash
bash test/run.sh
```

不需要手机也不需要模拟器：在 JVM 上起真实的流服务并跑真实套接字，断言 Range / 206 / 416、`bytes=-N`、越界区间、多段区间、HEAD 只回头不吐 body、半路拔线后服务仍可用等投屏链路行为，共 39 项。UI、手势、前台服务保活、真实电视的兼容性只能上设备验，验证边界逐条写在 `CHANGELOG.txt` 末尾。

## 权限

清单里显式声明的 9 条，以及它们的实际用途：

| 权限 | 用途 |
| --- | --- |
| `READ_MEDIA_VIDEO` | 读系统媒体库（Android 13+） |
| `READ_MEDIA_VISUAL_USER_SELECTED` | Android 14+ 必须与上一条一起申请，系统才会给「全部允许 / 仅所选」的选择框 |
| `READ_EXTERNAL_STORAGE`（maxSdkVersion 32） | Android 12 及以下的媒体读取 |
| `INTERNET` | 投屏的 SOAP 控制与本机推流 |
| `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` / `CHANGE_WIFI_MULTICAST_STATE` | 选本机 IP 与 SSDP 组播发现（这三条来自 UPnPCast 的清单合并，不是我们声明的） |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` / `WAKE_LOCK` | 投屏供流期间不被系统冻结 |
| `POST_NOTIFICATIONS` | 投屏通知（Android 13+，只问一次） |
| `MODIFY_AUDIO_SETTINGS` | 播放页右侧纵向拖动调音量 |

设备描述、SOAP 控制与推流都是明文 HTTP，且只在同一局域网内，因此清单显式开启 `usesCleartextTraffic` 并配了 `res/xml/network_security_config.xml`——以前这个开关是靠库的清单合并进来的，库哪天去掉我们的投屏就会悄悄坏掉。

## 已知限制

- 手机与接收设备必须在同一局域网（同一路由下的有线 + 无线算同一网段），且路由器没开 AP 隔离；手机用移动数据时搜不到设备。
- 列表来自内置共享存储那棵 MediaStore（`MediaStore.Video.Media.EXTERNAL_CONTENT_URI`）。**SD 卡 / 可移动卷上的视频通常不会出现**——可移动卷需要经 SAF 授权目录才能稳定读取，这版没做。
- 其他应用写在 `Android/data/<包名>/` 下的文件（迅雷、部分网盘）系统既不让我们读、也不会被媒体库扫描，因此列表里看不到。移入 `DCIM/Camera`、`Movies`、`Download` 等公共目录，或用「打开单个文件」经 SAF 选取。
- 用「移动」方式进公共目录的文件，MediaStore 可能迟迟不收录，表现为「刷新不出来」，要等系统自己扫一次。彻底的做法是刷新时主动 `MediaScannerConnection.scanFile()` 登记，尚未实现。
- 字幕、音轨切换只作用于本机播放，投屏时由接收端自己解析，不跟随。
- Miracast 屏幕镜像做不到：发送端只能由系统提供，第三方 App 无法实现。本应用做的是「把这个视频推给设备播放」。
- 时间轴校准（字幕偏移）只对外挂字幕生效，且换字幕那一刻可能有一次轻微缓冲闪。
- 只打 `arm64-v8a` 与 `armeabi-v7a`：x86 / x86_64（模拟器、部分 Chromebook）装不上，这是带 libVLC 之后为了压包体的取舍，v1.2.x 之前「不限 ABI」的做法已经反转。
- 兼容模式没有小窗、投屏、字幕样式与捏合缩放，见上面「兼容模式的边界」。
- 本仓库的构建、lint 与 39 项套接字断言都在云端完成，没有真机 / 模拟器 / 局域网接收端环境，界面手感与电视兼容性需在设备上确认。
- 同上，**libVLC 这条路径目前只做到「编译 + 打包 + dex 内类与 `.so` 齐全」**：没有设备就无法验证某个 RMVB 真的能播出来，兼容性需在真机上确认。

## 版本

`app/build.gradle.kts` 里的 `versionName` / `versionCode` 与根目录 `CHANGELOG.txt` 一一对应，设置页顶栏显示当前版本号（区分新旧包最省事的办法）。每个版本的 APK 挂在 GitHub Release 上，不提交进 git 历史。

## 第三方依赖

| 依赖 | 版本 | 说明 |
| --- | --- | --- |
| Jetpack Compose BOM / Material 3 | 2025.10.01 | 全部界面 |
| Media3（ExoPlayer + UI + HLS + DASH + RTSP + SmoothStreaming + RTMP） | 1.11.1 | Apache 2.0 |
| [libVLC](https://www.videolan.org/vlc/lib-android.html)（`org.videolan.android:libvlc-all`） | 3.7.8 | LGPLv2.1（`libvlc.so` 内含 GPL 解码组件，见下方「许可」） |
| Navigation Compose | 2.8.9 | 五个路由：library、folder、player、compat、settings |
| DataStore Preferences | 1.1.7 | 设置项、播放进度、最后播放时间、常用投屏设备 |
| [UPnPCast](https://github.com/yinnho/UPnPCast) | v1.3.0（JitPack，MIT） | SSDP 发现与 AVTransport / RenderingControl 控制；它带入且未被引用的 appcompat、material、recyclerview 已用 `exclude` 剔除 |
| kotlinx-coroutines | 1.10.2 | |

## 许可

本仓库当前**未声明开源许可**，默认保留所有权利。UPnPCast 为 MIT 且自带 LICENSE，商用/分发前请确认要补一个许可证文件（需要的话直接加）。

引入 libVLC 之后多一层义务，v1.3.0 起请注意：
- libVLC-android 本体是 **LGPLv2.1**，其中一部分解码组件（如 `libdvbpsi`、某些编解码器）是 **GPL**。因此只要 APK 里带着这些 `.so`，整个安装包在分发时就按 GPL 对待——不能闭源分发，且必须让用户能拿到对应的 `.so` 源码或获取方式。
- 本项目没有改动 libVLC 源码，用的是 VideoLAN 官方发在 Maven Central 的 AAR。按 LGPL 要求，分发 APK 时应同时提供：所用 libVLC 版本（3.7.8）与上游源码地址（<https://code.videolan.org/videolan/vlc-android>，对应 tag `3.7.8`），以及编译参数（`--enable-...` 由上游 `vlc-android/compile.py` 决定）。本 README 与 `CHANGELOG.txt` 里的版本号就是为此保留的。
- 自用 / 装在自家设备上不受影响；真要对外发布前建议先把上面几条落到 RELEASE 说明里。

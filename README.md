# 流明播放器 / Lumen Player

Android 本地视频播放器，带 DLNA / UPnP 投屏。Jetpack Compose + Media3 ExoPlayer，包名 `com.lumen.player`，`minSdk 26`（Android 8.0+）/ `targetSdk 36`，中文与英文界面。

设计取向很窄：把「本机播放」和「把这个视频推给客厅的设备播放」这两件事做干净，不做媒体服务器、不做云盘、不做下载。

## 功能

**媒体库**
- 全库 / 按文件夹两种视图，一键切换；按时间、名称、大小、时长排序（升降序），支持标题与文件夹名搜索。
- 顶部「继续观看」焦点横滑区：最多 3 张，按最后一次播放的时间排序，播到 97% 以上视为看完、不再出现。
- 卡片统一 16:9 缩略图，角标显示分辨率 / HDR / 容器格式 / 时长，右上角一个轻量记号区分已播与未播。
- 回到前台自动补扫，顶栏也有手动刷新；Android 14+ 处于「仅所选视频」授权时给出提示条与扩大授权入口。

**播放**
- Media3 ExoPlayer：倍速、内嵌字幕与多音轨切换、画面比例五档（适应 / 放大 / 填满 / 16:9 / 4:3）、双指捏合自由缩放加单指平移。
- 小窗（PiP）带 `sourceRectHint`，从画面矩形起飞；自动连播、保持屏幕常亮、播放锁定。
- 播放失败按 cause 链分成六种可读文案（文件已不存在 / 无读取权限 / 连不上 / 读取超时 / 解码器不支持该轨 / 容器或编码不支持），认不出来时原样回显错误码。

**字幕**
- 本机播放的同名嗅探：同目录以及 `Subs` / `Subtitles` / `sub` 子目录下的 `.srt` `.vtt`，优先级为完全同名 > 子目录同名 > 前缀匹配 > 其他。ASS / SSA 不在本机嗅探范围内（Media3 没有 ASS 渲染器），但投屏时会一并作为 `text/plain` 暴露给电视端，由接收端自己渲染。
- 样式面板：字号（15 / 18 / 22sp）、底部边距、深色底衬、时间轴校准（±0.5 秒步进与归零）。时间轴校准通过重排字幕时间戳生成副本再替换媒体项实现（Media3 在 Player 层没有字幕偏移 API），只对外挂字幕生效，选到内嵌轨时会明说。

**投屏（DLNA / UPnP）**
- SSDP 发现局域网渲染端，电视类优先；本地文件由手机内置 HTTP 服务推流，网络地址直接把 URL 交给设备播放。
- 推流服务自己实现，Range / 206 / 416 语义按 RFC 7233 来，并在 JVM 上用真实套接字断言过（见下方「自测」）。
- DIDL-Lite 元数据由本机拼装，`res@protocolInfo` 与流服务真实 `Content-Type` 一致，并带 `size` 与 `duration`（很多电视靠 duration 决定进度条能否拖）。字幕作为可选增强一并暴露，设备因此拒绝时自动退回纯视频重投。
- 投上后手机自动切到大屏遥控视图：大进度条、播放/暂停、±跳转、停止、电视音量、状态指示灯、一键重连、一键切回本机、常用设备置顶。
- 投屏期间挂 `mediaPlayback` 前台服务并持 PARTIAL_WAKE_LOCK，通知栏可直接暂停 / 停止；断开、退出播放页或远端失联即停服务。
- 本机地址优先取 ConnectivityManager 上 Wi-Fi / 以太网（非 VPN）的私有 IPv4，排除回环、链路本地与蜂窝；服务绑全接口，换网不需要重启监听。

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
| Media3 | 1.11.1（common、exoplayer、hls、dash、ui） |

依赖解析需要联网访问 `google()`、`mavenCentral()` 与 `https://jitpack.io`（UPnPCast 只发在 JitPack）。

```bash
# 指向自己的 SDK（不要提交这个文件）
echo "sdk.dir=/path/to/Android/sdk" > local.properties

./gradlew :app:assembleDebug      # 调试包
./gradlew :app:assembleRelease    # 混淆 + 资源收缩后的发布包
./gradlew :app:lintRelease        # 当前基线：0 error / 20 warning
```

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
- 本仓库的构建、lint 与 39 项套接字断言都在云端完成，没有真机 / 模拟器 / 局域网接收端环境，界面手感与电视兼容性需在设备上确认。

## 版本

`app/build.gradle.kts` 里的 `versionName` / `versionCode` 与根目录 `CHANGELOG.txt` 一一对应，设置页顶栏显示当前版本号（区分新旧包最省事的办法）。每个版本的 APK 挂在 GitHub Release 上，不提交进 git 历史。

## 第三方依赖

| 依赖 | 版本 | 说明 |
| --- | --- | --- |
| Jetpack Compose BOM / Material 3 | 2025.10.01 | 全部界面 |
| Media3（ExoPlayer + UI + HLS + DASH） | 1.11.1 | Apache 2.0 |
| Navigation Compose | 2.8.9 | 四个路由：library、folder、player、settings |
| DataStore Preferences | 1.1.7 | 设置项、播放进度、最后播放时间、常用投屏设备 |
| [UPnPCast](https://github.com/yinnho/UPnPCast) | v1.3.0（JitPack，MIT） | SSDP 发现与 AVTransport / RenderingControl 控制；它带入且未被引用的 appcompat、material、recyclerview 已用 `exclude` 剔除 |
| kotlinx-coroutines | 1.10.2 | |

## 许可

本仓库当前**未声明开源许可**，默认保留所有权利。UPnPCast 为 MIT 且自带 LICENSE，商用/分发前请确认要补一个许可证文件（需要的话直接加）。

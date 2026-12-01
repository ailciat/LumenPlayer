# Media3 / ExoPlayer 通过反射加载部分扩展（HLS/DASH/RTSP），保留其类
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.extractor.** { *; }
# RTMP：DefaultDataSource 里是按类名字符串反射建 RtmpDataSource$Factory 的，
# 全项目没有一处静态引用，不 keep 就会被 R8 整段删掉（release dex 里查不到该类，已证实）。
-keep class androidx.media3.datasource.rtmp.** { *; }
-dontwarn androidx.media3.**

# 数据实体
-keep class com.lumen.player.data.** { *; }

# 1.1.2 复查过、确认不需要再加的保留规则（写在这里免得下次又有人补）：
# · fi.iki.elonen.*（NanoHTTPD）：没有反射入口，只在「挑不到本机 IP」的兜底路径里被
#   UPnPCast 的 LocalFileServer 用到，正常混淆即可，keep 它反而会让 R8 不敢瘦身。
# · androidx.datastore.*：纯 API 调用 + Preferences 序列化，无反射。
# · com.yinnho.upnpcast.*：库自带的 consumer 规则已经 keep 了 DLNACast 与 types，
#   internal 包全靠我们直接调用，没有按名字反射的地方。

# libVLC：Java 侧方法大量由 VLC 的 C 代码按名字/签名反向调用（MediaPlayer.Event、
# VLCTracking、aaclib 回调等），R8 一改名 native 就直接找不到方法。整包 keep，
# 这些类都在 AAR 里、本来也不指望混淆省多少体积。
-keep class org.videolan.libvlc.** { *; }
-keep interface org.videolan.libvlc.** { *; }
-dontwarn org.videolan.libvlc.**

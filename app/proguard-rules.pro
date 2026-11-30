# Media3 / ExoPlayer 通过反射加载部分扩展（HLS/DASH/RTSP），保留其类
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.extractor.** { *; }
-dontwarn androidx.media3.**

# 数据实体
-keep class com.lumen.player.data.** { *; }

# 1.1.2 复查过、确认不需要再加的保留规则（写在这里免得下次又有人补）：
# · fi.iki.elonen.*（NanoHTTPD）：没有反射入口，只在「挑不到本机 IP」的兜底路径里被
#   UPnPCast 的 LocalFileServer 用到，正常混淆即可，keep 它反而会让 R8 不敢瘦身。
# · androidx.datastore.*：纯 API 调用 + Preferences 序列化，无反射。
# · com.yinnho.upnpcast.*：库自带的 consumer 规则已经 keep 了 DLNACast 与 types，
#   internal 包全靠我们直接调用，没有按名字反射的地方。
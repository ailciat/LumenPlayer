package com.lumen.player.player

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumen.player.R
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

/**
 * 兼容模式引擎：libVLC 自带一整套软件解码器，覆盖系统 MediaCodec 啃不动的那批文件
 * —— RM / RMVB、WMV / ASF、MPEG-2 与 DVD 的 VOB / IFO、DivX·Xvid 的老 AVI、
 * 带 DTS / TrueHD 音轨的 MKV，以及各种「头尾残缺」的破损容器。
 *
 * 刻意保持孤立：它不实现 Media3 的 `Player`，不进 [com.lumen.player.LumenApp]，
 * 也不参与投屏与画中画（那两个都依赖 Media3 的 `PlayerView` 与时间线语义）。
 * 只有两种情况会被拉起来：ExoPlayer 报解码类错误，或者用户在设置里把兼容模式设为默认。
 *
 * LibVLC 本身来自进程级单例 [VlcEngine]；本类只持有自己的 [MediaPlayer]，
 * 且必须等播放页稳定后由 [init] 创建，不在构造 / 组合 / 动画帧里碰 native。
 * 生命周期绑在播放页上：[release] 之后实例不可复用。
 */
class CompatPlayer(private val context: Context) {

    /* ------------------------------------------------------------ 对外状态 */

    var isPlaying by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var buffering by mutableStateOf(false)
        private set
    /** 已经是给人看的句子（不是错误码），null 表示没有错误。 */
    var errorMessage by mutableStateOf<String?>(null)
        private set
    /** true 表示错在引擎本身（LibVLC 或 MediaPlayer 没建起来），跟要放的文件无关。 */
    var engineLevelError by mutableStateOf(false)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    /** 字幕延迟，毫秒。libVLC 运行时就能改，不像 Media3 那样要重写字幕档。 */
    var subtitleDelayMs by mutableLongStateOf(0L)
        private set
    /** 画面比例，null 表示按源片。 */
    var aspectRatio by mutableStateOf<String?>(null)
        private set
    /** 音轨 / 字幕轨变动计数，Compose 侧靠它重读 [audioTracks]、[subtitleTracks]。 */
    var tracksVersion by mutableIntStateOf(0)
        private set
    var selectedAudioId by mutableIntStateOf(-1)
        private set
    var selectedSpuId by mutableIntStateOf(-1)
        private set

    /** 一条轨道：libVLC 只给 id 与名字，语言信息已经并进名字里。 */
    data class Track(val id: Int, val name: String)

    /** 播完当前这条时回调，由播放页决定是接下一集还是停住。 */
    var onEnded: (() -> Unit)? = null

    /* ------------------------------------------------------------ 引擎 */

    private var player: MediaPlayer? = null
    private var layout: VLCVideoLayout? = null
    private var media: Media? = null

    /**
     * `content://` 的视频只能靠文件描述符喂给 libVLC（它只认自己的 MRL，不认 Android Uri）。
     * 描述符必须一直攥在手里：`ParcelFileDescriptor` 被回收时会关掉 fd，
     * 那时 libVLC 还在读，表现就是播到一半黑屏。
     */
    private var descriptor: ParcelFileDescriptor? = null
    private var released = false

    /**
     * 在播放页稳定后（LaunchedEffect）调用，只建一次 [MediaPlayer]。
     * 返回 false 时 [errorMessage] 已经填好，界面直接展示即可。
     */
    fun init(): Boolean {
        if (released) return false
        if (player != null) return true
        errorMessage = null
        engineLevelError = true
        val engine = VlcEngine.get(context)
        if (engine == null) {
            // 失败现场（含堆栈与快照）已经由 VlcEngine 打过了，这里只补一句是谁在用
            VlcEngine.note("init: engine unavailable")
            errorMessage = context.getString(R.string.compat_engine_unavailable)
            return false
        }
        val created = runCatching { MediaPlayer(engine) }
            .onFailure { Log.e(Tag, "MediaPlayer creation failed\n${VlcEngine.dump()}", it) }
            .getOrNull()
        if (created == null) {
            errorMessage = context.getString(R.string.compat_media_player_failed)
            return false
        }
        created.setEventListener { event -> handle(event) }
        player = created
        engineLevelError = false
        VlcEngine.onPlayerCreated()
        // 页面可能已经先挂上了画面容器，这里补一次 attach
        layout?.let { target -> runCatching { created.attachViews(target, null, false, false) } }
        return true
    }

    /** 把画面挂到 [VLCVideoLayout] 上，库内部自己塞 SurfaceView 并跟随布局变化。 */
    fun attach(target: VLCVideoLayout) {
        if (released || layout === target) return
        detach()
        layout = target
        // 播放器还没建就得记一笔：attach 早于 init 时画面是靠 init 里补挂的
        VlcEngine.note("attach views player=${player != null}")
        player?.let { runCatching { it.attachViews(target, null, false, false) } }
    }

    fun detach() {
        if (layout == null) return
        layout = null
        player?.let { runCatching { it.detachViews() } }
    }

    /**
     * 装载并直接开播。三条来源按「本地路径 → 网络地址 → 描述符」挑第一条能用的，
     * 都用不上就报「打不开」；[subtitles] 是已经落到本地的字幕路径。
     */
    fun open(
        uri: Uri?,
        path: String?,
        descriptor: ParcelFileDescriptor?,
        subtitles: List<String>,
        startMs: Long
    ) {
        if (released) {
            runCatching { descriptor?.close() }
            return
        }
        errorMessage = null
        engineLevelError = false
        positionMs = 0L
        durationMs = 0L
        buffering = true
        closeMedia()

        val engine = VlcEngine.get(context)
        val session = player
        if (engine == null || session == null) {
            runCatching { descriptor?.close() }
            buffering = false
            engineLevelError = true
            errorMessage = context.getString(R.string.compat_engine_unavailable)
            VlcEngine.note("open aborted: engine unavailable")
            return
        }

        val local = path?.takeIf { it.isNotBlank() && File(it).isFile }
        val remote = uri?.scheme?.lowercase()?.takeIf { it in NetworkSchemes }
        val channel = when {
            local != null -> "file"
            remote != null -> "net"
            descriptor != null -> "fd"
            else -> "none"
        }
        // 只记文件名，不记整条路径；出问题时能对上是哪个文件就够了
        val name = local?.substringAfterLast('/') ?: uri?.lastPathSegment ?: "-"
        VlcEngine.note("open via $channel $name" + if (startMs > 0L) " @${startMs / 1000}s" else "")
        val source = when {
            local != null -> runCatching { Media(engine, Uri.fromFile(File(local))) }.getOrNull()
            remote != null -> runCatching { Media(engine, uri!!) }.getOrNull()
            descriptor != null -> runCatching { Media(engine, descriptor.fileDescriptor) }.getOrNull()
            else -> null
        }
        if (source == null) {
            VlcEngine.note("media rejected via $channel")
            runCatching { descriptor?.close() }
            buffering = false
            fail()
            return
        }
        this.descriptor = descriptor
        val opened = runCatching {
            if (remote != null) source.addOption(":http-user-agent=$USER_AGENT")
            // 续播位置用 VLC 自己的 start-time 落，比 play() 之后立刻改 time 可靠
            //（那一刻输入源还没打开，seek 会被丢掉）
            if (startMs > 1_000L) source.addOption(":start-time=$startMs")
            session.setMedia(source)
            subtitles.forEach { session.addSlave(IMedia.Slave.Type.Subtitle, it, false) }
            applyAspect()
            session.play()
            if (speed != 1f) session.setRate(speed)
        }
        if (opened.isFailure) {
            VlcEngine.note("startup threw: ${opened.exceptionOrNull()?.javaClass?.simpleName}")
            closeMedia()
            buffering = false
            fail()
            return
        }
        media = source
        selectedAudioId = -1
        selectedSpuId = -1
        tracksVersion++
    }

    fun playPause() {
        if (released) return
        val session = player ?: return
        if (session.isPlaying) session.pause() else session.play()
    }

    fun seekTo(ms: Long) {
        if (released) return
        val target = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        positionMs = target
        runCatching { player?.time = target }
    }

    fun skip(deltaMs: Long) {
        if (released) return
        seekTo((player?.time ?: 0L) + deltaMs)
    }

    /** 与 [MediaPlayer.setRate] 同名：Kotlin 侧不能叫 setSpeed，会和 speed 属性的 setter 撞签名。 */
    fun setRate(value: Float) {
        speed = value
        if (!released) player?.let { runCatching { it.setRate(value) } }
    }

    /** [id] 传 -1 表示关掉这一类轨道。 */
    fun selectAudio(id: Int) {
        if (released) return
        val session = player ?: return
        if (runCatching { session.setAudioTrack(id) }.isSuccess) {
            selectedAudioId = id
            tracksVersion++
        }
    }

    fun selectSubtitle(id: Int) {
        if (released) return
        val session = player ?: return
        if (runCatching { session.setSpuTrack(id) }.isSuccess) {
            selectedSpuId = id
            tracksVersion++
        }
    }

    /** 延迟上限 ±10 分钟，与 Media3 那边的字幕校准保持一致。 */
    fun shiftSubtitle(deltaMs: Long) {
        val next = (subtitleDelayMs + deltaMs).coerceIn(-MaxSubtitleDelayMs, MaxSubtitleDelayMs)
        subtitleDelayMs = next
        if (!released) player?.let { runCatching { it.setSpuDelay(next * 1_000L) } }
    }

    fun setAspect(value: String?) {
        if (aspectRatio == value) return
        aspectRatio = value
        applyAspect()
    }

    private fun applyAspect() {
        if (released) return
        player?.let { runCatching { it.setAspectRatio(aspectRatio) } }
    }

    fun audioTracks(): List<Track> = tracks(player?.audioTracks)
    fun subtitleTracks(): List<Track> = tracks(player?.spuTracks)

    private fun tracks(array: Array<MediaPlayer.TrackDescription>?): List<Track> =
        array?.map { Track(it.id, it.name.orEmpty()) }.orEmpty()

    /** 轮询兜底：只靠事件的话，个别版本的时间戳会滞后，进度条就卡住不动。 */
    fun tick() {
        if (released) return
        val session = player ?: return
        if (durationMs <= 0L) {
            val length = runCatching { session.length }.getOrDefault(0L)
            if (length > 0L) durationMs = length
        }
        if (!isPlaying) return
        val time = runCatching { session.time }.getOrDefault(0L)
        if (time > 0L) positionMs = time
    }

    private fun handle(event: MediaPlayer.Event) {
        if (released) return
        when (event.type) {
            MediaPlayer.Event.Playing -> {
                isPlaying = true
                buffering = false
                if (durationMs <= 0L) durationMs = runCatching { player?.length ?: 0L }.getOrDefault(0L)
            }
            MediaPlayer.Event.Paused -> isPlaying = false
            MediaPlayer.Event.Stopped -> {
                isPlaying = false
                buffering = false
            }
            MediaPlayer.Event.Opening -> buffering = true
            MediaPlayer.Event.Buffering -> buffering = event.getBuffering() < 99.9f
            MediaPlayer.Event.TimeChanged -> {
                positionMs = event.getTimeChanged()
                if (positionMs > 0L) buffering = false
            }
            MediaPlayer.Event.PositionChanged -> {
                val length = durationMs
                if (length > 0L) positionMs = (event.getPositionChanged() * length).toLong()
            }
            MediaPlayer.Event.LengthChanged -> durationMs = event.getLengthChanged()
            MediaPlayer.Event.ESAdded,
            MediaPlayer.Event.ESDeleted,
            MediaPlayer.Event.ESSelected -> {
                tracksVersion++
                selectedSpuId = runCatching { player?.spuTrack ?: -1 }.getOrDefault(-1)
                selectedAudioId = runCatching { player?.audioTrack ?: -1 }.getOrDefault(-1)
            }
            MediaPlayer.Event.EndReached -> {
                isPlaying = false
                buffering = false
                onEnded?.invoke()
            }
            MediaPlayer.Event.EncounteredError -> {
                buffering = false
                isPlaying = false
                fail()
            }
        }
    }

    /** 只给一句原因，弹窗外层会把它填进「兼容模式也没能播放：%s」。 */
    private fun fail() {
        engineLevelError = false
        VlcEngine.note("playback error")
        errorMessage = context.getString(R.string.compat_error_reason)
    }

    /** 起播链路里的意外异常：留下堆栈，同时复用同一条可见错误，别让异常穿到主线程。 */
    fun reportFailure(error: Throwable) {
        Log.e(Tag, "compat startup failed\n${VlcEngine.dump()}", error)
        errorMessage = context.getString(R.string.compat_error_reason)
    }

    fun release() {
        if (released) return
        released = true
        detach()
        val session = player
        if (session != null) {
            session.setEventListener(null)
            runCatching { session.stop() }
            closeMedia()
            runCatching { session.release() }
            player = null
            VlcEngine.onPlayerReleased()
        } else {
            closeMedia()
            VlcEngine.note("release: no MediaPlayer")
        }
        // 全局 LibVLC 归 [VlcEngine] 管，这里只放掉 MediaPlayer
        onEnded = null
    }

    private fun closeMedia() {
        runCatching { media?.release() }
        media = null
        descriptor?.let { runCatching { it.close() } }
        descriptor = null
    }

    companion object {
        private const val Tag = "CompatPlayer"
        /** 兼容模式能直接喂给 libVLC 的网络协议；`content://` 与 `file://` 走另两条路。 */
        private val NetworkSchemes = setOf("http", "https", "rtsp", "rtmp", "rtp", "udp")
        private const val USER_AGENT = "LumenPlayer/1.3.0"
        private const val MaxSubtitleDelayMs = 600_000L
    }
}

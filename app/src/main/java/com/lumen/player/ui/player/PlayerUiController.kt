package com.lumen.player.ui.player

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.lumen.player.R
import com.lumen.player.data.Prefs
import com.lumen.player.player.Playback
import com.lumen.player.player.SubtitleShift
import com.lumen.player.util.Format
import java.io.FileNotFoundException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.AccessDeniedException
import java.nio.file.NoSuchFileException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 画面比例。
 * FIT / ZOOM / FILL 直接映射 PlayerView 的 resizeMode；
 * ASPECT_16_9 / ASPECT_4_3 是把 PlayerView 塞进固定比例的容器里再裁切填满，
 * 用来覆盖「源不是 16:9 但我想按 16:9 铺满」这类需求。
 */
enum class ScaleMode { FIT, ZOOM, FILL, ASPECT_16_9, ASPECT_4_3 }

enum class Panel { SPEED, SUBTITLE, AUDIO, SUBTITLE_STYLE, SCALE, QUEUE, CAST }

/** 屏幕上的临时提示。 */
sealed interface Hud {
    /**
     * 竖向滑条（亮度 / 音量）。
     * · [title] 用作无障碍描述
     * · [end] 为 true 时贴屏幕右侧（音量），否则贴左侧（亮度）
     */
    data class Bar(
        val title: String,
        val icon: ImageVector,
        val value: Float,
        val end: Boolean = false
    ) : Hud

    /**
     * 横向拖动进度时的中央浮层。
     * 拖过程中只更新这个数字，松手才真正 seekTo，所以这里不代表播放器状态。
     */
    data class Seek(val targetMs: Long, val totalMs: Long, val deltaMs: Long) : Hud
}

/**
 * 双击快进 / 快退的瞬时状态。
 * · [millis] 这一连串双击累计的位移，用于文案
 * · [forward] 方向，决定弧形贴哪一边
 * · [burst] 连击次数，用于让三个箭头重新跑一遍动画
 */
data class DoubleTap(val millis: Long, val forward: Boolean, val burst: Int)

/**
 * 播放页的 UI 状态机：把 ExoPlayer 的回调翻译成 Compose 状态，
 * 并负责控制条自动隐藏、进度记忆。
 */
@OptIn(UnstableApi::class)
class PlayerUiController(
    private val player: ExoPlayer,
    private val context: Context,
    private val scope: CoroutineScope,
    initialResumeEnabled: Boolean,
    initialSkipSeconds: Int
) {
    var isPlaying by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var bufferedMs by mutableLongStateOf(0L)
        private set
    var isBuffering by mutableStateOf(true)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    /**
     * 上一次失败是不是「解码器 / 封装」这一类。这类错误换 libVLC 还有戏，
     * 播放页据此给出兼容模式入口；文件不存在、没权限、断网都不算。
     */
    var needsCompat by mutableStateOf(false)
        private set
    var title by mutableStateOf("")
        private set
    /**
     * 当前是队列里的第几个。`player.currentMediaItemIndex` 本身不是可观察状态，
     * 面板开着时切集不会触发重算，所以这里镜像一份给选集面板做高亮。
     */
    var mediaIndex by mutableIntStateOf(0)
        private set
    var videoAspect by mutableFloatStateOf(0f)
        private set
    var tracksVersion by mutableIntStateOf(0)
        private set

    var controlsVisible by mutableStateOf(true)
    var locked by mutableStateOf(false)
    var scrubbing by mutableStateOf(false)
    var panel by mutableStateOf<Panel?>(null)
    var hud by mutableStateOf<Hud?>(null)
    var doubleTap by mutableStateOf<DoubleTap?>(null)
        private set
    var speed by mutableFloatStateOf(1f)
    var scaleMode by mutableStateOf(ScaleMode.FIT)
    var resumed by mutableStateOf(false)

    /** 双击 / 按钮快进快退的步长，与设置页保持一致。 */
    var skipSeconds by mutableIntStateOf(initialSkipSeconds)

    /**
     * 是否记忆播放进度。设置页改了只更新这个字段，
     * 不能拿它当 remember 的 key —— 重建控制器会顺带清空播放队列。
     */
    var resumeEnabled = initialResumeEnabled

    /**
     * 无痕模式：完全不碰进度存储。存和清都是写，
     * 「不写入观看进度」要连「看完清掉旧位置」一起挡掉，否则无痕反而抹掉了正常模式的记录。
     */
    var incognito by mutableStateOf(false)

    /** 是否允许写进度：记住开关开着且不在无痕模式。 */
    private val storesProgress: Boolean get() = resumeEnabled && !incognito

    /** 队列播完是否自动接下一个，跟随设置页。 */
    var autoPlayNext by mutableStateOf(true)

    /**
     * 投屏中：手机只是遥控器，本机的播放、跳转、换集都要先断开，
     * 否则手机和电视各放各的，进度也对不上。
     */
    var casting by mutableStateOf(false)

    /** 本次拖拽的起点，用于在预览气泡里显示带符号的增量。 */
    var scrubFromMs by mutableLongStateOf(0L)
        private set

    /* ------------------------------------------------------------ 长按临时倍速 */

    /**
     * 长按屏幕临时加速中。
     * 只在按住期间为 true，松手、切集、锁定、投屏都要把它清掉并恢复 [speed]。
     */
    var boosting by mutableStateOf(false)
        private set

    /* ------------------------------------------------------------ 自由缩放 / 平移 */

    /** 双指捏合的放大倍数，1f~4f；平移只在放大后才有意义。 */
    var zoom by mutableFloatStateOf(1f)
        private set
    var panX by mutableFloatStateOf(0f)
        private set
    var panY by mutableFloatStateOf(0f)
        private set

    /** 是否已经进入放大态，手势层用它决定单指拖动是「平移画面」还是「亮度/进度」。 */
    val zoomed: Boolean get() = zoom > ZoomEpsilon

    /* ------------------------------------------------------------ 锁定态解锁按钮 */

    /**
     * 锁定模式下解锁按钮的显隐。
     * 与 [controlsVisible] 分开：控制条该不该出来由播放状态决定，
     * 而解锁按钮是「锁定中点一下屏幕给自己一个确认」，两者节奏不同，混用会互相打断。
     */
    var lockHintVisible by mutableStateOf(true)
        private set

    /* ------------------------------------------------------------ 字幕 */

    /**
     * PlayerView 由 VideoSurface 建立后挂进来，字幕样式要直接改它的 SubtitleView。
     * 某些设备/时机拿不到 SubtitleView，所有使用处都按可空处理。
     */
    var playerView by mutableStateOf<PlayerView?>(null)
        private set

    /** 字幕时间轴偏移，毫秒。落库由 [setSubtitleOffset] 负责，重建播放器在 [scheduleSubtitleShift]。 */
    var subtitleOffsetMs by mutableIntStateOf(0)
        private set

    /** 字幕校准的结果提示，几秒后自动清空。 */
    var subtitleNote by mutableStateOf<String?>(null)
        private set

    /* ------------------------------------------------------------ PiP 几何 */

    /**
     * 视频画面相对窗口的位置（像素）。
     * 进小窗前 MainActivity 用它当 `setSourceRectHint`，系统才会从这块区域平滑飞进去。
     */
    var pipRectInWindow by mutableStateOf<Rect?>(null)
        private set

    private var hideJob: Job? = null
    private var hudJob: Job? = null
    private var doubleTapJob: Job? = null
    private var lockHideJob: Job? = null
    private var lockHintJob: Job? = null
    private var subtitleShiftJob: Job? = null
    private var subtitleNoteJob: Job? = null
    private var trackedId = -1L
    private var trackedPosition = 0L

    /** 已经带偏移重建过的队列下标与偏移值，避免同一集同一偏移重复 replaceMediaItem。 */
    private var shiftedIndex = -1
    private var shiftedOffset = Int.MIN_VALUE

    /**
     * 自己 replaceMediaItem 之后 ExoPlayer 也会发一次 onMediaItemTransition。
     * 那个回调不能当成换集处理（会清记录→再重建→无限循环），用一个时间窗把它认出来。
     */
    private var selfReplaceUntilMs = 0L

    /**
     * 判断这次 transition 是不是字幕校准自己 replaceMediaItem 触发的。
     * 必须在更新 trackedId 之前问，否则换集也会「看起来一样」。
     */
    private fun isSelfReplace(mediaItem: MediaItem?): Boolean {
        if (selfReplaceUntilMs == 0L) return false
        if (SystemClock.elapsedRealtime() >= selfReplaceUntilMs) {
            selfReplaceUntilMs = 0L
            return false
        }
        return (mediaItem?.mediaId?.toLongOrNull() ?: -1L) == trackedId
    }

    /** 当前这一集**未偏移**的原始外挂字幕清单，回到 0 偏移时要靠它还原。 */
    private var subtitleSnapshot: Pair<String, List<MediaItem.SubtitleConfiguration>>? = null

    /** 关闭连播时停在结尾，此时按播放或下一个代表用户想手动前进。 */
    private var endedOnCurrent = false

    /** 回退到上一集结尾会再触发一次 transition，用这个标志把它吞掉。 */
    private var rewindingInternally = false

    /** 播放器是全局单例，旧控制器退出组合比新控制器起步还晚，靠这个标志收声。 */
    private var disposed = false

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            if (disposed) return
            isPlaying = playing
            if (!playing) persistPosition()
            scheduleHide()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (disposed) return
            isBuffering = state == Player.STATE_BUFFERING
            refreshDuration()
            when (state) {
                Player.STATE_READY -> {
                    errorMessage = null
                    needsCompat = false
                    // 建单时序号可能没挪动，播放器不会补发 transition，这里兜一次
                    mediaIndex = player.currentMediaItemIndex
                }
                Player.STATE_ENDED -> {
                    clearRememberedPosition()
                    controlsVisible = true
                    isPlaying = false
                }
                else -> Unit
            }
            scheduleHide()
        }

        override fun onPlayerError(error: PlaybackException) {
            errorMessage = describeError(error)
            needsCompat = isDecoderClass(error)
            isBuffering = false
            controlsVisible = true
        }

        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.width > 0 && size.height > 0) {
                videoAspect = size.width * size.pixelWidthHeightRatio / size.height
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            tracksVersion++
            refreshDuration()
        }

        override fun onMediaItemTransition(
            mediaItem: androidx.media3.common.MediaItem?,
            reason: Int
        ) {
            if (disposed || rewindingInternally) return
            mediaIndex = player.currentMediaItemIndex
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && !autoPlayNext) {
                stopAtCurrentEnd()
                return
            }
            endedOnCurrent = false
            persistPosition()
            title = Format.nameWithoutExtension(
                mediaItem?.mediaMetadata?.title?.toString().orEmpty()
            )
            // 字幕校准是「同一集换一条字幕重挂」，ExoPlayer 也会发一次 transition。
            // 把它当成换集会清掉重建记录，接着又重建一遍，永远循环；缩放也会被抹掉。
            val selfReplace = isSelfReplace(mediaItem)
            // 加速按住时切集：新的 MediaItem 会继承 playbackParameters，
            // 这里不能把 2.0x 当成用户设定的倍速记下来，否则松手也回不去。
            if (boosting) player.setPlaybackSpeed(BOOST_SPEED) else speed = player.playbackParameters.speed
            trackedId = mediaItem?.mediaId?.toLongOrNull() ?: -1L
            trackedPosition = 0L
            if (selfReplace) {
                shiftedIndex = player.currentMediaItemIndex
                shiftedOffset = subtitleOffsetMs
            } else {
                // 换集后队列里是原始字幕，偏移要重新落一次；错开一点等 transition 收尾
                shiftedIndex = -1
                shiftedOffset = Int.MIN_VALUE
                subtitleSnapshot = null
                resetTransform()
                if (subtitleOffsetMs != 0) scheduleSubtitleShift(SUBTITLE_SHIFT_SETTLE_MS, nag = false)
            }
            refreshDuration()
            showControls()
        }
    }

    init {
        player.addListener(listener)
        isPlaying = player.isPlaying
        title = Format.nameWithoutExtension(
            player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
        )
        trackedId = player.currentMediaItem?.mediaId?.toLongOrNull() ?: -1L
        mediaIndex = player.currentMediaItemIndex
        speed = player.playbackParameters.speed
        refreshDuration()
        positionMs = player.currentPosition.coerceAtLeast(0L)
        isBuffering = player.playbackState == Player.STATE_BUFFERING ||
            player.playbackState == Player.STATE_IDLE
    }

    fun dispose() {
        disposed = true
        persistPosition()
        // 手指还按着就退页，必须把倍速还回去，否则下一集/下一次播放停在 2.0x
        if (boosting) {
            boosting = false
            runCatching { player.setPlaybackSpeed(speed) }
        }
        player.removeListener(listener)
        hideJob?.cancel()
        hudJob?.cancel()
        doubleTapJob?.cancel()
        lockHideJob?.cancel()
        lockHintJob?.cancel()
        subtitleShiftJob?.cancel()
        subtitleNoteJob?.cancel()
        playerView = null
        resetTransform()
        subtitleSnapshot = null
        selfReplaceUntilMs = 0L
    }

    /** 播放过程中的定时刷新，由界面里的 LaunchedEffect 调用。 */
    fun tick() {
        if (player.isPlaying && !scrubbing) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
        }
        bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
        trackedPosition = positionMs
        if (durationMs <= 0) refreshDuration()
    }

    /** 投屏中挡掉本机操作，顺手解释一句，免得像是按钮坏了。 */
    private fun blockedByCast(): Boolean {
        if (!casting) return false
        Toast.makeText(context, R.string.cast_locked_local, Toast.LENGTH_SHORT).show()
        showControls()
        return true
    }

    fun togglePlayPause() {
        if (blockedByCast()) return
        when {
            player.isPlaying -> player.pause()
            // 停在结尾时再按播放，语义是「手动接下一个」
            endedOnCurrent -> advanceManually()
            else -> {
                endedOnCurrent = false
                player.play()
            }
        }
        showControls()
    }

    fun seekTo(ms: Long) {
        if (blockedByCast()) return
        val target = ms.coerceIn(0L, if (durationMs > 0) durationMs else ms.coerceAtLeast(0L))
        endedOnCurrent = false
        player.seekTo(target)
        positionMs = target
        showControls()
    }

    fun skip(seconds: Int) {
        seekTo(player.currentPosition + seconds * 1000L)
    }

    /**
     * 双击画面触发的一次跳转：真正的 seek 仍走 [skip]，
     * 这里只维护弧形动画需要的累计状态。
     */
    fun doubleTapSeek(seconds: Int) {
        if (blockedByCast()) return
        skip(seconds)
        val forward = seconds >= 0
        val last = doubleTap?.takeIf { it.forward == forward }
        doubleTap = DoubleTap(
            millis = (last?.millis ?: 0L) + seconds * 1000L,
            forward = forward,
            burst = (last?.burst ?: 0) + 1
        )
        doubleTapJob?.cancel()
        doubleTapJob = scope.launch {
            delay(DOUBLE_TAP_MS)
            doubleTap = null
        }
    }

    fun next() {
        if (blockedByCast()) return
        val wasEnded = endedOnCurrent
        if (player.mediaItemCount > 0) {
            if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.seekTo(0, 0L)
        }
        if (wasEnded) player.play()
        showControls()
    }

    /** 停在结尾时用户主动前进：走一次正常的 seek，再恢复播放。 */
    private fun advanceManually() {
        endedOnCurrent = false
        if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.seekTo(0, 0L)
        player.play()
    }

    fun previous() {
        if (blockedByCast()) return
        endedOnCurrent = false
        if (player.mediaItemCount > 0) {
            if (player.currentPosition > 5_000 && player.currentMediaItemIndex > 0) {
                player.seekTo(player.currentMediaItemIndex, 0L)
            } else if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
            } else {
                player.seekTo(0L)
            }
        }
        showControls()
    }

    /** 播放队列装载时就发现文件没了之类，直接给一句结论，不用等 ExoPlayer 报笼统的 IO 错。 */
    fun showError(message: String) {
        errorMessage = message
        isBuffering = false
        controlsVisible = true
    }

    /** 与 [describeError] 里判给 err_decoder / err_container 的那批码一致。 */
    private fun isDecoderClass(error: PlaybackException): Boolean =
        when (error.errorCode) {
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> true
            // MediaCodec 起不来 / 认不出编码，ExoPlayer 都会归到上面这几个码里
            else -> false
        }

    /**
     * 把 ExoPlayer 的错误码翻成人话。errorCodeName（ERROR_IO 之类）对用户没有信息量，
     * 真正的原因多半在 cause 链里：文件被删 / 没权限 / 连不上 / 解码器不支持这条轨。
     * 认不出来的仍然原样回显，至少我能从截图里看出是哪个码。
     */
    private fun describeError(error: PlaybackException): String {
        val code = error.errorCode
        val causes = generateSequence(error.cause) { it.cause }.toList()
        val remote = player.currentMediaItem?.localConfiguration?.uri?.scheme.let {
            it == "http" || it == "https" || it == "rtsp"
        }
        fun text(@StringRes res: Int) = context.getString(res)
        return when {
            // 先按原始异常判定，比错误码更准：ERROR_CODE_IO_UNSPECIFIED 底下多半是这些
            causes.any { it is FileNotFoundException || it is NoSuchFileException } ->
                text(R.string.err_file_missing)
            causes.any { it is SecurityException || it is AccessDeniedException } -> text(R.string.err_permission)
            causes.any { it is SocketTimeoutException || it is InterruptedIOException } -> text(R.string.err_timeout)
            causes.any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException } ->
                text(R.string.err_network)
            code == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> text(R.string.err_file_missing)
            code == PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> text(R.string.err_permission)
            code == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> text(R.string.err_cleartext)
            code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                code == PlaybackException.ERROR_CODE_TIMEOUT -> text(R.string.err_timeout)
            code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                code == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
                code == PlaybackException.ERROR_CODE_REMOTE_ERROR -> text(R.string.err_network)
            code == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                code == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                code == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                code == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                code == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> text(R.string.err_decoder)
            code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> text(R.string.err_container)
            code == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                code == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                text(if (remote) R.string.err_network else R.string.err_file_missing)
            else -> error.errorCodeName
        }
    }

    fun retry() {
        // 起播就没能装进队列时，prepare() 什么都不会做，别让加载圈空转
        if (player.mediaItemCount == 0) {
            errorMessage = context.getString(R.string.err_startup)
            isBuffering = false
            controlsVisible = true
            return
        }
        errorMessage = null
        needsCompat = false
        endedOnCurrent = false
        isBuffering = true
        // 重试也可能同步抛（例如队列已经空了），同样转成卡片而不是崩主线程
        runCatching {
            player.prepare()
            player.play()
        }.onFailure { error ->
            isBuffering = false
            controlsVisible = true
            errorMessage = error.message ?: context.getString(R.string.err_startup)
        }
    }

    fun toggleControls() {
        if (controlsVisible) {
            hideJob?.cancel()
            controlsVisible = false
        } else {
            showControls()
        }
    }

    fun showControls() {
        if (locked) return
        controlsVisible = true
        scheduleHide()
    }

    private fun scheduleHide() {
        hideJob?.cancel()
        if (!controlsVisible || locked || panel != null || !isPlaying) return
        hideJob = scope.launch {
            delay(HIDE_DELAY_MS)
            if (!scrubbing && panel == null && isPlaying && !locked) controlsVisible = false
        }
    }

    fun openPanel(target: Panel) {
        panel = target
        hideJob?.cancel()
    }

    fun closePanel() {
        panel = null
        showControls()
    }

    fun changeSpeed(value: Float) {
        // 用户在加速期间手动选倍速，以选的值为准，临时加速同时结束
        boosting = false
        speed = value
        player.setPlaybackSpeed(value)
    }

    /**
     * 长按屏幕临时 2.0x。
     * 锁定态与投屏态直接不触发：前者手势层本就关掉，后者本机没在播，加速没有意义还会误导用户。
     */
    fun startBoost() {
        if (boosting || locked || casting) return
        boosting = true
        runCatching { player.setPlaybackSpeed(BOOST_SPEED) }
    }

    /** 松手立刻恢复。即便按住期间切了集，[speed] 也没被 2.0x 污染（见 onMediaItemTransition）。 */
    fun endBoost() {
        if (!boosting) return
        boosting = false
        runCatching { player.setPlaybackSpeed(speed) }
    }

    fun cycleScaleMode() {
        scaleMode = when (scaleMode) {
            ScaleMode.FIT -> ScaleMode.ZOOM
            ScaleMode.ZOOM -> ScaleMode.FILL
            ScaleMode.FILL -> ScaleMode.ASPECT_16_9
            ScaleMode.ASPECT_16_9 -> ScaleMode.ASPECT_4_3
            ScaleMode.ASPECT_4_3 -> ScaleMode.FIT
        }
    }

    /** 面板里直接点选一档。名字不能叫 setScaleMode——那会和 scaleMode 属性的 setter 撞 JVM 签名。 */
    fun chooseScaleMode(mode: ScaleMode) {
        if (scaleMode == mode) return
        scaleMode = mode
        showControls()
    }

    /**
     * 记录一次捏合/平移结果，顺带做夹限：
     * 放大倍数卡在 1f~4f；平移量不能超过放大后溢出的那一圈，否则画面会被拖出边框露黑底。
     * [viewWidth] / [viewHeight] 是被变换的那个 View 的像素尺寸。
     */
    fun applyTransform(zoom: Float, offsetX: Float, offsetY: Float, viewWidth: Float, viewHeight: Float) {
        val next = if (zoom.isFinite()) zoom.coerceIn(1f, MaxZoom) else 1f
        val maxX = if (viewWidth > 0f) viewWidth * (next - 1f) / 2f else 0f
        val maxY = if (viewHeight > 0f) viewHeight * (next - 1f) / 2f else 0f
        this.zoom = next
        panX = if (offsetX.isFinite()) offsetX.coerceIn(-maxX, maxX) else 0f
        panY = if (offsetY.isFinite()) offsetY.coerceIn(-maxY, maxY) else 0f
    }

    fun resetTransform() {
        zoom = 1f
        panX = 0f
        panY = 0f
    }

    fun toggleLock() {
        locked = !locked
        if (locked) {
            // 按住加速时锁屏，先恢复倍速，不然解锁后还是 2x
            endBoost()
            panel = null
            hideJob?.cancel()
            lockHideJob?.cancel()
            lockHideJob = scope.launch { delay(1_600); if (locked) controlsVisible = false }
            showLockHint()
        } else {
            lockHideJob?.cancel()
            lockHintJob?.cancel()
            lockHintVisible = true
            showControls()
        }
    }

    /**
     * 锁定中点屏幕：把解锁按钮再亮 3 秒。
     * 不动 [controlsVisible]，避免和控制条自己的自动隐藏抢状态。
     */
    fun showLockHint() {
        lockHintVisible = true
        lockHintJob?.cancel()
        lockHintJob = scope.launch {
            delay(LOCK_HINT_MS)
            lockHintVisible = false
        }
    }

    // 拖拽进度条
    fun onScrubStart() {
        if (blockedByCast()) return
        if (!scrubbing) scrubFromMs = positionMs
        scrubbing = true
        hideJob?.cancel()
        // 预览气泡长在进度条上，拖动时要把控制层带出来
        showControls()
    }

    /** 拖动中途被打断（例如第二根手指落下转成捏合）：丢掉预览，回到拖动前的位置。 */
    fun onScrubCancel() {
        if (!scrubbing) return
        scrubbing = false
        positionMs = scrubFromMs
    }

    fun onScrub(fraction: Float) {
        // 没进入拖拽态就别动 positionMs，投屏被挡下时进度条不该跟着跑
        if (!scrubbing || durationMs <= 0) return
        positionMs = (fraction.coerceIn(0f, 1f) * durationMs).toLong()
    }

    fun onScrubEnd() {
        if (!scrubbing) return
        scrubbing = false
        seekTo(positionMs)
        showControls()
    }

    // 字幕 / 音轨
    fun textGroups(): List<Tracks.Group> =
        player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }

    fun audioGroups(): List<Tracks.Group> =
        player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }

    fun subtitlesDisabled(): Boolean =
        player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

    fun selectTrack(type: Int, group: Tracks.Group?) {
        val builder = player.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(type)
        if (group == null) {
            builder.setTrackTypeDisabled(type, true)
        } else {
            builder.setTrackTypeDisabled(type, false)
            val supported = (0 until group.length).filter { group.isTrackSupported(it) }
            if (supported.isNotEmpty()) {
                builder.setOverrideForType(
                    androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, supported)
                )
            }
        }
        player.trackSelectionParameters = builder.build()
        tracksVersion++
        showControls()
    }

    fun isTrackSelected(group: Tracks.Group): Boolean =
        (0 until group.length).any { group.isTrackSelected(it) }

    fun showHud(state: Hud?) {
        hud = state
        if (state == null) hudJob?.cancel()
    }

    /* ------------------------------------------------------------ PiP 几何 */

    /**
     * VideoSurface 每次布局后把画面相对窗口的矩形交进来（Compose 像素坐标）。
     * MainActivity 进小窗前调 [pipSourceRectHint] 拿 `sourceRectHint`，
     * 宽高比继续用 [videoAspect]，这里不重复存一份以免对不上。
     */
    fun setPipGeometry(rectInWindow: Rect?) {
        pipRectInWindow = rectInWindow
    }

    /** 交给 `PictureInPictureParams.Builder().setSourceRectHint(...)` 的整型矩形，拿不到就返回 null。 */
    fun pipSourceRectHint(): android.graphics.Rect? {
        val rect = pipRectInWindow ?: return null
        if (!rect.isFinite || rect.isEmpty) return null
        val left = rect.left.roundToInt()
        val top = rect.top.roundToInt()
        val right = rect.right.roundToInt()
        val bottom = rect.bottom.roundToInt()
        // 小于 2 像素的矩形系统会直接忽略，但更常见的是画面被变换/移出屏幕，这里一并挡掉
        if (right - left < 2 || bottom - top < 2) return null
        return android.graphics.Rect(left, top, right, bottom)
    }

    /* ------------------------------------------------------------ 字幕样式 / 偏移 */

    /** VideoSurface 创建与释放 PlayerView 时挂载，字幕样式要拿到它的 SubtitleView。 */
    fun attachPlayerView(view: PlayerView?) {
        playerView = view
    }

    /**
     * 设置页/面板改了偏移：落库 + 延迟重建当前这一集的字幕。
     * 投屏与锁定不拦：偏移只影响字幕档，不动播放状态。
     */
    fun setSubtitleOffset(ms: Int) {
        val next = ms.coerceIn(-MaxSubtitleOffsetMs, MaxSubtitleOffsetMs)
        if (next == subtitleOffsetMs) return
        subtitleOffsetMs = next
        scope.launch { Prefs.setSubtitleOffsetMs(context, next) }
        scheduleSubtitleShift(SUBTITLE_SHIFT_DEBOUNCE_MS, nag = true)
    }

    /**
     * 与设置里的持久值对齐（重进播放页时首帧还是默认值）。
     * 值相同就不动手，避免 setSubtitleOffset 写库后流程回流再重建一次。
     */
    fun syncSubtitleOffset(ms: Int) {
        val next = ms.coerceIn(-MaxSubtitleOffsetMs, MaxSubtitleOffsetMs)
        if (next == subtitleOffsetMs) return
        subtitleOffsetMs = next
        scheduleSubtitleShift(SUBTITLE_SHIFT_SETTLE_MS, nag = false)
    }

    /**
     * 偏移生效策略：**停止连按 500ms 后批量重建一次**。
     * 每按一次 +0.5s 就 replaceMediaItem 会让播放器反复重开字幕轨，画面会闪；
     * 合并成一次之后，用户感受到的只是最后一次调整。
     */
    private fun scheduleSubtitleShift(delayMs: Long, nag: Boolean) {
        subtitleShiftJob?.cancel()
        subtitleShiftJob = scope.launch {
            if (delayMs > 0L) delay(delayMs)
            rebuildSubtitleOffset(nag)
        }
    }

    /**
     * 用当前偏移重写外挂字幕档并替换 MediaItem，进度与播放状态原样接回去。
     *
     * · 没有外挂字幕（纯内嵌轨）→ 明确提示「只对外挂字幕档生效」，不假装成功；
     * · 选中的是内嵌轨但同档确有外挂字幕 → 照样重建（用户随时可以切到外挂轨），
     *   但同样给一句提示，免得他以为画面上的字幕会动；
     * · 读写失败 → 静默退回原字幕，不影响播放。
     */
    private suspend fun rebuildSubtitleOffset(nag: Boolean) {
        if (disposed) return
        val index = player.currentMediaItemIndex
        val item = runCatching { player.getMediaItemAt(index) }.getOrNull() ?: return
        val configs = item.localConfiguration?.subtitleConfigurations.orEmpty()
        val offset = subtitleOffsetMs
        // 同一集同一偏移只重建一次；从没偏移过又要回到 0，也没必要折腾播放器
        if (shiftedIndex == index && shiftedOffset == offset) return
        if (offset == 0 && shiftedOffset == Int.MIN_VALUE) return
        // replaceMediaItem 之后队列里存的就是偏移过的字幕，要还原必须回到首次记录的原始清单
        val snapshot = subtitleSnapshot
        val base = if (snapshot?.first == item.mediaId) snapshot.second else configs
        if (snapshot?.first != item.mediaId) subtitleSnapshot = item.mediaId to configs

        if (configs.isEmpty()) {
            if (nag) noteSubtitle(context.getString(R.string.subtitle_offset_embedded))
            return
        }

        val position = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.isPlaying
        val rebuilt = withContext(Dispatchers.IO) {
            runCatching {
                val shifted = base.map { config ->
                    val mime = config.mimeType
                    if (offset == 0 || mime == null || !Playback.isShiftable(mime)) {
                        config
                    } else {
                        val uri = runCatching {
                            SubtitleShift.shiftToFile(context, config.uri, offset, mime)
                        }.getOrNull()
                        // 生成失败就留原字幕，宁可没有校准也不要整条轨消失
                        if (uri == null) config else config.buildUpon().setUri(uri).build()
                    }
                }
                Playback.withSubtitles(item, shifted)
            }.getOrNull()
        } ?: run {
            if (nag) noteSubtitle(context.getString(R.string.subtitle_offset_failed))
            return
        }

        // 播放器回调必须在主线程，scope 来自 rememberCoroutineScope()，这里已经是 Main
        val ok = runCatching {
            // 先立窗口再换：replaceMediaItem 会让 ExoPlayer 发一次 transition，
            // 那个回调不能按换集处理，否则「重建→transition→再重建」会停不下来
            selfReplaceUntilMs = SystemClock.elapsedRealtime() + SelfReplaceWindowMs
            player.replaceMediaItem(index, rebuilt)
            // replaceMediaItem 会把该条重新 prepare，进度与播放状态手工接回去
            player.seekTo(index, position)
            if (wasPlaying) player.play()
        }.isSuccess
        if (ok) {
            shiftedIndex = index
            shiftedOffset = offset
            if (nag && !selectedTextIsSidecar()) {
                noteSubtitle(context.getString(R.string.subtitle_offset_embedded))
            }
        } else {
            shiftedIndex = -1
        }
    }

    /**
     * 当前选中的文字轨是不是外挂字幕档。
     * 判据是外挂字幕的 Format.label 就是档案名（buildMediaItem 里设进去的），
     * 内嵌轨一般只有语言码，对不上就当作内嵌——够用来给一句诚实的提示。
     */
    private fun selectedTextIsSidecar(): Boolean {
        val group = runCatching {
            player.currentTracks.groups.firstOrNull {
                it.type == C.TRACK_TYPE_TEXT && (0 until it.length).any { i -> it.isTrackSelected(i) }
            }
        }.getOrNull() ?: return false
        val labels = runCatching {
            player.currentMediaItem?.localConfiguration?.subtitleConfigurations
                ?.mapNotNull { it.label?.lowercase() }?.toHashSet()
        }.getOrNull().orEmpty()
        return (0 until group.length).any { i ->
            val format = group.getTrackFormat(i)
            Playback.isShiftable(format.sampleMimeType) &&
                format.label?.lowercase()?.let { it in labels } == true
        }
    }

    private fun noteSubtitle(text: String) {
        subtitleNote = text
        subtitleNoteJob?.cancel()
        subtitleNoteJob = scope.launch {
            delay(SUBTITLE_NOTE_MS)
            subtitleNote = null
        }
    }

    fun currentMediaId(): Long = trackedId

    private fun refreshDuration() {
        val duration = player.duration
        durationMs = if (duration == C.TIME_UNSET || duration < 0) 0L else duration
    }

    private fun persistPosition() {
        val id = trackedId
        if (!storesProgress || id <= 0L || endedOnCurrent) return
        val position = trackedPosition
        scope.launch { Prefs.savePosition(context, id, position) }
    }

    /**
     * 关闭连播时拦住自动跳转：退回刚播完那一集的结尾并暂停，
     * 让它看起来就是「播完了停住」，用户还能用下一个按钮手动继续。
     */
    private fun stopAtCurrentEnd() {
        val timeline = player.currentTimeline
        val index = player.currentMediaItemIndex
        val finishedId = trackedId
        var endMs = C.TIME_UNSET
        if (index > 0 && index < timeline.windowCount) {
            endMs = timeline.getWindow(index - 1, Timeline.Window()).durationMs
        }
        endedOnCurrent = true
        rewindingInternally = true
        if (index > 0) {
            player.seekTo(index - 1, if (endMs > 0L) endMs - 1 else C.TIME_UNSET)
        }
        player.pause()
        rewindingInternally = false
        if (endMs > 0L) {
            durationMs = endMs
            positionMs = endMs
            trackedPosition = endMs
        } else {
            refreshDuration()
        }
        // 无痕模式下连「看完清记录」都不做：那同样是对历史的一次写入
        if (finishedId > 0L && !incognito) scope.launch { Prefs.clearPosition(context, finishedId) }
        Toast.makeText(context, R.string.auto_next_stopped, Toast.LENGTH_SHORT).show()
        showControls()
    }

    private fun clearRememberedPosition() {
        val id = trackedId
        if (id <= 0L || incognito) return
        scope.launch { Prefs.clearPosition(context, id) }
    }

    companion object {
        const val HIDE_DELAY_MS = 3_600L
        const val DOUBLE_TAP_MS = 700L
        val SPEED_OPTIONS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)

        /** 长按临时倍速。定死 2.0f：用户要的是「跳过这段」，不是「翻倍」。 */
        const val BOOST_SPEED = 2f

        /** 捏合放大的上限与「已经放大」的判定阈值，避免 1.0000001 也触发平移。 */
        const val MaxZoom = 4f
        const val ZoomEpsilon = 1.01f

        /** 锁定态下解锁按钮停留时间。 */
        const val LOCK_HINT_MS = 3_000L

        /** 连按偏移时合并重建的静默期；切集后等播放器稳定再落偏移。 */
        const val SUBTITLE_SHIFT_DEBOUNCE_MS = 500L
        const val SUBTITLE_SHIFT_SETTLE_MS = 700L
        const val SUBTITLE_NOTE_MS = 3_000L
        const val MaxSubtitleOffsetMs = 600_000

        /** 认「自己 replaceMediaItem 引发的 transition」的时间窗。 */
        const val SelfReplaceWindowMs = 2_000L
    }
}

package com.lumen.player.ui.cast

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumen.player.R
import com.lumen.player.data.Prefs
import com.lumen.player.data.VideoItem
import com.yinnho.upnpcast.CastOptions
import com.yinnho.upnpcast.DLNACast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlinx.coroutines.runBlocking
import java.lang.ref.WeakReference

/**
 * DLNA / UPnP 投屏状态机。
 *
 * search() 发现局域网里的 renderer → cast() 把当前文件的直链推给设备 → 手机变成遥控器，
 * 轮询远端进度与播放状态。本地文件走本 App 自己的 [CastStream]（带 Range 的小 HTTP 服务）
 * 而不是库内置那个，原因是库挑本机 IP 时不看网段，VPN / 热点 / 多网卡下经常给出电视回不去的地址；
 * 起服务失败时会自动退回库内置的 castLocalFile。
 * 库自带的作用域不能挂在播放页上：退出播放页也要把电视端停下来，所以这里用自己的 IO 作用域，
 * 收尾的停止动作用一条短生命线程跑完，不受组合销毁影响。
 * 库的异常类型在 internal 包里外部拿不到；更要紧的是 play/pause/seek/setVolume 只靠返回值
 * 报成败（false = 没落地，几乎不抛），所以控制类调用一律走 control() 收 Boolean。
 */
class CastManager(private val context: Context) {

    enum class Phase { Idle, Searching, Connecting, Casting, Failed }

    var phase by mutableStateOf(Phase.Idle)
        private set
    var devices by mutableStateOf<List<DLNACast.Device>>(emptyList())
        private set
    var deviceName by mutableStateOf("")
        private set

    /** 通知栏要显示的片名，投屏那一刻定下来。 */
    var castTitle by mutableStateOf("")
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var remotePlaying by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var volume by mutableIntStateOf(-1)
        private set

    /** 上一次真的投成功的设备。UDN 稳定，异常断连之后的「一键重连」就靠它。 */
    var lastDevice by mutableStateOf<DLNACast.Device?>(null)
        private set

    /** 这一次连接是不是由重连发起的，遥控器据此把文案写成「正在重连…」而不是「正在连接…」。 */
    var reconnecting by mutableStateOf(false)
        private set

    /**
     * 遥控跳转步长。放在状态机而不是面板里，是因为播放页可能要按设置覆盖它；
     * 面板只读，不再自己写死一个秒数。
     */
    var seekStepMs by mutableLongStateOf(SEEK_STEP_MS)

    /**
     * 最近一条没落地的控制指令。库里的 control 一律用返回值表示成败、几乎不抛异常
     * （见 DLNACast.control → CoreManager.controlMedia：currentDevice 为空直接回 false，
     * SOAP 出错由它自己吃掉，只在 Logcat 留一行），所以 runCatching 收住结果是不够的，
     * 必须把 Boolean 读出来，否则用户只会觉得"点了没反应"。
     */
    var controlNote by mutableStateOf<String?>(null)
        private set

    /** 投屏中（含正在连接）：本机要暂停，顶栏要显示状态。 */
    val active: Boolean get() = phase == Phase.Casting || phase == Phase.Connecting

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var searchJob: Job? = null
    private var pollJob: Job? = null
    private var castJob: Job? = null
    private var noteJob: Job? = null
    private var scrubJob: Job? = null
    private var initialised = false

    /** 上一次投放的片子，重连要原样重来，所以连视频一起记。 */
    private var lastVideo: VideoItem? = null

    /** 失联那一刻远端播到哪儿。重连用它续播，重连成功之前不参与显示。 */
    private var lastPositionMs = 0L

    /**
     * 遥控器进度条被按住不放时为真：轮询 2 秒一次，照样回写就会把手指底下的数字抽走。
     * 拖动期间冻住 positionMs，预览值由面板拿着，松手只发一次 seek。
     */
    @Volatile
    private var scrubbing = false

    /**
     * 一条指令成功下发之后短暂压制轮询回写。库的轮询是 2 秒一次，
     * 不压制的话刚按下的暂停会被上一拍的状态回声翻回去，看起来像"按钮失灵"。
     */
    @Volatile
    private var echoUntil = 0L

    /**
     * 引擎会抢 Wi-Fi 组播锁，所以等到真的开投屏才建，
     * 不投屏的播放页不该为它白占一份锁。
     */
    private fun ensureEngine() {
        if (initialised) return
        initialised = true
        runCatching { DLNACast.init(context) }
    }

    /** 扫描局域网，电视类设备排前面。 */
    fun search() {
        if (active || searchJob?.isActive == true) return
        ensureEngine()
        searchJob = io.launch {
            phase = Phase.Searching
            message = null
            val found = runCatching { DLNACast.search(SEARCH_MS) }
            if (phase != Phase.Searching) return@launch
            found.onSuccess { list ->
                devices = list.sortedWith(
                    compareByDescending<DLNACast.Device> { it.isTV }.thenBy { it.name }
                )
                phase = Phase.Idle
                if (devices.isEmpty()) message = context.getString(R.string.cast_empty)
            }.onFailure { error ->
                phase = Phase.Failed
                message = error.localizedMessage ?: context.getString(R.string.cast_failed_short)
            }
        }
    }

    /**
     * [resumeAtMs] 只给重连用：新一次投放真的开播之后补一次 seek 续上上次的位置。
     * 成败判定与投放链路一律不动。
     */
    fun cast(device: DLNACast.Device, video: VideoItem, resumeAtMs: Long = 0L) {
        if (active) return
        // 投屏源两种：本地文件、http(s) 网络地址；SAF 加密流两边都不满足，只能提示
        val local = video.dataPath?.takeIf { it.isNotBlank() }
        val stream = video.uri.toString()
            .takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (local == null && stream == null) {
            phase = Phase.Failed
            message = context.getString(R.string.cast_no_local_path)
            return
        }
        phase = Phase.Connecting
        reconnecting = false
        deviceName = device.name.ifBlank { device.address }
        castTitle = video.displayName
        message = null
        castJob = io.launch {
            // 连上之前不动本机播放器，失败时不至于两边都没声
            val reason = runCatching {
                if (local != null) pushLocalFile(device, video, local) else pushUrl(device, checkNotNull(stream))
            }.fold(
                onSuccess = { it },
                onFailure = { it.localizedMessage ?: context.getString(R.string.cast_failed_short) }
            )
            // 建连这几秒里用户可能已经断开或退出了播放页：状态不能被他方改回去，
            // 但设备真开始放了就得由这里补一刀停掉，否则手机没了、电视还在响。
            if (phase != Phase.Connecting) {
                if (reason == null) runCatching { DLNACast.stop() }
                return@launch
            }
            if (reason == null) {
                phase = Phase.Casting
                positionMs = 0L
                durationMs = video.durationMs
                lastDevice = device
                lastVideo = video
                CastManager.attach(this@CastManager)
                CastService.refresh(context)
                startPolling()
                // 续播夹在时长以内：位置是上一次会话的，早就放完或片子换了都不如从头放
                if (resumeAtMs > MIN_RESUME_MS && (video.durationMs <= 0L || resumeAtMs < video.durationMs)) {
                    seekTo(resumeAtMs)
                }
                // 常用设备只在这一次真的投成了才入库存着，点过没连上的不该混进置顶区
                runCatching {
                    Prefs.pushRecentDevice(context, device.id, device.name.ifBlank { device.address })
                }
            } else {
                phase = Phase.Failed
                deviceName = ""
                CastStream.stop()
                message = reason
            }
        }
    }

    /**
     * 本地文件：手机自己起 HTTP 服务，URL 带真实文件名，DIDL 由 [Didl] 拼。
     * 返回 null 表示成功，否则是给用户看的失败原因。
     * 库那几个接口只用返回值报成败，所以这里必须把 Boolean 读出来。
     */
    private suspend fun pushLocalFile(device: DLNACast.Device, video: VideoItem, path: String): String? {
        val file = File(path)
        if (!file.isFile) {
            return context.getString(R.string.cast_file_missing, video.displayName)
        }
        val host = Lan.ipv4(context)
        if (host == null || !CastStream.ensureStarted()) {
            // 挑不到私有网段的地址、或者监听套接字起不来，退回库内置的流服务：
            // 它自己那套 IP 选择不一定准，但比直接投不上强
            return runCatching {
                DLNACast.castLocalFile(path, device, video.displayName)
                null
            }.getOrElse { it.localizedMessage ?: context.getString(R.string.cast_failed_short) }
        }
        val url = CastStream.urlFor(host, file)
            ?: return context.getString(R.string.cast_failed_short)
        val mime = CastStream.mimeType(file.name)
        val subtitle = subtitleFor(file)?.let { CastStream.urlFor(host, it) }
        if (DLNACast.castToDevice(
                device, url, video.displayName,
                CastOptions(metadata = Didl.video(video.displayName, url, mime, file.length(), video.durationMs, subtitle))
            )
        ) return null
        // 带字幕就被拒：退回纯视频再投一次。字幕只是可选增强，不该拖垮整条投屏。
        if (subtitle == null) return context.getString(R.string.cast_rejected)
        val plain = Didl.video(video.displayName, url, mime, file.length(), video.durationMs)
        return if (DLNACast.castToDevice(device, url, video.displayName, CastOptions(metadata = plain))) {
            null
        } else {
            context.getString(R.string.cast_rejected)
        }
    }

    /** 网络地址：直接把 URL 交给设备，手机不参与传输。这里以前把返回值丢了。 */
    private suspend fun pushUrl(device: DLNACast.Device, url: String): String? =
        if (DLNACast.castToDevice(device, url, castTitle, CastOptions())) null
        else context.getString(R.string.cast_rejected)

    /**
     * 同名兄弟字幕（srt / vtt / ass）。只作为可选增强：
     * 找不到、或者设备因为多出来的字幕字段拒绝，都退回纯视频，不影响主画面。
     */
    private fun subtitleFor(video: File): File? {
        val parent = video.parentFile ?: return null
        val stem = video.name.substringBeforeLast('.')
        SUBTITLE_EXTENSIONS.forEach { extension ->
            val exact = File(parent, "$stem.$extension")
            if (exact.isFile) return exact
        }
        return runCatching {
            parent.listFiles()?.firstOrNull { entry ->
                entry.isFile && entry.name.substringBeforeLast('.').startsWith(stem) &&
                    entry.extension.lowercase() in SUBTITLE_EXTENSIONS
            }
        }.getOrNull()
    }

    fun togglePlay() {
        if (phase != Phase.Casting) return
        val target = !remotePlaying
        remotePlaying = target
        val which = if (target) R.string.cast_cmd_play else R.string.cast_cmd_pause
        control(which, { if (target) DLNACast.play() else DLNACast.pause() }) {
            remotePlaying = !target
        }
    }

    /** 远端停止：保留连接，进度归零，还能再点播放。 */
    fun stopRemote() {
        if (phase != Phase.Casting) return
        val wasPlaying = remotePlaying
        val wasPos = positionMs
        remotePlaying = false
        positionMs = 0L
        control(R.string.cast_cmd_stop, {
            val ok = DLNACast.stop()
            // 进度缓存要跟着清，否则下一次轮询会把停止前的位置又读回来
            if (ok) DLNACast.clearProgressCache()
            ok
        }) {
            remotePlaying = wasPlaying
            positionMs = wasPos
        }
    }

    /** 断开投屏，交还给本机播放。 */
    fun disconnect() {
        if (!active) return
        pollJob?.cancel()
        pollJob = null
        noteJob?.cancel()
        stopOnThread()
        phase = Phase.Idle
        message = null
        resetRemote()
        CastManager.detach(this)
        CastService.stop(context)
    }

    fun seekTo(ms: Long) {
        if (phase != Phase.Casting) return
        // durationMs 未知（设备没报 TrackDuration）时以前是直接 return 的，
        // 于是 ±30 秒按钮按下去一点动静都没有，也不说为什么。这里改成能夹就夹、
        // 夹不了就把非负目标发出去，由接收端自己截断。
        val from = positionMs
        val target = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        positionMs = target
        control(R.string.cast_cmd_seek, { DLNACast.seek(target) }) { positionMs = from }
    }

    fun seekBy(deltaMs: Long) = seekTo(positionMs + deltaMs)

    /**
     * 开始拖动进度条：冻住轮询对 positionMs 的回写。预览值由面板自己拿着，
     * 这里只负责让 2 秒一次的实问别再改它。
     */
    fun beginScrub() {
        if (phase != Phase.Casting) return
        scrubJob?.cancel()
        scrubJob = null
        scrubbing = true
    }

    /**
     * 结束拖动：[ms] 非空就按拖到的位置发且只发一次 seek，之后再多冻一个 echo 周期，
     * 否则电视还没跳过去、上一拍的位置就把进度条抽回原处。
     * 传 null 表示手势被取消，只解冻，不去碰电视。
     */
    fun endScrub(ms: Long?) {
        if (ms == null || phase != Phase.Casting) {
            scrubJob?.cancel()
            scrubJob = null
            scrubbing = false
            return
        }
        seekTo(ms)
        scrubJob?.cancel()
        scrubJob = io.launch {
            delay(ECHO_HOLD_MS)
            scrubbing = false
        }
    }

    /**
     * 音量加减。库只有绝对值接口，音量还不知道（-1）的时候步进无从算起：
     * 先逼引擎重问一次，问到就照着步进；问不到就当成这条指令没落地，
     * 走既有的 controlNote 说清楚，绝不拿一个猜出来的数字去改电视音量。
     */
    fun stepVolume(delta: Int) {
        if (phase != Phase.Casting) return
        val known = volume
        if (known >= 0) {
            changeVolume(known + delta)
            return
        }
        io.launch {
            runCatching { DLNACast.refreshVolumeCache() }
            val live = runCatching { DLNACast.getVolume() }.getOrNull()?.first ?: -1
            if (live >= 0 && phase == Phase.Casting) {
                volume = live
                changeVolume(live + delta)
            } else {
                reject(R.string.cast_cmd_volume)
            }
        }
    }

    /** 用上一次投成功的设备和片子原样重来。返回是否真的发起了重连。 */
    fun retryLast(): Boolean = recast(lastDevice)

    /**
     * 重连。优先取本轮搜索结果里同一个 UDN 的那条：电视重连过 Wi-Fi 之后 IP 常常变了，
     * 快照里那个 address 已经回不去；搜不到就仍用快照试一次，比直接判死强。
     */
    fun reconnect(): Boolean {
        val remembered = lastDevice ?: return false
        return recast(devices.firstOrNull { it.id == remembered.id } ?: remembered)
    }

    private fun recast(device: DLNACast.Device?): Boolean {
        val video = lastVideo ?: return false
        // Connecting / Casting 中再点重连没有意义，投放也还没结束；交给面板去提示
        if (device == null || active || castJob?.isActive == true) return false
        // 收尾照 disconnect 走：停轮询、清远端状态、交还全局引用与前台服务。
        // 唯独不补那条 DLNACast.stop()——失联的机器本来就收不到，
        // 而它要是赶在新一次投放之后才到，反而会把刚开播的电视停掉。
        pollJob?.cancel()
        pollJob = null
        noteJob?.cancel()
        phase = Phase.Idle
        message = null
        resetRemote()
        CastManager.detach(this)
        CastService.stop(context)
        // 位置以失联那一刻为准，是否真的拿来续播由 cast() 统一按时长夹
        cast(device, video, lastPositionMs)
        reconnecting = true
        return true
    }

    /** 改名是为了避开 volume 属性的 setter（JVM 签名会撞车）。 */
    fun changeVolume(percent: Int) {
        if (phase != Phase.Casting) return
        val from = volume
        val target = percent.coerceIn(0, 100)
        volume = target
        control(R.string.cast_cmd_volume, { DLNACast.setVolume(target) }) { volume = from }
    }

    /**
     * 统一一条控制指令的去向：成功就短暂压制轮询回写，失败就回滚乐观状态并说明原因。
     * block 返回 false 与抛异常按同一种失败处理——库这两条路都表示"设备没落实"。
     */
    private fun control(@StringRes which: Int, block: suspend () -> Boolean, revert: () -> Unit) {
        io.launch {
            val ok = runCatching { block() }.getOrDefault(false)
            if (ok) {
                echoUntil = System.currentTimeMillis() + ECHO_HOLD_MS
                controlNote = null
            } else {
                // 回滚用的是按下那一刻的快照，用户中途又点过也只是回到他上一次的结果
                revert()
                reject(which)
            }
        }
    }

    /** 一条指令确认没落地：说清楚是哪条，并在 NOTE_MS 之后自己收掉提示。 */
    private fun reject(@StringRes which: Int) {
        controlNote = context.getString(R.string.cast_cmd_failed, context.getString(which))
        noteJob?.cancel()
        noteJob = io.launch {
            delay(NOTE_MS)
            if (controlNote != null) controlNote = null
        }
    }

    /** 播放页销毁时调用：让电视停下来，再释放全局引擎。 */
    fun release() {
        CastManager.detach(this)
        CastService.stop(context)
        // 本机流服务是这个页面的投屏在用的，页面没了就没必要继续监听
        CastStream.stop()
        pollJob?.cancel()
        searchJob?.cancel()
        noteJob?.cancel()
        // 建连中的投放会自己补一次 stop，这里等它出结果再 cleanup，别把收尾压成空转
        val pending = castJob?.takeIf { it.isActive }
        val stopping = active || pending != null
        phase = Phase.Idle
        deviceName = ""
        if (stopping) {
            io.launch {
                pending?.join()
                runCatching { DLNACast.stop() }
                runCatching { DLNACast.cleanup() }
            }
        } else if (initialised) {
            // 只搜过没投成，也要把组播锁还回去
            runCatching { DLNACast.cleanup() }
        }
        io.launch {
            delay(if (pending != null) CONNECT_GRACE_MS else TEARDOWN_MS)
            io.cancel()
        }
    }

    private fun stopOnThread() {
        Thread {
            runCatching { runBlocking { DLNACast.stop() } }
            runCatching { DLNACast.clearProgressCache() }
        }.apply { isDaemon = true }.start()
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = io.launch {
            var misses = 0
            while (isActive && phase == Phase.Casting) {
                val progress = runCatching { DLNACast.getProgressRealtime() }
                val state = runCatching { DLNACast.getPlaybackState() }
                // 两边都问不到，多半是设备关机或掉线了；连误三次就交还手机，别把界面锁在遥控器上
                if (progress.isFailure && state.isFailure) {
                    if (++misses >= MAX_MISSES) {
                        dropRemote(context.getString(R.string.cast_lost))
                        return@launch
                    }
                } else {
                    misses = 0
                }
                progress.getOrNull()?.let { (current, total) ->
                    // 手指还按在进度条上就别回写，不然预览值每两秒被抽走一次
                    if (current >= 0L && !scrubbing) positionMs = current
                    if (total > 0L) durationMs = total
                }
                // 刚下发过成功的指令时，让本地状态先站住这几拍，
                // 否则按下去的暂停会被上一拍的回声翻回去。
                val echoing = System.currentTimeMillis() < echoUntil
                state.getOrNull()?.let { stateValue ->
                    if (!echoing) {
                        val playing = stateValue == DLNACast.PlaybackState.PLAYING
                        if (playing != remotePlaying) {
                            remotePlaying = playing
                            // 通知栏那个 暂停/继续 按钮要跟得上，但只在真的变了时刷，别每两秒刷一次
                            CastService.refresh(context)
                        }
                    }
                }
                // 音量必须实问。getState().volume 读的是库里的缓存，只有 getVolume /
                // refreshVolumeCache 会刷新，我们从不刷，于是它恒为初始值 ——
                // 遥控器上的音量条要么不出现，要么每两秒被抹掉，看着就是"控不了"。
                val live = runCatching { DLNACast.getVolume() }.getOrNull()
                val liveVolume = live?.first ?: -1
                if (liveVolume >= 0 && !echoing) volume = liveVolume
                delay(POLL_MS)
            }
        }
    }

    /** 远端失联：回到设备列表并说明原因，本机控件交还给用户。 */
    private fun dropRemote(reason: String) {
        // 记下失联这一刻播到哪儿了，一键重连好续上；resetRemote 之后就读不到了
        lastPositionMs = positionMs
        phase = Phase.Failed
        message = reason
        resetRemote()
        CastManager.detach(this)
        CastService.stop(context)
    }

    private fun resetRemote() {
        scrubJob?.cancel()
        scrubJob = null
        scrubbing = false
        reconnecting = false
        controlNote = null
        echoUntil = 0L
        deviceName = ""
        remotePlaying = false
        positionMs = 0L
        durationMs = 0L
        volume = -1
    }

    companion object {
        /**
         * 当前正在投屏的会话。前台服务和通知按钮拿不到组合作用域里的实例，只能从这里找；
         * 一台手机同时只会有一个投屏，所以一个引用就够。
         * 用弱引用：播放页被销毁却没走到 release()（进程被系统回收之类的边缘情况）时，
         * 不至于让一份 Activity Context 被静态字段挂住。
         */
        @Volatile
        private var held: WeakReference<CastManager>? = null

        val current: CastManager? get() = held?.get()

        internal fun attach(session: CastManager) {
            held = WeakReference(session)
        }

        internal fun detach(session: CastManager) {
            if (held?.get() === session) held = null
        }

        private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")

        const val SEARCH_MS = 6_000L
        const val POLL_MS = 2_000L
        const val TEARDOWN_MS = 3_000L

        /** 一条指令成功之后压制轮询回声的时长，覆盖一次 2 秒轮询的间隔。 */
        const val ECHO_HOLD_MS = 2_200L

        /** 控制失败提示在面板上停留多久。 */
        const val NOTE_MS = 5_000L

        /** 遥控跳转的默认步长，面板读 [CastManager.seekStepMs]，别自己写死。 */
        const val SEEK_STEP_MS = 30_000L

        /** 短于这个位置不值得专门续播，从头放反而更准。 */
        const val MIN_RESUME_MS = 5_000L

        /** 遥控音量单步，落在 5~10% 之间，按一次就能听出来。 */
        const val VOLUME_STEP = 10

        /** 退出播放页时建连还没回来，多留几秒等它，免得电视比手机活得久。 */
        const val CONNECT_GRACE_MS = 15_000L
        const val MAX_MISSES = 3
    }
}

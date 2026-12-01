package com.lumen.player.player

import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import org.videolan.libvlc.LibVLC
import java.io.File

/**
 * 进程级 libVLC 单例。
 *
 * 之前的实现每个 [CompatPlayer] 都在构造函数里 `new LibVLC(...)`：页面来回切几次后，
 * 旧实例还占着 native 侧的解码 / 音频资源，`libvlc_new` 就开始返回 NULL，
 * 构造函数抛 IllegalStateException；而创建点又落在 Compose 组合 / 动画帧里，
 * 异常直接穿到 Choreographer，表现为「点开文件瞬间闪退」。
 *
 * 这里只创建一次，所有播放器共用；页面退出只释放各自的 MediaPlayer，不碰它。
 * 创建失败返回 null，由调用方转成可见错误，不让异常冒到主线程。
 *
 * 顺带当兼容模式的飞行记录（见 [dump]）：VLC 自己那两条日志路在这套库里都不通，
 * 出问题时的现场只能靠 App 侧攒，失败那一刻整段倒进 logcat。
 */
object VlcEngine {

    private const val Tag = "VlcEngine"

    /** 流水最多留这么多条，够覆盖「进播放页 → 切集 → 退出」的完整来回。 */
    private const val MaxEvents = 64

    /** 同时活着的 MediaPlayer 超过这个数，基本就是有人没释放干净。 */
    private const val MaxLivePlayers = 2

    private val lock = Any()
    private var instance: LibVLC? = null
    private var playersAlive = 0
    private val events = ArrayDeque<String>()

    /**
     * 取全局实例；首次调用才会创建，失败时下次仍可重试。
     *
     * 失败一定带现场：`libvlc_new` 在 3.7.8 里是抛 IllegalStateException 出来的，
     * 光看那一句栈没法定位是资源不够、fd 爆了还是上一轮的播放器还没放掉。
     */
    fun get(context: Context): LibVLC? = synchronized(lock) {
        instance?.takeIf { !it.isReleased }?.let { return it }
        val result = runCatching { LibVLC(context.applicationContext, options()) }
        val created = result.getOrNull()
        if (created == null) {
            note("libvlc_new failed: ${result.exceptionOrNull()?.javaClass?.simpleName}")
            Log.e(Tag, "libvlc_new failed\n${dumpLocked()}", result.exceptionOrNull())
            instance = null
            return null
        }
        instance = created
        note("LibVLC created")
        Log.i(Tag, "LibVLC created\n${dumpLocked()}")
        created
    }

    /** [CompatPlayer] 建好一个 MediaPlayer 时报到这里，用于计数。 */
    fun onPlayerCreated() = synchronized(lock) {
        playersAlive++
        note("MediaPlayer + (alive=$playersAlive)")
        if (playersAlive > MaxLivePlayers) {
            Log.w(Tag, "$playersAlive MediaPlayers alive at once\n${dumpLocked()}")
        }
    }

    /** 与 [onPlayerCreated] 成对；只有真的建过播放器的调用方才该报。 */
    fun onPlayerReleased() = synchronized(lock) {
        playersAlive = (playersAlive - 1).coerceAtLeast(0)
        note("MediaPlayer - (alive=$playersAlive)")
    }

    /** 记一行生命周期流水，任意线程可调。 */
    fun note(detail: String) = synchronized(lock) { noteLocked(detail) }

    /** 当前状态快照 + 流水，交给日志或上层报错用。 */
    fun dump(): String = synchronized(lock) { dumpLocked() }

    /* ---------------------------------------------------------------- 内部 */

    /** 调用方必须已持有 [lock]。 */
    private fun noteLocked(detail: String) {
        if (events.size >= MaxEvents) events.removeFirst()
        events.addLast("t=%06.1fs %s".format(SystemClock.elapsedRealtime() / 1000.0, detail))
    }

    /** 调用方必须已持有 [lock]。 */
    private fun dumpLocked(): String = buildString {
        val engine = instance
        append("engine=")
        append(
            when {
                engine == null -> "none"
                engine.isReleased -> "released"
                else -> "alive"
            }
        )
        append(" players=").append(playersAlive)
        // VLC 版本要等 native 库加载完才读得到，读不到就记个 ? ，别为诊断再抛一次
        append(" vlc=").append(runCatching { LibVLC.version() }.getOrNull() ?: "?")
        append(" abi=").append(Build.SUPPORTED_ABIS.firstOrNull() ?: "?")
        append(" fd=").append(countEntries("/proc/self/fd"))
        append(" thread=").append(countEntries("/proc/self/task"))
        append(" nativeHeap=").append(Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)).append("MiB")
        append('\n')
        events.forEach { append("  ").append(it).append('\n') }
    }.trimEnd()

    private fun countEntries(path: String): Int =
        runCatching { File(path).listFiles()?.size ?: -1 }.getOrDefault(-1)

    /** 兼容模式的起播参数，进程内一份。 */
    private fun options(): ArrayList<String> = arrayListOf(
        "--quiet",
        // 字幕由 App 自己按同名优先级嗅探；fd 播放时 libVLC 扫不到同目录，关掉免得出现两份
        "--sub-autodetect-file=0",
        "--no-video-title-show",
        "--network-caching=1500",
        "--file-caching=300"
    )
}

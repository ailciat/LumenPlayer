package com.lumen.player.player

import android.content.Context
import android.util.Log
import org.videolan.libvlc.LibVLC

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
 */
object VlcEngine {

    private const val Tag = "VlcEngine"

    private val lock = Any()
    private var instance: LibVLC? = null

    /** 取全局实例；首次调用才会创建，失败时下次仍可重试。 */
    fun get(context: Context): LibVLC? = synchronized(lock) {
        instance?.let { return it }
        val created = runCatching {
            LibVLC(context.applicationContext, options())
        }.onFailure {
            Log.e(Tag, "libvlc_new failed", it)
        }.getOrNull()
        if (created == null) {
            Log.e(Tag, "can't create LibVLC instance")
            return null
        }
        Log.i(Tag, "LibVLC created")
        instance = created
        created
    }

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

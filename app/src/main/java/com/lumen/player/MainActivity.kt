package com.lumen.player

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumen.player.data.MediaLibrary
import com.lumen.player.data.Prefs
import com.lumen.player.data.Settings
import com.lumen.player.data.VideoItem
import com.lumen.player.player.PlayQueue
import com.lumen.player.ui.LumenRoot
import com.lumen.player.ui.theme.LumenTheme
import kotlinx.coroutines.flow.MutableStateFlow
import android.app.PictureInPictureParams
import android.util.Rational
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    /** 桌面长按快捷方式要去的地方。 */
    enum class ShortcutTarget { Resume, Library }

    /** 是否处于画中画，播放页据此隐藏控制条。 */
    val inPictureInPicture = MutableStateFlow(false)

    /** 来自其它 App 的打开请求。 */
    private val incoming = MutableStateFlow<VideoItem?>(null)

    /** 来自桌面快捷方式的请求，Navigation 消费后清回 null。 */
    val shortcutTarget = MutableStateFlow<ShortcutTarget?>(null)

    /**
     * 已经认过的快捷方式 Intent。singleTask 下每次点快捷方式都送来一个新 Intent 实例，
     * 而同一次启动里 onCreate → onResume 拿到的是同一个实例，靠引用比较挡掉第二次触发 ——
     * 否则从播放页返回、切回前台都会把「继续观看」再跑一遍。
     */
    private var appliedShortcut: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        intent?.let { incoming.value = it.toVideoItem(this) }
        applyShortcut(intent)

        setContent {
            val settings by Prefs.settings(this).collectAsStateWithLifecycle(initialValue = Settings())
            LumenTheme(settings = settings) {
                LumenRoot(
                    activity = this,
                    incoming = incoming,
                    shortcutTarget = shortcutTarget,
                    inPictureInPicture = inPictureInPicture,
                    onConsumeIncoming = { incoming.value = null },
                    onConsumeShortcut = { shortcutTarget.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.toVideoItem(this)?.let { incoming.value = it }
        applyShortcut(intent)
    }

    override fun onResume() {
        super.onResume()
        // 部分启动器不会走 onNewIntent 而是复用已有实例的 intent；冷启动这里与 onCreate 同实例，会被挡掉
        applyShortcut(intent)
    }

    private fun applyShortcut(intent: Intent?) {
        val target = intent?.toShortcutTarget() ?: return
        if (appliedShortcut === intent) return
        appliedShortcut = intent
        shortcutTarget.value = target
    }

    override fun onStop() {
        super.onStop()
        // 小窗还在显示时不能停：此时 Activity 也是 stopped 状态，只有系统实时标志可信
        if (isInPictureInPictureMode) return
        // 关闭小窗通常不会再派发改模式回调，缓存值需要在这里纠正回来
        inPictureInPicture.value = false
        (application as LumenApp).player.pause()
        if (isFinishing || isDestroyed) stopPlayback()
    }

    override fun onDestroy() {
        if (!isInPictureInPictureMode) {
            inPictureInPicture.value = false
            stopPlayback()
        }
        super.onDestroy()
    }

    /**
     * 彻底结束本次播放：暂停、清空队列。
     * 进度保存由播放页的 dispose 负责，这里只保证不会留在后台继续出声。
     */
    private fun stopPlayback() {
        val player = (application as LumenApp).player
        player.pause()
        player.clearMediaItems()
        PlayQueue.clear()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPictureInPicture.value = isInPictureInPictureMode
        // 从小窗回到全屏时保持播放；小窗被直接关闭时 Activity 会接着走 onStop/onDestroy
        if (!isInPictureInPictureMode && (isFinishing || isDestroyed)) stopPlayback()
    }

    /**
     * 进入画中画。[sourceRect] 是播放画面在窗口坐标系里的矩形，
     * 给了它系统才会用「从那块位置飞过去」的动画接管，否则只是整屏缩小。
     */
    fun enterPictureInPicture(aspectRatio: Float?, sourceRect: android.graphics.Rect? = null) {
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val builder = PictureInPictureParams.Builder()
        if (aspectRatio != null && aspectRatio.isFinite() && aspectRatio > 0.1f) {
            // Rational 只接受整数，这里用固定分母还原比例，再约分，避免超出系统允许的范围。
            val numerator = (aspectRatio * 1000f).roundToInt().coerceIn(1, 120_000)
            val divisor = gcd(numerator, 1000)
            runCatching { builder.setAspectRatio(Rational(numerator / divisor, 1000 / divisor)) }
        }
        // 矩形必须是窗口内坐标且非空，否则 setSourceRectHint 会直接抛 IllegalArgumentException，
        // 小窗反而进不去，所以这里只接受看起来合理的值
        if (sourceRect != null && sourceRect.width() > 0 && sourceRect.height() > 0) {
            runCatching { builder.setSourceRectHint(sourceRect) }
        }
        runCatching { enterPictureInPictureMode(builder.build()) }
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a.coerceAtLeast(1) else gcd(b, a % b)

    fun restoreOrientation(autoLandscape: Boolean) {
        requestedOrientation = if (autoLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    companion object {

        /** 桌面快捷方式的动作，必须与 res/xml/shortcuts.xml 里的 android:action 一致。 */
        const val ACTION_RESUME = "com.lumen.player.action.RESUME"
        const val ACTION_LIBRARY = "com.lumen.player.action.LIBRARY"

        /** 快捷方式 Intent → 导航目标；其它 Intent（LAUNCHER / ACTION_VIEW）返回 null。 */
        fun Intent.toShortcutTarget(): ShortcutTarget? = when (action) {
            ACTION_RESUME -> ShortcutTarget.Resume
            ACTION_LIBRARY -> ShortcutTarget.Library
            else -> null
        }

        /** 解析 ACTION_VIEW 之类的外部 Intent。 */
        fun Intent.toVideoItem(context: Context): VideoItem? {
            if (action != Intent.ACTION_VIEW) return null
            val uri: Uri = data
                ?: clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                ?: return null
            return MediaLibrary.remoteItem(context, uri, context.displayNameOf(uri))
        }

        private fun Context.displayNameOf(uri: Uri): String {
            if (uri.scheme == "content") {
                runCatching {
                    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (index >= 0) return cursor.getString(index) ?: uri.toString()
                            }
                        }
                }
            }
            return uri.lastPathSegment?.substringAfterLast('/') ?: uri.toString()
        }
    }
}

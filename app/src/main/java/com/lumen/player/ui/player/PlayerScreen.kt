package com.lumen.player.ui.player

import android.Manifest
import android.content.pm.ActivityInfo
import android.os.Build
import android.content.res.Configuration
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.lumen.player.LumenApp
import com.lumen.player.MainActivity
import com.lumen.player.R
import com.lumen.player.data.Prefs
import com.lumen.player.data.Settings
import com.lumen.player.data.SubtitleSize
import com.lumen.player.data.VideoItem
import com.lumen.player.player.PlayQueue
import com.lumen.player.player.Playback
import com.lumen.player.ui.cast.CastManager
import com.lumen.player.ui.cast.CastPanel
import com.lumen.player.ui.theme.LumenMotion
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.ui.theme.PlayerPalette
import com.yinnho.upnpcast.DLNACast
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    activity: MainActivity,
    inPictureInPicture: Boolean,
    onCompat: (Int) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val player = (context.applicationContext as LumenApp).player
    val settings by Prefs.settings(context).collectAsStateWithLifecycle(initialValue = Settings())
    val scope = rememberCoroutineScope()

    val controller = remember(player) {
        PlayerUiController(player, context, scope, settings.rememberPosition, settings.skipSeconds)
    }
    // 队列在进入播放页的那一刻就定下来：异步建单期间别的页面可能清空 PlayQueue，
    // 那时再读 startIndex 就会退化成 0，表现成「点谁都播第一个」。
    val queue = remember { PlayQueue.snapshot() }

    var resumeTip by remember { mutableStateOf(false) }
    // 已经交给兼容模式了：这一页销毁时不能再 clearMediaItems / 清队列，那是 libVLC 的活儿
    var handedToCompat by remember { mutableStateOf(false) }

    /** 把当前这一集交给 libVLC：先落进度、放开解码器，再换页。 */
    fun switchToCompat() {
        if (handedToCompat || queue.isEmpty) return
        handedToCompat = true
        val index = player.currentMediaItemIndex.coerceIn(0, queue.videos.lastIndex)
        controller.dispose()
        player.pause()
        player.clearMediaItems()
        onCompat(index)
    }


    // 投屏：DLNA 引擎是全局单例，播放页活着期间由这个状态机持有并负责收尾停机
    val cast = remember { CastManager(context) }
    var castWasPlaying by remember { mutableStateOf(false) }

    // 解码 / 封装类错误 + 用户开了自动兜底：直接换 libVLC 重播，不用他再点一次。
    // 投屏中的错误来自电视那一侧，换本机引擎治不了，这里不掺和。
    LaunchedEffect(controller.needsCompat, settings.compatAuto) {
        if (controller.needsCompat && settings.compatAuto && !cast.active) switchToCompat()
    }

    // 连上之后才暂停本机，投屏失败时手机还能继续放
    LaunchedEffect(cast.phase) {
        controller.casting = cast.active
        if (cast.phase == CastManager.Phase.Casting) {
            castWasPlaying = player.isPlaying
            player.pause()
            // 连上就切到大屏遥控：这时候手机的角色已经变成遥控器，
            // 继续留着本地控制层只会让人误以为画面还在本机播。
            // 只在「刚连上」这一次转换里开面板，用户自己关掉后不会被反复弹出。
            controller.openPanel(Panel.CAST)
        }
    }

    DisposableEffect(cast) {
        onDispose { cast.release() }
    }

    // 投屏保活靠一条常驻通知，Android 13+ 默认是拒绝的，问一次就好，别每次都弹
    val notificationAsked = remember { mutableStateOf(false) }
    val askNotifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(cast.phase) {
        if (cast.phase != CastManager.Phase.Casting || notificationAsked.value) return@LaunchedEffect
        notificationAsked.value = true
        if (Build.VERSION.SDK_INT >= 33 && !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 双击步长、连播、进度记忆、无痕开关跟着设置走——只改字段，不重建控制器
    LaunchedEffect(
        controller, settings.skipSeconds, settings.autoPlayNext,
        settings.rememberPosition, settings.incognito
    ) {
        controller.skipSeconds = settings.skipSeconds
        controller.autoPlayNext = settings.autoPlayNext
        controller.resumeEnabled = settings.rememberPosition
        controller.incognito = settings.incognito
        // 投屏 ± 跳转的步长跟本地快进快退保持一致，别让两处手势各走各的
        cast.seekStepMs = settings.skipSeconds * 1_000L
    }

    // 字幕时间轴校准的持久值：控制器刚建好时读到的还是默认 0，这里回填一次真值
    LaunchedEffect(controller, settings.subtitleOffsetMs) {
        controller.syncSubtitleOffset(settings.subtitleOffsetMs)
    }

    val landscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val topSafeInset = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .asPaddingValues()
        .calculateTopPadding()

    // 字号 / 底衬 / 底部留白直接改的是 SubtitleView，设置一变就重新落一次
    LaunchedEffect(
        controller.playerView,
        landscape,
        settings.subtitleSize,
        settings.subtitleBackground,
        settings.subtitleBottomDp
    ) {
        val host = controller.playerView ?: return@LaunchedEffect
        val push = {
            applySubtitleStyle(
                host,
                settings.subtitleSize,
                settings.subtitleBackground,
                settings.subtitleBottomDp
            )
        }
        push()
        // 第一次多半落在还没布局的宿主上（高度 0 时留白比例算不出来）；
        // 旋转、进出小窗之后字幕区高度也变了，得按新高度再折算一次。
        // 等不到布局（说明这一轮没重新排版）就超时退出，不把协程吊着。
        if (awaitNextLayout(host)) push()
    }

    // 装载播放队列与上次播放位置。任何一步同步抛异常（列表为空、索引越界、
    // 解码器不支持…）都转成页面上的错误卡片，不能让它穿到主线程把进程带走。
    LaunchedEffect(queue) {
        if (queue.isEmpty) return@LaunchedEffect
        runCatching {
            val items = withContext(Dispatchers.IO) { Playback.buildMediaItems(context, queue.videos) }
            val current = queue.videos.getOrNull(queue.startIndex)
            // 文件在列表里但磁盘上已经没了（被别的 App 移走 / 清垃圾删掉）：
            // ExoPlayer 只会回一个笼统的 ERROR_IO，这里先说清楚，省得以为文件损坏
            current?.dataPath?.takeIf { it.isNotBlank() }?.let { path ->
                val gone = withContext(Dispatchers.IO) { !File(path).exists() }
                if (gone) controller.showError(context.getString(R.string.err_file_missing))
            }
            // 首帧的 settings 还是默认值，这里取一次真值，避免记住进度关掉却仍然续播
            val resume = withContext(Dispatchers.IO) { Prefs.settings(context).first() }.rememberPosition

            var startPosition = 0L
            if (resume && current != null && current.id > 0) {
                startPosition = Prefs.positions(context).first()[current.id] ?: 0L
            }
            player.setMediaItems(items, queue.startIndex, startPosition)
            player.prepare()
            if (startPosition > 0L) resumeTip = true
        }.onFailure { error ->
            if (error is CancellationException) throw error
            Log.e(Tag, "media3 startup failed", error)
            controller.showError(error.message ?: context.getString(R.string.err_startup))
        }
    }

    // 进度轮询
    LaunchedEffect(controller) {
        while (true) {
            controller.tick()
            delay(if (player.isPlaying) 180L else 700L)
        }
    }

    LaunchedEffect(resumeTip) {
        if (resumeTip) {
            delay(2_800)
            resumeTip = false
        }
    }

    // 横屏与常亮跟着设置走（放在独立 effect 里，避免设置首帧回填时反复出入沉浸式）
    LaunchedEffect(settings.autoLandscape, settings.keepScreenOn) {
        activity.requestedOrientation = if (settings.autoLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (settings.keepScreenOn) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // 播放页专属：沉浸式；离开时复原
    DisposableEffect(activity) {
        val insetsController =
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            runCatching {
                activity.window.attributes = activity.window.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // 离开播放页时保存进度并停止播放；队列已被新页面接管时不能动播放器
    DisposableEffect(controller) {
        onDispose {
            controller.dispose()
            if (PlayQueue.generation != queue.generation || handedToCompat) return@onDispose
            // 以系统的实时小窗标志为准，缓存值在小窗被关闭时可能是过期的 true
            if (!activity.isInPictureInPictureMode && !activity.inPictureInPicture.value) {
                player.pause()
                player.clearMediaItems()
                PlayQueue.clear()
            }
        }
    }

    BackHandler {
        if (controller.panel != null) controller.closePanel() else onBack()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        VideoSurface(
            controller = controller,
            player = player,
            inPictureInPicture = inPictureInPicture,
            modifier = Modifier.matchParentSize()
        )

        GestureLayer(
            controller = controller,
            enabled = settings.gesturesEnabled && !controller.locked && !inPictureInPicture,
            skipSeconds = settings.skipSeconds,
            activity = activity,
            modifier = Modifier.matchParentSize()
        )

        // 控制层常驻，显隐交给内部的 alpha / 位移动画
        if (!inPictureInPicture) {
            ControlsLayer(
                controller = controller,
                mediaCount = player.mediaItemCount,
                casting = cast.active,
                onBack = onBack,
                onPictureInPicture = {
                    activity.enterPictureInPicture(
                        if (controller.videoAspect > 0f) controller.videoAspect else null,
                        controller.pipSourceRectHint()
                    )
                },
                onCast = {
                    controller.openPanel(Panel.CAST)
                    if (!cast.active && cast.devices.isEmpty()) cast.search()
                },
                subtitleStyleCustom = settings.subtitleSize != SubtitleSize.MEDIUM ||
                    settings.subtitleBackground,
                modifier = Modifier.matchParentSize()
            )
        }

        if (!inPictureInPicture) {
            PanelLayer(
                controller = controller,
                settings = settings,
                cast = cast,
                episodes = queue.videos,
                onPickEpisode = { index ->
                    // 只挪播放指针：队列已经建好，setMediaItems 会把当前集的进度和字幕偏移一起清掉
                    player.seekToDefaultPosition(index)
                    controller.closePanel()
                },
                onCastPick = { device ->
                    queue.videos.getOrNull(player.currentMediaItemIndex)
                        ?.let { cast.cast(device, it) }
                },
                onCastDisconnect = {
                    // 先把远端进度拿回来，断开会清零，本机好接着放
                    val position = cast.positionMs
                    cast.disconnect()
                    if (position > 1_000L) player.seekTo(position)
                    if (castWasPlaying) player.play()
                    castWasPlaying = false
                },
                modifier = Modifier.matchParentSize()
            )
        }

        if (controller.locked) {
            UnlockButton(controller, Modifier.matchParentSize())
        } else {
            HudOverlay(controller, Modifier.matchParentSize())
        }

        // 长按临时加速的脉冲胶囊：小窗里没有手势入口，不显示
        AnimatedVisibility(
            visible = controller.boosting && !inPictureInPicture,
            enter = fadeIn(LumenMotion.enter<Float>()) + scaleIn(LumenMotion.enter<Float>(), 0.9f),
            exit = fadeOut(LumenMotion.exit<Float>()) + scaleOut(LumenMotion.exit<Float>(), 0.9f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                // 横屏顶部就是顶栏的高度，胶囊改贴在安全区下方，别压在标题上
                .padding(top = topSafeInset + if (landscape) LumenSpacing.l else 84.dp)
        ) {
            BoostPill()
        }

        if (controller.isBuffering && controller.errorMessage == null &&
            !inPictureInPicture && !controller.controlsVisible
        ) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(38.dp)
                )
            }
        }

        controller.errorMessage?.let { message ->
            ErrorCard(
                message = stringResource(R.string.play_failed, message),
                onRetry = { controller.retry() },
                // 投屏中不提示换引擎：错误发生在电视那一侧，本机换 libVLC 也治不了
                onCompat = if (controller.needsCompat && !cast.active) {
                    { switchToCompat() }
                } else {
                    null
                },
                modifier = Modifier.matchParentSize()
            )
        }

        AnimatedVisibility(
            visible = resumeTip,
            enter = fadeIn(LumenMotion.enter<Float>()),
            exit = fadeOut(LumenMotion.exit<Float>()),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 84.dp)
        ) {
            HintPill(stringResource(R.string.resume_hint))
        }

        // 字幕校准的诚实回执：内嵌轨偏移无效时说清楚，不静默假装成功
        AnimatedVisibility(
            visible = controller.subtitleNote != null && !inPictureInPicture,
            enter = fadeIn(LumenMotion.enter<Float>()),
            exit = fadeOut(LumenMotion.exit<Float>()),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 120.dp)
        ) {
            val note = controller.subtitleNote
            if (note != null) HintPill(note)
        }
    }
}

@Composable
private fun HintPill(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        fontSize = 13.sp,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xB3000000))
            .padding(horizontal = LumenSpacing.m, vertical = LumenSpacing.xs)
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(
    controller: PlayerUiController,
    player: ExoPlayer,
    inPictureInPicture: Boolean,
    modifier: Modifier = Modifier
) {
    val exoPlayer = player
    val scaleMode = controller.scaleMode
    val zoom = if (inPictureInPicture) 1f else controller.zoom
    val panX = if (inPictureInPicture) 0f else controller.panX
    val panY = if (inPictureInPicture) 0f else controller.panY
    val host = controller.playerView

    // 16:9 / 4:3 不改 PlayerView 内部：外面套一个固定比例的容器，
    // PlayerView 再以 RESIZE_MODE_ZOOM 把源裁切铺满这个容器，等效于「按目标比例填满」。
    // 小窗里窗口本身就是影片比例，再套一层只会平白多出黑边，所以进小窗一律按原样铺满。
    val fixedRatio = if (inPictureInPicture) null else when (scaleMode) {
        ScaleMode.ASPECT_16_9 -> 16f / 9f
        ScaleMode.ASPECT_4_3 -> 4f / 3f
        else -> null
    }
    val resizeMode = when (scaleMode) {
        ScaleMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        ScaleMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        ScaleMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        ScaleMode.ASPECT_16_9, ScaleMode.ASPECT_4_3 ->
            if (inPictureInPicture) AspectRatioFrameLayout.RESIZE_MODE_FIT else AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }
    val reportPipRect: (LayoutCoordinates) -> Unit = {
        // 只在全屏态记几何：进了小窗再量到的矩形已经是缩小后的，
        // sourceRectHint 要的是「动画从哪儿起飞」，留最后一次全屏的才对
        if (!inPictureInPicture) controller.setPipGeometry(it.boundsInWindow())
    }

    Box(
        modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = if (fixedRatio == null) {
                Modifier.matchParentSize().onGloballyPositioned(reportPipRect)
            } else {
                Modifier.fillMaxWidth().aspectRatio(fixedRatio).onGloballyPositioned(reportPipRect)
            },
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    setKeepContentOnPlayerReset(false)
                    this.player = exoPlayer
                    // 字幕样式要直接改 SubtitleView，把宿主交给 controller
                    controller.attachPlayerView(this)
                }
            },
            update = { view -> view.resizeMode = resizeMode },
            onRelease = { view ->
                view.player = null
                if (controller.playerView === view) controller.attachPlayerView(null)
            }
        )
    }

    // 捏合缩放与平移直接作用在 PlayerView 这个 View 上。
    // 不用 Compose 的 graphicsLayer：视频多半画在 SurfaceView 上，
    // 独立合成层的变换在部分机型不会跟随 Compose 层，View 自己的 scale/translation 才稳。
    LaunchedEffect(host, zoom, panX, panY) {
        runCatching {
            host?.scaleX = zoom
            host?.scaleY = zoom
            host?.translationX = panX
            host?.translationY = panY
        }
    }
}

/**
 * 等 View 完成一次真实布局（新高度 > 0）。
 * 超时代表这一轮没有重新排版，返回 false 让调用方就此收手——
 * 字幕样式已经在上一遍落过了，没有布局就没有新的尺寸要折算。
 */
private suspend fun awaitNextLayout(view: View): Boolean {
    val laidOut = withTimeoutOrNull(1_500L) {
        suspendCancellableCoroutine<Unit> { cont ->
            var listener: View.OnLayoutChangeListener? = null
            listener = View.OnLayoutChangeListener { target, _, _, _, bottom, _, _, _, _ ->
                if (bottom > 0 && cont.isActive) {
                    target.removeOnLayoutChangeListener(listener)
                    cont.resume(Unit)
                }
            }
            view.addOnLayoutChangeListener(listener)
            cont.invokeOnCancellation { view.removeOnLayoutChangeListener(listener) }
        }
        true
    }
    return laidOut == true
}

/** 竖屏从底部升起，横屏从右侧推入；两者都带一层可点击的背景遮罩。 */
@Composable
private fun PanelLayer(
    controller: PlayerUiController,
    settings: Settings,
    cast: CastManager,
    episodes: List<VideoItem>,
    onPickEpisode: (Int) -> Unit,
    onCastPick: (DLNACast.Device) -> Unit,
    onCastDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activePanel = controller.panel
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Box(modifier) {
        AnimatedVisibility(
            visible = activePanel != null,
            enter = fadeIn(LumenMotion.enter<Float>()),
            exit = fadeOut(LumenMotion.exit<Float>()),
            modifier = Modifier.matchParentSize()
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(PlayerPalette.panelScrim)
                    .clickable { controller.closePanel() }
            )
        }
        AnimatedVisibility(
            visible = activePanel != null,
            enter = fadeIn(LumenMotion.enter<Float>()) +
                if (landscape) slideInHorizontally(LumenMotion.slide<IntOffset>()) { it }
                else slideInVertically(LumenMotion.slide<IntOffset>()) { it },
            exit = fadeOut(LumenMotion.exit<Float>()) +
                if (landscape) slideOutHorizontally(LumenMotion.exit<IntOffset>()) { it }
                else slideOutVertically(LumenMotion.exit<IntOffset>()) { it },
            modifier = Modifier.align(
                if (landscape) Alignment.CenterEnd else Alignment.BottomCenter
            )
        ) {
            val panelModifier = if (landscape) {
                Modifier.fillMaxHeight().fillMaxWidth(0.45f)
            } else {
                Modifier.fillMaxWidth()
            }
            when (activePanel) {
                Panel.SPEED -> SpeedPanel(controller, landscape, panelModifier)
                Panel.SCALE -> ScalePanel(controller, landscape, panelModifier)
                Panel.SUBTITLE -> TrackPanel(controller, Panel.SUBTITLE, landscape, panelModifier)
                Panel.AUDIO -> TrackPanel(controller, Panel.AUDIO, landscape, panelModifier)
                Panel.SUBTITLE_STYLE ->
                    SubtitleStylePanel(controller, settings, landscape, panelModifier)
                Panel.QUEUE -> QueuePanel(
                    videos = episodes,
                    currentIndex = controller.mediaIndex,
                    // 点「正在播的这一集」不该把进度抹回片头（seekToDefaultPosition 就是回到 0），
                    // 所以它只负责收起面板。
                    onSelect = { index ->
                        if (index == controller.mediaIndex) controller.closePanel() else onPickEpisode(index)
                    },
                    landscape = landscape,
                    onDismiss = { controller.closePanel() },
                    modifier = panelModifier
                )
                Panel.CAST -> CastPanel(
                    cast = cast,
                    landscape = landscape,
                    onPick = onCastPick,
                    onDisconnect = onCastDisconnect,
                    onDismiss = { controller.closePanel() },
                    modifier = panelModifier
                )
                null -> Unit
            }
        }
    }
}

/**
 * 锁定态：整层吃掉触摸（下面的控制条与手势都摸不到播放器），
 * 只留一颗半透明解锁悬浮钮，3 秒不动就淡出；淡出后再点屏幕任意位置把它唤回。
 * 淡出用 alpha 而不是 AnimatedVisibility —— 藏起来的那段时间这层还得负责拦截点击。
 */
@Composable
private fun UnlockButton(controller: PlayerUiController, modifier: Modifier = Modifier) {
    val dimmed = !controller.lockHintVisible
    val alpha by animateFloatAsState(
        targetValue = if (dimmed) 0f else 1f,
        animationSpec = if (dimmed) LumenMotion.exit<Float>() else LumenMotion.enter<Float>(),
        label = "unlockHint"
    )
    Box(
        modifier
            .fillMaxSize()
            .clickable { controller.showLockHint() }
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = LumenSpacing.xl)
                .alpha(alpha)
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(PlayerPalette.buttonBackground)
                    .clickable(enabled = !dimmed) { controller.toggleLock() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.LockOpen,
                    contentDescription = stringResource(R.string.unlock),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun ErrorButton(label: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(if (filled) PlayerPalette.accent else PlayerPalette.buttonBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.l),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (filled) Color(0xFF0A1B35) else Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun ErrorCard(
    message: String,
    onRetry: () -> Unit,
    onCompat: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.width(300.dp),
            shape = RoundedCornerShape(28.dp),
            color = PlayerPalette.panelSurface
        ) {
            Column(
                Modifier.padding(LumenSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    message,
                    color = Color(0xFFFF9B9B),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    stringResource(R.string.error_hint),
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = LumenSpacing.s)
                )
                Row(
                    Modifier.padding(top = LumenSpacing.xl),
                    horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s)
                ) {
                    // 认得出是解码问题时，主按钮给兼容模式，重试退成次级
                    if (onCompat != null) {
                        ErrorButton(
                            stringResource(R.string.compat_entry),
                            filled = true,
                            onClick = onCompat
                        )
                        ErrorButton(stringResource(R.string.retry), filled = false, onClick = onRetry)
                    } else {
                        ErrorButton(stringResource(R.string.retry), filled = true, onClick = onRetry)
                    }
                }
            }
        }
    }
}

private const val Tag = "PlayerScreen"

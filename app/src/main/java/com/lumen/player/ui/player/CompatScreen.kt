package com.lumen.player.ui.player

import android.content.Context
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import com.lumen.player.MainActivity
import com.lumen.player.R
import com.lumen.player.data.Prefs
import com.lumen.player.data.Settings
import com.lumen.player.data.VideoItem
import com.lumen.player.player.CompatPlayer
import com.lumen.player.player.PlayQueue
import com.lumen.player.player.Playback
import com.lumen.player.player.VlcEngine
import com.lumen.player.util.Format
import com.lumen.player.ui.theme.LumenMotion
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.ui.theme.PlayerPalette
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.util.VLCVideoLayout

/**
 * 兼容模式播放页：整页交给 libVLC（引擎见 [CompatPlayer]）。
 *
 * 外观与主播放页一致（黑底 + 半透明圆钮 + 同一套面板），但只放 libVLC 真正做得动的操作：
 * 播放/暂停、±跳过、拖动、倍速、音轨、字幕轨与字幕延迟、画面比例。
 * 小窗与投屏绑在 Media3 的播放器语义上，这里没有 —— 进页先给一句话说明，不等用户点到才发现。
 */
@Composable
fun CompatScreen(activity: MainActivity, startIndex: Int = -1, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by Prefs.settings(context).collectAsStateWithLifecycle(initialValue = Settings())
    val queue = remember { PlayQueue.snapshot() }
    val engine = remember { CompatPlayer(context) }
    // 进度落盘不能挂在 rememberCoroutineScope() 上：销毁回调跑到那一行时那个作用域已经取消了
    val saveScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }

    // startIndex：主播放页出错转进来时带上「正播到第几集」，直接进兼容模式则用队列自己的起点
    var index by remember {
        mutableIntStateOf(
            if (startIndex < 0) queue.startIndex
            else startIndex.coerceIn(0, (queue.videos.size - 1).coerceAtLeast(0))
        )
    }
    var panel by remember { mutableStateOf<CompatPanel?>(null) }
    var controlsVisible by remember { mutableStateOf(true) }
    var scrubbing by remember { mutableStateOf(false) }
    var retryToken by remember { mutableIntStateOf(0) }
    var hintVisible by remember { mutableStateOf(true) }

    val current = queue.videos.getOrNull(index)
    val landscape =
        LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    /* --------------------------------------------------------- 生命周期 */

    // 横屏、常亮、沉浸式：与主播放页同一套，只是没有小窗这一档
    DisposableEffect(activity) {
        val insets = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = if (settings.autoLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (settings.keepScreenOn) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // 退到后台必须自己停：MainActivity.onStop 里那次 pause() 只管 ExoPlayer，管不到 libVLC
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && engine.isPlaying) engine.playPause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    DisposableEffect(engine) {
        onDispose {
            persist(engine, saveScope, context, current, settings)
            engine.release()
            saveScope.cancel()
            // 队列还是这一页的话就一并清掉：留着下次进播放页会重播这一串
            if (PlayQueue.generation == queue.generation) PlayQueue.clear()
        }
    }

    // 空队列（多半是外部直接拉起了这一页）没有任何可播的东西，立刻退
    LaunchedEffect(queue) {
        if (queue.videos.isEmpty()) onBack()
    }

    LaunchedEffect(Unit) {
        delay(3_200L)
        hintVisible = false
    }

    // 控制条自动收起：面板开着、正在拖进度条、没在播的时候都不收
    LaunchedEffect(controlsVisible, panel, scrubbing, engine.isPlaying) {
        if (panel != null || !controlsVisible || !engine.isPlaying) return@LaunchedEffect
        delay(ControlsHideMs)
        if (panel == null && !scrubbing && engine.isPlaying) controlsVisible = false
    }

    /* --------------------------------------------------------- 起播 */

    // 引擎必须等页面稳定后再建：CompatPlayer 构造时不再碰 native，
    // libVLC / MediaPlayer 都在这里创建，失败也只会转成页面上的错误提示。
    LaunchedEffect(engine, index, retryToken) {
        val video = queue.videos.getOrNull(index) ?: return@LaunchedEffect
        // 换集前先把上一集的进度写下去，引擎随后就被新媒体顶掉了
        persist(engine, saveScope, context, queue.videos.getOrNull(index - 1), settings)
        runCatching {
            if (!engine.init()) return@runCatching
            val start = if (settings.rememberPosition && !settings.incognito && video.id > 0) {
                Prefs.positions(context).first()[video.id] ?: 0L
            } else {
                0L
            }
            val prepared = prepare(context, video)
            engine.open(prepared.uri, prepared.path, prepared.descriptor, prepared.subtitles, start)
        }.onFailure { error ->
            // 退页 / 换集时取消协程不是错误，别再往已经销毁的页面上贴提示
            if (error is CancellationException) throw error
            engine.reportFailure(error)
        }
    }

    LaunchedEffect(engine) {
        while (true) {
            engine.tick()
            delay(if (engine.isPlaying) 200L else 700L)
        }
    }

    // 连播：播完接下一集；关了连播就停在结尾，和主播放页同一语义
    DisposableEffect(engine, settings.autoPlayNext, index) {
        engine.onEnded = {
            val hasNext = index < queue.videos.lastIndex
            when {
                hasNext && settings.autoPlayNext -> index++
                hasNext -> Toast
                    .makeText(context, R.string.auto_next_stopped, Toast.LENGTH_SHORT)
                    .show()
            }
        }
        onDispose { engine.onEnded = null }
    }

    BackHandler {
        if (panel != null) {
            panel = null
        } else {
            persist(engine, saveScope, context, current, settings)
            onBack()
        }
    }

    /* --------------------------------------------------------- 画面 */

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { controlsVisible = !controlsVisible }
    ) {
        AndroidView(
            factory = { ctx -> VLCVideoLayout(ctx) },
            modifier = Modifier.matchParentSize(),
            update = { view -> engine.attach(view) },
            onRelease = { engine.detach() }
        )

        if (engine.buffering && engine.errorMessage == null) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(38.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(LumenMotion.enter<Float>()),
            exit = fadeOut(LumenMotion.exit<Float>()),
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            CompatTopBar(
                title = current?.displayName ?: stringResource(R.string.untitled_video),
                onBack = {
                    persist(engine, saveScope, context, current, settings)
                    onBack()
                }
            )
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(LumenMotion.enter<Float>()),
            exit = fadeOut(LumenMotion.exit<Float>()),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            CompatControls(
                engine = engine,
                skipSeconds = settings.skipSeconds,
                onScrubbing = { scrubbing = it },
                onPanel = { panel = it }
            )
        }

        AnimatedVisibility(
            visible = hintVisible,
            enter = fadeIn(LumenMotion.enter<Float>()),
            exit = fadeOut(LumenMotion.exit<Float>()),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // 底栏从两层变三层（多出一排 chip，约 32dp + xs 间距），原来的 152dp
                // 会让提示压在控制行上；按 16dp 网格抬到 192dp，仍旧落在底栏上方的空白区
                .padding(bottom = 192.dp)
        ) {
            Text(
                stringResource(R.string.compat_limits),
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xB3000000))
                    .padding(horizontal = LumenSpacing.m, vertical = LumenSpacing.xs)
            )
        }

        engine.errorMessage?.let { message ->
            val clipboard = LocalClipboardManager.current
            CompatError(
                message = message,
                engineLevel = engine.engineLevelError,
                onRetry = { retryToken++ },
                onCopyDiag = {
                    clipboard.setText(AnnotatedString(VlcEngine.dump()))
                    Toast.makeText(context, R.string.compat_diag_copied, Toast.LENGTH_SHORT).show()
                },
                onBack = {
                    persist(engine, saveScope, context, current, settings)
                    onBack()
                },
                modifier = Modifier.matchParentSize()
            )
        }

        PanelHost(
            panel = panel,
            engine = engine,
            landscape = landscape,
            onDismiss = { panel = null },
            modifier = Modifier.matchParentSize()
        )
    }
}

private const val ControlsHideMs = 3_600L

/** 兼容模式的面板种类，语义与主播放页一致，但状态各走各的（引擎不同）。 */
enum class CompatPanel { SPEED, AUDIO, SUBTITLE, ASPECT }

@Composable
private fun CompatTopBar(title: String, onBack: () -> Unit) {
    // 顶栏原先只吃状态栏，横屏刘海/挖孔在左在右都会切掉返回键与「兼容」角标。
    // 状态栏与挖孔取并集（union 是逐边取大，不是两段相加，所以顶部不会被算两遍），
    // 再按边喂给 padding —— 没有用 windowInsetsPadding，因为它会连底部那条边一起加上，
    // 而这里只想要 top / start / end。原来的 statusBarsPadding() 已经删掉，不与之叠加。
    val insets = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues()
    val direction = LocalLayoutDirection.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(PlayerPalette.scrimTop)
            .padding(
                start = LumenSpacing.l + insets.calculateLeftPadding(direction),
                top = LumenSpacing.s + insets.calculateTopPadding(),
                end = LumenSpacing.l + insets.calculateRightPadding(direction),
                bottom = LumenSpacing.s
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircleAction(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.back),
            onClick = onBack
        )
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = PlayerPalette.control,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = LumenSpacing.m, end = LumenSpacing.s)
        )
        Text(
            stringResource(R.string.compat_badge),
            color = PlayerPalette.accent,
            fontSize = 11.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(PlayerPalette.pill)
                .padding(horizontal = LumenSpacing.s, vertical = 3.dp)
        )
    }
}

@Composable
private fun CompatControls(
    engine: CompatPlayer,
    skipSeconds: Int,
    onScrubbing: (Boolean) -> Unit,
    onPanel: (CompatPanel) -> Unit
) {
    val duration = engine.durationMs
    var dragging by remember(engine) { mutableStateOf(false) }
    var dragFraction by remember(engine) { mutableFloatStateOf(0f) }
    // 手指按着的时候让手指说了算，否则跟着播放进度走 —— 引擎每 200ms 才 tick 一次，
    // 拖动过程中若继续回读，滑块会被旧值拽回去。
    val fraction = when {
        dragging -> dragFraction
        duration > 0L -> (engine.positionMs.toFloat() / duration).coerceIn(0f, 1f)
        else -> 0f
    }
    val labelMs = if (duration > 0L) (fraction * duration).toLong() else engine.positionMs

    // 底栏改成与主播放页 BottomBar 同构的三层：播放控制 → 进度 → chip。
    // 原来四枚 chip 和三枚圆钮挤在同一行，360~410dp 的手机竖屏必然挤压、chip 被压扁；
    // 现在 chip 行横向可滚动，按内容排开，放不下就滑，不参与压缩。
    // chip 放最下而不是进度条上方：一是与主播放页的阅读顺序一致，二是它离拇指最近，
    // 进度条夹在两层控件中间反而更难瞄。
    //
    // 安全区：原来的 navigationBarsPadding() 换成「导航栏 ∪ 挖孔」的按边 padding，
    // 是替换不是叠加（union 逐边取大，底部仍只算一次导航栏）；左右加上挖孔宽度，
    // 横屏刘海不会再切掉首末两枚 chip。顶部那条边不取 —— 底栏不该因为刘海往上长一截。
    val insets = WindowInsets.navigationBars.union(WindowInsets.displayCutout).asPaddingValues()
    val direction = LocalLayoutDirection.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(PlayerPalette.scrimBottom)
            .padding(
                start = LumenSpacing.l + insets.calculateLeftPadding(direction),
                end = LumenSpacing.l + insets.calculateRightPadding(direction),
                top = LumenSpacing.s,
                bottom = LumenSpacing.s + insets.calculateBottomPadding()
            )
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.m, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircleAction(
                Icons.Filled.Replay10,
                stringResource(R.string.compat_skip_back),
                onClick = { engine.skip(-skipSeconds * 1_000L) },
                size = 44.dp,
                iconSize = 22.dp
            )
            CircleAction(
                if (engine.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                stringResource(if (engine.isPlaying) R.string.pause else R.string.play),
                onClick = { engine.playPause() },
                size = 52.dp,
                iconSize = 26.dp,
                accented = true
            )
            CircleAction(
                Icons.Filled.Forward10,
                stringResource(R.string.compat_skip_forward),
                onClick = { engine.skip(skipSeconds * 1_000L) },
                size = 44.dp,
                iconSize = 22.dp
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = LumenSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(Format.time(labelMs), color = PlayerPalette.control, fontSize = 12.sp)
            Slider(
                value = fraction,
                onValueChange = {
                    if (!dragging) {
                        dragging = true
                        onScrubbing(true)
                    }
                    dragFraction = it
                },
                onValueChangeFinished = {
                    if (duration > 0L) engine.seekTo((fraction * duration).toLong())
                    dragging = false
                    onScrubbing(false)
                },
                enabled = duration > 0L,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = PlayerPalette.accent,
                    activeTrackColor = PlayerPalette.accent,
                    inactiveTrackColor = PlayerPalette.track
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = LumenSpacing.s)
            )
            Text(Format.time(duration), color = PlayerPalette.controlDim, fontSize = 12.sp)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = LumenSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompatChip(
                label = stringResource(R.string.subtitles),
                active = engine.selectedSpuId >= 0
            ) { onPanel(CompatPanel.SUBTITLE) }
            CompatChip(
                label = stringResource(R.string.audio_track),
                active = false
            ) { onPanel(CompatPanel.AUDIO) }
            CompatChip(
                label = engine.aspectRatio ?: stringResource(R.string.compat_scale_original),
                active = engine.aspectRatio != null
            ) { onPanel(CompatPanel.ASPECT) }
            CompatChip(
                label = "${trimSpeed(engine.speed)}x",
                active = engine.speed != 1f
            ) { onPanel(CompatPanel.SPEED) }
            // 滚动到底时最后一枚 chip 不该贴住屏幕边，补一段尾随留白
            Spacer(Modifier.width(LumenSpacing.s))
        }
    }
}

/** 兼容模式里的一枚文字按钮：字幕、音轨、比例、倍速四个入口共用。 */
@Composable
private fun CompatChip(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (active) PlayerPalette.accent else PlayerPalette.controlDim,
        fontSize = 13.sp,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(PlayerPalette.buttonBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.s, vertical = 7.dp)
    )
}

@Composable
private fun PanelHost(
    panel: CompatPanel?,
    engine: CompatPlayer,
    landscape: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (panel == null) return
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .background(PlayerPalette.panelScrim)
                .clickable(onClick = onDismiss)
        )
        val panelModifier = if (landscape) {
            Modifier.fillMaxHeight().fillMaxWidth(0.45f)
        } else {
            Modifier.fillMaxWidth()
        }
        Box(
            Modifier
                .align(if (landscape) Alignment.CenterEnd else Alignment.BottomCenter)
                .then(panelModifier)
        ) {
            when (panel) {
                CompatPanel.SPEED -> CompatSpeedPanel(engine, landscape, onDismiss, Modifier.fillMaxWidth())
                CompatPanel.AUDIO ->
                    CompatTrackPanel(engine, landscape, onDismiss, isAudio = true, modifier = Modifier.fillMaxWidth())
                CompatPanel.SUBTITLE ->
                    CompatTrackPanel(engine, landscape, onDismiss, isAudio = false, modifier = Modifier.fillMaxWidth())
                CompatPanel.ASPECT -> CompatAspectPanel(engine, landscape, onDismiss, Modifier.fillMaxWidth())
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompatSpeedPanel(
    engine: CompatPlayer,
    landscape: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    PanelScaffold(
        landscape = landscape,
        title = stringResource(R.string.speed),
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(start = LumenSpacing.l, end = LumenSpacing.xl, top = LumenSpacing.xs, bottom = LumenSpacing.m),
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s),
            verticalArrangement = Arrangement.spacedBy(LumenSpacing.s)
        ) {
            PlayerUiController.SPEED_OPTIONS.forEach { value ->
                OptionPill(
                    label = "${trimSpeed(value)}x",
                    selected = kotlin.math.abs(engine.speed - value) < 0.01f,
                    onClick = { engine.setRate(value) }
                )
            }
        }
    }
}

@Composable
private fun CompatTrackPanel(
    engine: CompatPlayer,
    landscape: Boolean,
    onDismiss: () -> Unit,
    isAudio: Boolean,
    modifier: Modifier = Modifier
) {
    // 读一次 tracksVersion，轨道增删时这个列表才会重建（引擎的轨道要问 libVLC 现拿）
    val version = engine.tracksVersion
    val tracks = if (isAudio) engine.audioTracks() else engine.subtitleTracks()
    PanelScaffold(
        landscape = landscape,
        title = stringResource(if (isAudio) R.string.audio_track else R.string.subtitles),
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        if (tracks.isEmpty()) {
            Text(
                stringResource(R.string.track_none),
                color = PlayerPalette.controlDim,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = LumenSpacing.l, vertical = LumenSpacing.m)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp),
                contentPadding = PaddingValues(bottom = LumenSpacing.s)
            ) {
                if (!isAudio) {
                    item(key = "off") {
                        CompatTrackRow(
                            title = stringResource(R.string.subtitles_off),
                            selected = engine.selectedSpuId < 0,
                            onClick = { engine.selectSubtitle(-1) }
                        )
                    }
                }
                items(tracks, key = { "$version#${it.id}" }) { track ->
                    CompatTrackRow(
                        title = track.name.ifBlank { "#${track.id}" },
                        selected = if (isAudio) engine.selectedAudioId == track.id
                        else engine.selectedSpuId == track.id,
                        onClick = {
                            if (isAudio) engine.selectAudio(track.id) else engine.selectSubtitle(track.id)
                        }
                    )
                }
            }
        }
        if (!isAudio) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumenSpacing.l, vertical = LumenSpacing.m),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s)
            ) {
                Text(
                    stringResource(R.string.subtitle_offset),
                    color = PlayerPalette.control,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    Format.signed(engine.subtitleDelayMs),
                    color = if (engine.subtitleDelayMs == 0L) PlayerPalette.controlDim else PlayerPalette.accent,
                    fontSize = 13.sp
                )
                OptionPill(stringResource(R.string.subtitle_offset_minus), false) {
                    engine.shiftSubtitle(-500L)
                }
                OptionPill(stringResource(R.string.subtitle_offset_plus), false) {
                    engine.shiftSubtitle(500L)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompatAspectPanel(
    engine: CompatPlayer,
    landscape: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        null to stringResource(R.string.compat_scale_original),
        "16:9" to stringResource(R.string.scale_169),
        "4:3" to stringResource(R.string.scale_43),
        "2.35:1" to stringResource(R.string.compat_scale_235)
    )
    PanelScaffold(
        landscape = landscape,
        title = stringResource(R.string.scale_mode),
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(start = LumenSpacing.l, end = LumenSpacing.xl, top = LumenSpacing.xs, bottom = LumenSpacing.m),
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s),
            verticalArrangement = Arrangement.spacedBy(LumenSpacing.s)
        ) {
            options.forEach { (value, label) ->
                OptionPill(
                    label = label,
                    selected = engine.aspectRatio == value,
                    onClick = { engine.setAspect(value) }
                )
            }
        }
    }
}

@Composable
private fun CompatTrackRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.l, vertical = LumenSpacing.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            color = if (selected) PlayerPalette.accent else PlayerPalette.control,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Text("●", color = PlayerPalette.accent, fontSize = 10.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompatError(
    message: String,
    engineLevel: Boolean,
    onRetry: () -> Unit,
    onCopyDiag: () -> Unit,
    onBack: () -> Unit,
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
                    stringResource(R.string.compat_failed, message),
                    color = Color(0xFFFF9B9B),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                // 引擎没起来时不能说「文件可能已损坏」——那句会把人往错的方向查
                Text(
                    stringResource(if (engineLevel) R.string.compat_engine_hint else R.string.compat_failed_hint),
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = LumenSpacing.s)
                )
                // 三个按钮在英文下会超 300dp，用 FlowRow 让它自己折第二行
                FlowRow(
                    Modifier.padding(top = LumenSpacing.xl),
                    horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s),
                    verticalArrangement = Arrangement.spacedBy(LumenSpacing.s)
                ) {
                    CompatDialogButton(stringResource(R.string.retry), filled = true, onClick = onRetry)
                    // 只有引擎级故障才给这个口：那类问题在这台机器上复现不了，
                    // 现场只能从 VlcEngine 的飞行记录里抄出来，剪贴板是最省事的出口
                    if (engineLevel) {
                        CompatDialogButton(
                            stringResource(R.string.compat_copy_diag),
                            filled = false,
                            onClick = onCopyDiag
                        )
                    }
                    CompatDialogButton(stringResource(R.string.back), filled = false, onClick = onBack)
                }
            }
        }
    }
}

@Composable
private fun CompatDialogButton(label: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(if (filled) PlayerPalette.accent else PlayerPalette.buttonBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.l),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (filled) Color(0xFF0A1B35) else Color.White
        )
    }
}

/** 与主播放页同一句判定：关了记忆或开了无痕，一个字都不写。 */
private fun persist(
    engine: CompatPlayer,
    scope: CoroutineScope,
    context: Context,
    video: VideoItem?,
    settings: Settings
) {
    val id = video?.id ?: return
    if (!settings.rememberPosition || settings.incognito || id <= 0L) return
    val position = engine.positionMs
    if (position <= 5_000L) return
    scope.launch { Prefs.savePosition(context, id, position) }
}

/** 1.0 → "1"、1.25 → "1.25"；面板与底栏共用，保持和主播放页一样的写法。 */
private fun trimSpeed(speed: Float): String =
    if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()

/* ============================================================ Uri → libVLC 读得到的东西 */

/**
 * 一条待播来源。
 * libVLC 只认自己的 MRL：本地路径与网络地址直接给，`content://` 还原不出真实路径时
 * 只能用文件描述符（视频不能抄进缓存，太大；字幕可以，见 [compatSubtitlePath]）。
 */
private class Prepared(
    val uri: Uri,
    val path: String?,
    val descriptor: ParcelFileDescriptor?,
    val subtitles: List<String>
)

private suspend fun prepare(context: Context, video: VideoItem): Prepared = withContext(Dispatchers.IO) {
    val local = video.dataPath?.takeIf { it.isNotBlank() && File(it).isFile }
    val descriptor = if (local == null && video.uri.scheme == "content") {
        runCatching { context.contentResolver.openFileDescriptor(video.uri, "r") }.getOrNull()
    } else {
        null
    }
    val subtitles = Playback.findSubtitles(context, video)
        .mapNotNull { config: MediaItem.SubtitleConfiguration -> compatSubtitlePath(context, config.uri) }
        .distinct()
    Prepared(video.uri, local, descriptor, subtitles)
}

/** 字幕档在 libVLC 侧的可读路径；拿不到就 null，宁可少一条字幕轨也不给个打不开的对象。 */
private fun compatSubtitlePath(context: Context, uri: Uri): String? = runCatching {
    when (uri.scheme) {
        null, "file" -> uri.path
        "content" -> mediaDataPath(context, uri) ?: copyToCache(context, uri)
        else -> null
    }
}.getOrNull()?.takeIf { File(it).isFile }

/** MediaStore 行里的 `_data` 列，多数 ROM 还在，能省掉一次复制。 */
private fun mediaDataPath(context: Context, uri: Uri): String? {
    val column = MediaStore.MediaColumns.DATA
    return runCatching {
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(column)
            if (index < 0) null else cursor.getString(index)
        }
    }.getOrNull()?.takeIf { it.isNotBlank() && File(it).isFile }
}

/**
 * 抄进缓存：只处理字幕这种小文件，上限与字幕校准那边一致。
 * 先写 .tmp 再改名，进程被杀在中间不会留下一个「看着能用」的半截档。
 */
private fun copyToCache(context: Context, uri: Uri): String? = runCatching {
    val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
    if (size <= 0L || size > MaxSubtitleBytes) return@runCatching null
    val dir = File(context.cacheDir, "subs")
    if (!dir.exists() && !dir.mkdirs()) return@runCatching null
    val name = "compat_${uri.toString().hashCode().toULong().toString(16)}.${extensionOf(context, uri)}"
    val out = File(dir, name)
    if (out.length() > 0L) return@runCatching out.path
    val tmp = File(dir, "$name.tmp")
    val copied = context.contentResolver.openInputStream(uri)?.use { input ->
        tmp.outputStream().use { output -> input.copyTo(output) }
        true
    } ?: false
    val ok = copied && (tmp.renameTo(out) || runCatching { out.writeBytes(tmp.readBytes()) }.isSuccess)
    runCatching { tmp.delete() }
    if (ok && out.length() > 0L) out.path else null
}.getOrNull()

private fun extensionOf(context: Context, uri: Uri): String {
    val fromName = uri.lastPathSegment?.substringAfterLast('.', "")
        ?.takeIf { it.length in 1..4 && it.all(Char::isLetterOrDigit) }
    return fromName ?: runCatching {
        android.webkit.MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(context.contentResolver.getType(uri))
    }.getOrNull()?.takeIf { it.length in 1..4 } ?: "srt"
}

private const val MaxSubtitleBytes = 8L * 1024 * 1024

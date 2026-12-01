package com.lumen.player.ui.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Tracks
import com.lumen.player.R
import com.lumen.player.data.VideoItem
import com.lumen.player.ui.theme.LumenMotion
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.ui.theme.PlayerPalette
import com.lumen.player.util.Format
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/* ================================================================ 常量 */

/**
 * 控制层背板：上下两段各自压暗，中段留白。
 * 整屏铺一层纯黑会把画面色调吃掉，「暗夜微光」要的是边缘有依托、中间仍是影片本身。
 */
private const val ScrimAlpha = 1f
private const val ScrimTopFraction = 0.34f
private const val ScrimBottomFraction = 0.42f
private val TopScrimBrush = Brush.verticalGradient(
    0f to PlayerPalette.scrimTop,
    0.55f to PlayerPalette.scrimTop.copy(alpha = 0.42f),
    1f to Color.Transparent
)
private val BottomScrimBrush = Brush.verticalGradient(
    0f to Color.Transparent,
    0.45f to PlayerPalette.scrimBottom.copy(alpha = 0.45f),
    1f to PlayerPalette.scrimBottom
)

private const val ChevronSteps = 3
private const val ChevronStepMs = 150

/** 双击弧光上的扩散波纹：一道 900ms，两道错开半拍。 */
private const val RippleMs = 900

/**
 * 双击高光的半圆半径相对短边的比例。
 * 以短边为基准，横屏时半径跟着屏幕高度缩小，不会撑满画面。
 */
private const val ArcRadiusFactor = 0.20f

/* ================================================================ 手势层 */

/**
 * 播放手势。同一根手指的意图冲突时，判定优先级固定为：
 *
 *   多指捏合 > 单指拖动（放大态=平移，否则=亮度/音量 或 进度） > 双击跳转 > 单击显隐 > 长按临时加速
 *
 * · 第二根手指一落地就锁定成本轮为缩放，拖动进度与双击全部让路，抬手也不补触发；
 * · 位移超过 touchSlop 才决定轴向，之后不再改判，避免斜着滑时来回切换；
 * · 长按用一个 longPressTimeout 的一次性 Job 触发，手指一动、多指、抬手都会取消它，
 *   所以它天然排在最后——只有「原地按住不动」才会加速，与双击共用不到 280ms 的判定窗口；
 * · 放大态下单指拖动改判平移：亮度/音量/进度手势在 zoom 回到 1.0 后立刻恢复原样。
 */
@Composable
fun GestureLayer(
    controller: PlayerUiController,
    enabled: Boolean,
    skipSeconds: Int,
    activity: Activity,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val brightnessLabel = stringResource(R.string.brightness)
    val volumeLabel = stringResource(R.string.volume)
    val tapScope = rememberCoroutineScope()

    val gestureModifier = if (!enabled) modifier else modifier.pointerInput(Unit) {
        var lastTapTime = 0L
        var lastTapX = 0f
        var pendingTap: Job? = null
        val tapWindow = 280L

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed) return@awaitEachGesture

            val start = down.position
            val viewWidth = size.width.toFloat()
            val viewHeight = size.height.toFloat()
            val onRightSide = start.x >= viewWidth / 2f
            val slop = viewConfiguration.touchSlop
            var axis: String? = null
            var baseline = 0f
            var seekFrom = controller.positionMs
            var panBaseX = 0f
            var panBaseY = 0f
            var multi = false
            var edgeFed = false
            var pinchZoom = controller.zoom
            var pinchX = controller.panX
            var pinchY = controller.panY
            var lastSpan = 0f
            var lastCenter = Offset.Zero
            // 长按加速的状态由一次性 Job 写，这里用数组盒子装，循环里只读不改
            val boosted = booleanArrayOf(false)
            var boostJob: Job? = null
            val stopBoost: () -> Unit = {
                boostJob?.cancel()
                boostJob = null
                if (boosted[0]) {
                    boosted[0] = false
                    controller.endBoost()
                }
            }

            boostJob = tapScope.launch {
                delay(viewConfiguration.longPressTimeoutMillis)
                // 加速期间可能已经切集或锁屏，落笔前再确认一次
                if (controller.locked || controller.casting) return@launch
                boosted[0] = true
                controller.startBoost()
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }

            while (true) {
                val event = awaitPointerEvent()
                // 1) 多指：优先级最高，直接把本轮手势定性成缩放
                val fingers = event.changes.filter { it.pressed }

                if (fingers.size >= 2) {
                    stopBoost()
                    if (!multi) {
                        multi = true
                        // 已经拖出去的进度/音量手势就此作废，不留预览
                        if (axis == AXIS_SEEK) controller.onScrubCancel()
                        if (axis == null || axis == AXIS_SEEK || axis == AXIS_LEVEL) {
                            controller.showHud(null)
                        }
                        axis = AXIS_ZOOM
                        pinchZoom = controller.zoom
                        pinchX = controller.panX
                        pinchY = controller.panY
                    }
                    val a = fingers[0]
                    val b = fingers[1]
                    val span = hypot(a.position.x - b.position.x, a.position.y - b.position.y)
                    val center = Offset(
                        (a.position.x + b.position.x) / 2f,
                        (a.position.y + b.position.y) / 2f
                    )
                    // 两点距离从 0 开始的那一帧不可信，等它拉开再算缩放
                    if (lastSpan > slop && span > slop) {
                        controller.applyTransform(
                            zoom = pinchZoom * (span / lastSpan),
                            offsetX = pinchX + (center.x - lastCenter.x),
                            offsetY = pinchY + (center.y - lastCenter.y),
                            viewWidth = viewWidth,
                            viewHeight = viewHeight
                        )
                        pinchZoom = controller.zoom
                        pinchX = controller.panX
                        pinchY = controller.panY
                    }
                    lastSpan = span
                    lastCenter = center
                    event.changes.forEach { it.consume() }
                    continue
                }

                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                // 两指过后剩下的单指动作一概不认，免得抬指时被读成单击/双击
                if (multi) {
                    if (!change.pressed) break
                    // 只剩一指时两点距离失真，清零；再凑够两指那一帧重新播种，避免缩放突跳
                    lastSpan = 0f
                    change.consume()
                    continue
                }

                if (!change.pressed) {
                    boostJob?.cancel()
                    boostJob = null
                    if (boosted[0]) {
                        // 松手立刻恢复原倍速，不进单击/双击判定
                        boosted[0] = false
                        controller.endBoost()
                    } else if (axis == null) {
                        val now = System.currentTimeMillis()
                        val isSecondTap = now - lastTapTime <= tapWindow &&
                            abs(change.position.x - lastTapX) < viewWidth * 0.18f
                        if (isSecondTap) {
                            pendingTap?.cancel()
                            pendingTap = null
                            lastTapTime = 0L
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            controller.doubleTapSeek(
                                if (change.position.x < viewWidth / 2f) -skipSeconds else skipSeconds
                            )
                        } else {
                            lastTapTime = now
                            lastTapX = change.position.x
                            pendingTap?.cancel()
                            pendingTap = tapScope.launch {
                                delay(tapWindow + 20)
                                controller.toggleControls()
                            }
                        }
                    } else if (axis == AXIS_SEEK) {
                        controller.showHud(null)
                        controller.onScrubEnd()
                    } else if (axis == AXIS_LEVEL) {
                        controller.showHud(null)
                    }
                    break
                }

                val dx = change.position.x - start.x
                val dy = change.position.y - start.y

                if (axis == null) {
                    if (hypot(dx, dy) < slop) continue
                    // 一旦真的拖起来了，长按就不成立了
                    stopBoost()
                    axis = when {
                        controller.zoomed -> AXIS_PAN
                        abs(dx) > abs(dy) -> AXIS_SEEK
                        else -> AXIS_LEVEL
                    }
                    when (axis) {
                        AXIS_LEVEL -> baseline =
                            if (onRightSide) volumeOf(context) else brightnessOf(activity)

                        AXIS_SEEK -> seekFrom = controller.positionMs
                        else -> {
                            panBaseX = controller.panX
                            panBaseY = controller.panY
                        }
                    }
                }

                when (axis) {
                    AXIS_LEVEL -> {
                        // raw 越界才震，代表「推到底了」；从 100% 起手往下拖不会误震
                        val raw = baseline - dy / viewHeight
                        val next = raw.coerceIn(0f, 1f)
                        if (!edgeFed && (raw <= 0f || raw >= 1f)) {
                            edgeFed = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        if (onRightSide) {
                            applyVolume(context, next)
                            controller.showHud(
                                Hud.Bar(volumeLabel, Icons.AutoMirrored.Filled.VolumeUp, next, end = true)
                            )
                        } else {
                            applyBrightness(activity, next)
                            controller.showHud(Hud.Bar(brightnessLabel, Icons.Filled.BrightnessHigh, next))
                        }
                    }

                    AXIS_PAN -> controller.applyTransform(
                        zoom = controller.zoom,
                        offsetX = panBaseX + dx,
                        offsetY = panBaseY + dy,
                        viewWidth = viewWidth,
                        viewHeight = viewHeight
                    )

                    else -> {
                        val duration = controller.durationMs
                        if (duration > 0) {
                            // 映射：整屏宽度 = 片长的 1/4，并夹在 30s ~ 240s。
                            // 整屏等于全片太粗（两小时的片子滑一下就是几分钟），
                            // 固定秒数又对短片不友好，所以取「四分之一屏宽」再夹上下限。
                            val span = (duration / 4L).coerceIn(SeekSpanMinMs, SeekSpanMaxMs)
                            val delta = ((dx / viewWidth) * span).toLong()
                            val target = (seekFrom + delta).coerceIn(0L, duration)
                            controller.onScrubStart()
                            controller.onScrub(target.toFloat() / duration)
                            controller.showHud(Hud.Seek(target, duration, target - seekFrom))
                        }
                    }
                }
                change.consume()
            }
            stopBoost()
        }
    }

    Box(gestureModifier)
}

private const val AXIS_SEEK = "seek"
private const val AXIS_LEVEL = "level"
private const val AXIS_PAN = "pan"
private const val AXIS_ZOOM = "zoom"

/** 横向拖动进度时整屏宽度对应的时长上下限。 */
private const val SeekSpanMinMs = 30_000L
private const val SeekSpanMaxMs = 240_000L

private fun brightnessOf(activity: Activity): Float {
    val attr = runCatching { activity.window.attributes.screenBrightness }.getOrNull() ?: -1f
    if (attr in 0f..1f) return attr
    return runCatching {
        Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS).toFloat() / 255f
    }.getOrDefault(0.5f)
}

private fun applyBrightness(activity: Activity, value: Float) {
    runCatching {
        activity.window.attributes = activity.window.attributes.apply { screenBrightness = value }
    }
}

private fun volumeOf(context: Context): Float {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0.5f
    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    return if (max <= 0) 0.5f else audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
}

private fun applyVolume(context: Context, value: Float) {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    if (max <= 0) return
    val target = (value * max).toInt().coerceIn(0, max)
    runCatching {
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != target) {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
    }
}

/* ================================================================ 控制层 */

/**
 * 控制层常驻组合，靠 alpha / 位移动画表现显隐：
 * 上下两段渐变遮罩整体淡入淡出，顶栏与底栏各自带方向滑动。
 */
@Composable
fun ControlsLayer(
    controller: PlayerUiController,
    mediaCount: Int,
    casting: Boolean,
    onBack: () -> Unit,
    onPictureInPicture: () -> Unit,
    onCast: () -> Unit,
    subtitleStyleCustom: Boolean = false,
    modifier: Modifier = Modifier
) {
    val visible = controller.controlsVisible
    val dim by animateFloatAsState(
        targetValue = if (visible) ScrimAlpha else 0f,
        animationSpec = if (visible) LumenMotion.enter<Float>() else LumenMotion.exit<Float>(),
        label = "scrim"
    )
    // 横屏竖向空间小，底栏整体收一档，避免三排控件盖住大半画面
    val compact = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp() < 480.dp
    }
    val topInset = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .asPaddingValues()
        .calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier.fillMaxSize()) {
        // 上下双向渐层：中段完全不压黑，只在顶/底各自的三分之一里收光
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .fillMaxHeight(ScrimTopFraction)
                .alpha(dim)
                .background(TopScrimBrush)
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(ScrimBottomFraction)
                .alpha(dim)
                .background(BottomScrimBrush)
        )

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(LumenMotion.enter<Float>()) +
                slideInVertically(LumenMotion.enter<IntOffset>()) { -it },
            exit = fadeOut(LumenMotion.exit<Float>()) +
                slideOutVertically(LumenMotion.exit<IntOffset>()) { -it },
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
        ) {
            TopBar(
                controller = controller,
                topInset = topInset,
                casting = casting,
                onBack = onBack,
                onPictureInPicture = onPictureInPicture,
                onCast = onCast
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(LumenMotion.enter<Float>()) +
                slideInVertically(LumenMotion.enter<IntOffset>()) { it },
            exit = fadeOut(LumenMotion.exit<Float>()) +
                slideOutVertically(LumenMotion.exit<IntOffset>()) { it },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
        ) {
            BottomBar(
                controller = controller,
                mediaCount = mediaCount,
                compact = compact,
                bottomInset = bottomInset,
                subtitleStyleCustom = subtitleStyleCustom
            )
        }
    }
}

@Composable
private fun TopBar(
    controller: PlayerUiController,
    topInset: Dp,
    casting: Boolean,
    onBack: () -> Unit,
    onPictureInPicture: () -> Unit,
    onCast: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = LumenSpacing.l)
            .padding(
                top = topInset + if (topInset == 0.dp) LumenSpacing.l else 0.dp,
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
            controller.title,
            style = MaterialTheme.typography.titleMedium,
            color = PlayerPalette.control,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = LumenSpacing.m, end = LumenSpacing.s)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircleAction(
                icon = if (casting) Icons.Filled.CastConnected else Icons.Filled.Cast,
                contentDescription = stringResource(R.string.cast),
                onClick = onCast,
                accented = casting
            )
            CircleAction(
                icon = Icons.Filled.PictureInPictureAlt,
                contentDescription = stringResource(R.string.pip),
                onClick = onPictureInPicture
            )
            CircleAction(
                icon = if (controller.locked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                contentDescription = stringResource(R.string.lock),
                onClick = { controller.toggleLock() }
            )
        }
    }
}

@Composable
internal fun CircleAction(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    accented: Boolean = false
) {
    val background = if (accented) PlayerPalette.accent else PlayerPalette.buttonBackground
    val tint = if (accented) Color(0xFF0A1B35) else PlayerPalette.control
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * 底栏第一层：上一个 / 播放暂停 / 下一个。
 * 快进快退交给屏幕左右半屏的双击手势，这里不再放跳转按钮。
 */
@Composable
private fun TransportRow(
    controller: PlayerUiController,
    mediaCount: Int,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val multiple = mediaCount > 1
    val side = if (compact) 44.dp else 52.dp
    val sideIcon = if (compact) 22.dp else 27.dp
    val gap = if (compact) 24.dp else 34.dp
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(if (multiple) gap else 0.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (multiple) {
            CircleAction(
                icon = Icons.Filled.SkipPrevious,
                contentDescription = stringResource(R.string.previous_video),
                onClick = { controller.previous() },
                size = side,
                iconSize = sideIcon
            )
        }
        PlayButton(controller, compact)
        if (multiple) {
            CircleAction(
                icon = Icons.Filled.SkipNext,
                contentDescription = stringResource(R.string.next_video),
                onClick = { controller.next() },
                size = side,
                iconSize = sideIcon
            )
        }
    }
}

@Composable
private fun PlayButton(controller: PlayerUiController, compact: Boolean) {
    val box = if (compact) 56.dp else 68.dp
    val glyph = if (compact) 28.dp else 34.dp
    if (controller.isBuffering) {
        // 与控制条同一时刻消失，避免和全屏那枚加载圈重复
        Box(Modifier.size(box), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                color = PlayerPalette.control,
                strokeWidth = 4.dp,
                modifier = Modifier.size(box - 12.dp)
            )
        }
    } else {
        val radius by animateDpAsState(
            targetValue = if (controller.isPlaying) box / 2 else if (compact) 18.dp else 22.dp,
            animationSpec = LumenMotion.snappy<Dp>(),
            label = "playShape"
        )
        Box(
            Modifier
                .size(box)
                .clip(RoundedCornerShape(radius))
                .background(PlayerPalette.buttonBackground)
                .clickable { controller.togglePlayPause() },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = controller.isPlaying,
                transitionSpec = {
                    (fadeIn(LumenMotion.enter<Float>()) + scaleIn(LumenMotion.enter<Float>(), 0.85f))
                        .togetherWith(
                            fadeOut(LumenMotion.exit<Float>()) + scaleOut(LumenMotion.exit<Float>(), 0.85f)
                        )
                },
                label = "playIcon"
            ) { playing ->
                Icon(
                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                    tint = PlayerPalette.control,
                    modifier = Modifier.size(glyph)
                )
            }
        }
    }
}

/* ================================================================ 底栏 */

@Composable
private fun BottomBar(
    controller: PlayerUiController,
    mediaCount: Int,
    compact: Boolean,
    bottomInset: Dp,
    subtitleStyleCustom: Boolean
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = bottomInset + if (compact) LumenSpacing.xs else LumenSpacing.s)
    ) {
        // 两层：先排控件（上一个 / 播放 / 下一个），再排进度与角标
        val transport = if (compact) 56.dp else 68.dp
        TransportRow(
            controller = controller,
            mediaCount = mediaCount,
            compact = compact,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (compact) 2.dp else LumenSpacing.xs)
        )
        SeekSection(
            controller = controller,
            compact = compact,
            lift = transport + if (compact) 2.dp else LumenSpacing.xs,
            modifier = Modifier.fillMaxWidth()
        )
        ChipRow(
            controller = controller,
            mediaCount = mediaCount,
            subtitleStyleCustom = subtitleStyleCustom,
            modifier = Modifier.fillMaxWidth().padding(top = if (compact) 0.dp else LumenSpacing.xs)
        )
    }
}

@Composable
private fun ChipRow(
    controller: PlayerUiController,
    mediaCount: Int,
    subtitleStyleCustom: Boolean,
    modifier: Modifier = Modifier
) {
    // 六个 chip 在横屏小屏上会超出宽度，改成横向可滚动，不换行也不挤压
    Row(
        modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = LumenSpacing.l),
        horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActionChip(
            icon = Icons.Filled.Speed,
            label = if (controller.speed == 1f) stringResource(R.string.speed)
            else "${trimSpeed(controller.speed)}x",
            active = controller.panel == Panel.SPEED || controller.speed != 1f,
            onClick = { controller.openPanel(Panel.SPEED) }
        )
        ActionChip(
            icon = Icons.Filled.Subtitles,
            label = stringResource(R.string.subtitles),
            active = controller.panel == Panel.SUBTITLE,
            onClick = { controller.openPanel(Panel.SUBTITLE) }
        )
        ActionChip(
            icon = Icons.Filled.MusicNote,
            label = stringResource(R.string.audio_track),
            active = controller.panel == Panel.AUDIO,
            onClick = { controller.openPanel(Panel.AUDIO) }
        )
        // 只有一个文件时没有「集」可选，这时候摆出来只是颗点了没反应的按钮
        if (mediaCount > 1) {
            ActionChip(
                icon = Icons.Filled.PlaylistPlay,
                label = stringResource(R.string.panel_queue),
                active = controller.panel == Panel.QUEUE,
                onClick = { controller.openPanel(Panel.QUEUE) }
            )
        }
        ActionChip(
            icon = Icons.Filled.FormatSize,
            label = stringResource(R.string.subtitle_style),
            active = controller.panel == Panel.SUBTITLE_STYLE || subtitleStyleCustom,
            onClick = { controller.openPanel(Panel.SUBTITLE_STYLE) }
        )
        ActionChip(
            icon = Icons.Filled.AspectRatio,
            label = stringResource(scaleLabel(controller.scaleMode)),
            active = controller.panel == Panel.SCALE || controller.scaleMode != ScaleMode.FIT,
            onClick = { controller.openPanel(Panel.SCALE) }
        )
        // 放大态才出现，否则这颗按钮没有意义还占位
        if (controller.zoomed) {
            ActionChip(
                icon = Icons.Filled.Replay,
                label = stringResource(R.string.zoom_reset),
                active = true,
                onClick = { controller.resetTransform() }
            )
        }
    }
}

private fun scaleLabel(mode: ScaleMode): Int = when (mode) {
    ScaleMode.FIT -> R.string.scale_fit
    ScaleMode.ZOOM -> R.string.scale_zoom
    ScaleMode.FILL -> R.string.scale_fill
    ScaleMode.ASPECT_16_9 -> R.string.scale_169
    ScaleMode.ASPECT_4_3 -> R.string.scale_43
}

/**
 * 未启用是半透明暗胶囊，启用换成 M3 的 secondaryContainer 胶囊。
 * 之前用 accent 半透明叠在黑底上，开没开全凭那点白，扫一眼分不出来；
 * 容器色是一块实心浅色面，配 onSecondaryContainer 的字，状态一眼可读。
 */
@Composable
internal fun ActionChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (active) scheme.secondaryContainer else PlayerPalette.buttonBackground,
        animationSpec = LumenMotion.snappy<Color>(),
        label = "chipContainer"
    )
    val content by animateColorAsState(
        targetValue = if (active) scheme.onSecondaryContainer else PlayerPalette.control,
        animationSpec = LumenMotion.snappy<Color>(),
        label = "chipContent"
    )
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.m, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
            color = content,
            maxLines = 1
        )
    }
}

/* ================================================================ 进度条 */

@Composable
private fun SeekSection(
    controller: PlayerUiController,
    compact: Boolean,
    lift: Dp,
    modifier: Modifier = Modifier
) {
    val total = controller.durationMs
    val fraction = if (total > 0) controller.positionMs.toFloat() / total else 0f
    val density = LocalDensity.current
    val rowHeight = if (compact) 44.dp else 56.dp
    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }
    val sideInset = with(density) { LumenSpacing.l.toPx() }
    val timeWidth = with(density) { 60.dp.toPx() }
    val gap = with(density) { LumenSpacing.s.toPx() }
    val barStart = sideInset + timeWidth + gap
    val barWidth = (rowSize.width - sideInset * 2f - timeWidth * 2f - gap * 2f).coerceAtLeast(0f)
    val thumbX = barStart + fraction.coerceIn(0f, 1f) * barWidth

    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(rowHeight)
                .onSizeChanged { rowSize = it }
                .padding(horizontal = LumenSpacing.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s)
        ) {
            TimeText(Format.time(controller.positionMs))
            SeekBar(
                fraction = fraction,
                buffered = if (total > 0) controller.bufferedMs.toFloat() / total else 0f,
                expanded = controller.scrubbing,
                height = rowHeight,
                onStart = { controller.onScrubStart() },
                onScrub = { controller.onScrub(it) },
                onEnd = { controller.onScrubEnd() },
                modifier = Modifier.weight(1f)
            )
            TimeText(Format.time(total))
        }

        AnimatedVisibility(
            visible = controller.scrubbing,
            enter = fadeIn(LumenMotion.enter<Float>()),
            exit = fadeOut(LumenMotion.exit<Float>()),
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset {
                    val x = (thumbX - pillSize.width / 2f)
                        .coerceIn(0f, (rowSize.width - pillSize.width).toFloat().coerceAtLeast(0f))
                    val rise = pillSize.height + with(density) { (lift + LumenSpacing.s).toPx() }.toInt()
                    IntOffset(x.toInt(), -rise)
                }
        ) {
            DragPreview(
                controller = controller,
                modifier = Modifier.onSizeChanged { pillSize = it }
            )
        }
    }
}

@Composable
private fun TimeText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = PlayerPalette.control,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier.width(60.dp)
    )
}

@Composable
private fun DragPreview(controller: PlayerUiController, modifier: Modifier = Modifier) {
    val total = controller.durationMs
    val label = if (total > 0) {
        "${Format.time(controller.positionMs)}  ${Format.signed(controller.positionMs - controller.scrubFromMs)}"
    } else {
        Format.time(controller.positionMs)
    }
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = PlayerPalette.control,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xB3000000))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

@Composable
private fun SeekBar(
    fraction: Float,
    buffered: Float,
    expanded: Boolean,
    height: Dp,
    onStart: () -> Unit,
    onScrub: (Float) -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trackHeight by animateDpAsState(
        targetValue = if (expanded) 7.dp else 4.dp,
        animationSpec = LumenMotion.snappy<Dp>(),
        label = "trackHeight"
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (expanded) height * 0.36f else height * 0.32f,
        animationSpec = LumenMotion.snappy<Dp>(),
        label = "thumbHeight"
    )
    val clamped = fraction.coerceIn(0f, 1f)
    val bufferedFraction = buffered.coerceIn(0f, 1f)

    Box(
        modifier
            .height(height)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onStart()
                    onScrub((down.position.x / size.width).coerceIn(0f, 1f))
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val value = (change.position.x / size.width).coerceIn(0f, 1f)
                        if (change.pressed) {
                            onScrub(value)
                            change.consume()
                        } else {
                            onScrub(value)
                            onEnd()
                            break
                        }
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val track = trackHeight.toPx()
            val radius = CornerRadius(track / 2f, track / 2f)
            val thumbWidth = 4.dp.toPx()
            val thumbTop = centerY - thumbHeight.toPx() / 2f
            val thumbBottom = centerY + thumbHeight.toPx() / 2f
            val thumbRadius = CornerRadius(thumbWidth / 2f, thumbWidth / 2f)
            val gap = 6.dp.toPx()
            val x = size.width * clamped
            val leftEnd = (x - gap - thumbWidth / 2f).coerceAtLeast(0f)
            val rightStart = (x + gap + thumbWidth / 2f).coerceAtMost(size.width)
            val bufferedEnd = size.width * bufferedFraction

            fun segment(color: Color, from: Float, to: Float) {
                if (to - from > 0.5f) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(from, centerY - track / 2f),
                        size = Size(to - from, track),
                        cornerRadius = radius
                    )
                }
            }

            segment(PlayerPalette.track, 0f, leftEnd)
            segment(PlayerPalette.track, rightStart, size.width)
            segment(PlayerPalette.buffered, rightStart, bufferedEnd)
            segment(PlayerPalette.accent, 0f, leftEnd)
            drawRoundRect(
                color = PlayerPalette.control,
                topLeft = Offset(x - thumbWidth / 2f, thumbTop),
                size = Size(thumbWidth, thumbBottom - thumbTop),
                cornerRadius = thumbRadius
            )
        }
    }
}

/* ================================================================ HUD */

@Composable
fun HudOverlay(controller: PlayerUiController, modifier: Modifier = Modifier) {
    val bar = controller.hud as? Hud.Bar
    val seek = controller.hud as? Hud.Seek
    val tap = controller.doubleTap

    Box(modifier) {
        AnimatedVisibility(
            visible = bar != null,
            enter = fadeIn(LumenMotion.enter<Float>()) + scaleIn(LumenMotion.enter<Float>(), 0.92f),
            exit = fadeOut(LumenMotion.exit<Float>()) + scaleOut(LumenMotion.exit<Float>(), 0.92f),
            modifier = Modifier.align(
                if (bar?.end == true) Alignment.CenterEnd else Alignment.CenterStart
            )
        ) {
            val state = bar
            if (state != null) VerticalHud(state)
        }

        // 横向拖动进度：中央浮层，不依赖控制条显隐，拖动过程只报数不 seek
        AnimatedVisibility(
            visible = seek != null,
            enter = fadeIn(LumenMotion.enter<Float>()) + scaleIn(LumenMotion.enter<Float>(), 0.94f),
            exit = fadeOut(LumenMotion.exit<Float>()) + scaleOut(LumenMotion.exit<Float>(), 0.94f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            val state = seek
            if (state != null) SeekDragCard(state)
        }

        AnimatedVisibility(
            visible = tap != null,
            enter = fadeIn(LumenMotion.enter<Float>()),
            exit = fadeOut(LumenMotion.exit<Float>()),
            modifier = Modifier.matchParentSize()
        ) {
            val state = tap
            if (state != null) DoubleTapHud(state)
        }
    }
}

/** `+0:35 / 12:04 / 48:10` 三段式：目标时间为主，偏移与总时长为辅。 */
@Composable
private fun SeekDragCard(seek: Hud.Seek) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(PlayerPalette.pill)
            .padding(horizontal = LumenSpacing.xl, vertical = LumenSpacing.m)
    ) {
        Text(
            Format.signed(seek.deltaMs),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = PlayerPalette.accent
        )
        Text(
            "${Format.time(seek.targetMs)} / ${Format.time(seek.totalMs)}",
            style = MaterialTheme.typography.labelLarge,
            color = PlayerPalette.control
        )
        Text(
            stringResource(R.string.seek_drag_hint),
            style = MaterialTheme.typography.labelSmall,
            color = PlayerPalette.controlDim
        )
    }
}

@Composable
private fun VerticalHud(bar: Hud.Bar) {
    val value by animateFloatAsState(
        targetValue = bar.value.coerceIn(0f, 1f),
        animationSpec = LumenMotion.snappy<Float>(),
        label = "hudValue"
    )
    Column(
        Modifier
            .padding(
                start = if (bar.end) 0.dp else LumenSpacing.xl,
                end = if (bar.end) LumenSpacing.xl else 0.dp
            )
            .width(44.dp)
            .height(190.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(PlayerPalette.pill)
            .padding(vertical = LumenSpacing.m),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(LumenSpacing.s)
    ) {
        Text(
            "${(bar.value * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = PlayerPalette.control
        )
        Box(Modifier.weight(1f).width(4.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val middle = size.width / 2f
                drawLine(
                    color = PlayerPalette.track,
                    start = Offset(middle, size.height),
                    end = Offset(middle, 0f),
                    strokeWidth = size.width,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = PlayerPalette.accent,
                    start = Offset(middle, size.height),
                    end = Offset(middle, size.height * (1f - value)),
                    strokeWidth = size.width,
                    cap = StrokeCap.Round
                )
            }
        }
        Icon(
            bar.icon,
            contentDescription = bar.title,
            tint = PlayerPalette.control,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun DoubleTapHud(tap: DoubleTap) {
    val shape = remember(tap.forward) { DoubleTapArc(tap.forward) }
    Box(Modifier.fillMaxSize()) {
        // 底色单独一层，箭头和秒数不会被半圆裁掉
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .background(PlayerPalette.doubleTapArc)
        )
        // 水波纹只是描边，不铺面，压在画面上不会让整层变实
        DoubleTapRipples(tap.forward)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(LumenSpacing.xs),
            modifier = Modifier
                .align(if (tap.forward) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = LumenSpacing.m)
        ) {
            key(tap.burst) {
                Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    repeat(ChevronSteps) { index -> Chevron(index, tap.forward) }
                }
            }
            Text(
                Format.signed(tap.millis),
                style = MaterialTheme.typography.labelMedium,
                color = PlayerPalette.control
            )
        }
    }
}

/** 三个箭头按 150ms 阶梯依次点亮。 */
@Composable
private fun Chevron(index: Int, forward: Boolean) {
    var lit by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { lit = true }
    val alpha by animateFloatAsState(
        targetValue = if (lit) 1f else 0.35f,
        animationSpec = tween(ChevronStepMs, delayMillis = index * ChevronStepMs),
        label = "chevron"
    )
    Icon(
        if (forward) Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft,
        contentDescription = null,
        tint = PlayerPalette.control.copy(alpha = alpha),
        modifier = Modifier.size(16.dp)
    )
}

/**
 * 双击一侧的扩散波纹。
 * 圆心放在半圆的圆心上，半径从弧线往外推并同步淡出，两道错开半拍，
 * 看起来就是「水波从边缘荡进来」。只用描边 + 低 alpha，绝不整屏铺色。
 */
@Composable
private fun DoubleTapRipples(forward: Boolean) {
    val transition = rememberInfiniteTransition(label = "doubleTapRipple")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(RippleMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "doubleTapRipplePhase"
    )
    Canvas(Modifier.fillMaxSize()) {
        val radius = min(size.width, size.height) * ArcRadiusFactor
        val edge = if (forward) size.width else 0f
        val center = Offset(edge, size.height / 2f)
        val stroke = 1.5.dp.toPx()
        repeat(2) { index ->
            val t = (phase + index * 0.5f) % 1f
            drawCircle(
                color = PlayerPalette.control.copy(alpha = (1f - t) * 0.32f),
                radius = radius * (0.62f + t),
                center = center,
                style = Stroke(width = stroke)
            )
        }
    }
}

/** 被点击一侧的半圆：直边贴在屏幕边缘，半径取短边的 [ArcRadiusFactor]。 */
private class DoubleTapArc(private val forward: Boolean) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val radius = min(size.width, size.height) * ArcRadiusFactor
        val cy = size.height / 2f
        val edge = if (forward) size.width else 0f
        val oval = Rect(
            left = edge - radius,
            top = cy - radius,
            right = edge + radius,
            bottom = cy + radius
        )
        return Outline.Generic(
            Path().apply {
                moveTo(edge, cy - radius)
                // 右侧往回转 180°，左侧正转 180°，各自留下贴边的那半个圆
                arcTo(oval, -90f, if (forward) -180f else 180f, forceMoveTo = false)
                close()
            }
        )
    }
}

/* ================================================================ 面板 */

@Composable
internal fun PanelScaffold(
    landscape: Boolean,
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val shape = if (landscape) {
        RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
    } else {
        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    }
    Surface(modifier = modifier, shape = shape, color = PlayerPalette.panelSurface) {
        Column(Modifier.padding(bottom = bottomInset + LumenSpacing.l)) {
            if (!landscape) {
                Box(Modifier.fillMaxWidth().padding(top = LumenSpacing.m), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0x4DFFFFFF))
                    )
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = LumenSpacing.l,
                        end = LumenSpacing.xs,
                        top = LumenSpacing.m,
                        bottom = LumenSpacing.xs
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    color = PlayerPalette.control,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                CircleAction(Icons.Filled.Close, stringResource(R.string.close), onClick = onDismiss)
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeedPanel(controller: PlayerUiController, landscape: Boolean, modifier: Modifier = Modifier) {
    PanelScaffold(
        landscape = landscape,
        title = stringResource(R.string.speed),
        onDismiss = { controller.closePanel() },
        modifier = modifier
    ) {
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(start = LumenSpacing.l, end = LumenSpacing.xl, top = LumenSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s),
            verticalArrangement = Arrangement.spacedBy(LumenSpacing.s)
        ) {
            PlayerUiController.SPEED_OPTIONS.forEach { value ->
                val selected = abs(controller.speed - value) < 0.01f
                OptionPill(
                    label = "${trimSpeed(value)}x",
                    selected = selected,
                    onClick = { controller.changeSpeed(value) }
                )
            }
        }
    }
}

/** 画面比例：五种放法一次摊开，比原来只能循环更直接，也让 16:9 / 4:3 露出来。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScalePanel(controller: PlayerUiController, landscape: Boolean, modifier: Modifier = Modifier) {
    val options = listOf(
        ScaleMode.FIT,
        ScaleMode.ZOOM,
        ScaleMode.FILL,
        ScaleMode.ASPECT_16_9,
        ScaleMode.ASPECT_4_3
    )
    PanelScaffold(
        landscape = landscape,
        title = stringResource(R.string.scale_mode),
        onDismiss = { controller.closePanel() },
        modifier = modifier
    ) {
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(start = LumenSpacing.l, end = LumenSpacing.xl, top = LumenSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s),
            verticalArrangement = Arrangement.spacedBy(LumenSpacing.s)
        ) {
            options.forEach { mode ->
                OptionPill(
                    label = stringResource(scaleLabel(mode)),
                    selected = controller.scaleMode == mode,
                    onClick = { controller.chooseScaleMode(mode) }
                )
            }
        }
        // 捏合放大是独立于比例的一层，顺手给一句提示，省得用户不知道能拖
        Text(
            stringResource(R.string.zoom_gesture_hint),
            style = MaterialTheme.typography.bodySmall,
            color = PlayerPalette.controlDim,
            modifier = Modifier.padding(start = LumenSpacing.l, end = LumenSpacing.l, top = LumenSpacing.m)
        )
    }
}

/**
 * 面板里的纯文字选项胶囊。
 * 选中态与 ChipRow 共用一套语言：secondaryContainer 实心底 + onSecondaryContainer 字。
 */
@Composable
internal fun OptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (selected) scheme.secondaryContainer else PlayerPalette.buttonBackground,
        animationSpec = LumenMotion.snappy<Color>(),
        label = "pillContainer"
    )
    val content by animateColorAsState(
        targetValue = if (selected) scheme.onSecondaryContainer else PlayerPalette.control,
        animationSpec = LumenMotion.snappy<Color>(),
        label = "pillContent"
    )
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = content,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.l, vertical = LumenSpacing.s)
    )
}

@Composable
fun TrackPanel(
    controller: PlayerUiController,
    panel: Panel,
    landscape: Boolean,
    modifier: Modifier = Modifier
) {
    val groups = when (panel) {
        Panel.SUBTITLE -> controller.textGroups()
        Panel.AUDIO -> controller.audioGroups()
        else -> emptyList()
    }
    val title = stringResource(if (panel == Panel.SUBTITLE) R.string.subtitles else R.string.audio_track)
    val trackType = if (panel == Panel.SUBTITLE) C.TRACK_TYPE_TEXT else C.TRACK_TYPE_AUDIO

    PanelScaffold(
        landscape = landscape,
        title = title,
        onDismiss = { controller.closePanel() },
        modifier = modifier
    ) {
        if (panel == Panel.SUBTITLE) {
            TrackRow(
                title = stringResource(R.string.subtitles_off),
                subtitle = null,
                selected = controller.subtitlesDisabled(),
                onClick = { controller.selectTrack(trackType, null) }
            )
        }

        if (groups.isEmpty()) {
            Text(
                stringResource(R.string.track_none),
                style = MaterialTheme.typography.labelMedium,
                color = PlayerPalette.controlDim,
                modifier = Modifier.padding(
                    start = LumenSpacing.l,
                    end = LumenSpacing.l,
                    top = LumenSpacing.xs,
                    bottom = LumenSpacing.m
                )
            )
        } else {
            // tracksVersion 变化说明轨道被切过，整列需要重建
            key(controller.tracksVersion, panel) {
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (landscape) 280.dp else 260.dp)
                ) {
                    items(groups.withIndex().toList()) { (index, group) ->
                        TrackRow(
                            title = trackTitle(group, index, title),
                            subtitle = trackSubtitle(group, panel),
                            selected = controller.isTrackSelected(group),
                            onClick = { controller.selectTrack(trackType, group) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.l, vertical = LumenSpacing.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (selected) PlayerPalette.accent else PlayerPalette.control,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    color = PlayerPalette.controlDim,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = PlayerPalette.accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun trackTitle(group: Tracks.Group, index: Int, fallback: String): String {
    val format = group.getTrackFormat(0)
    val label = runCatching { format.label?.toString() }.getOrNull()?.takeIf { it.isNotBlank() }
    val language = format.language?.takeIf { it.isNotBlank() }
    return label ?: language?.uppercase() ?: "$fallback ${index + 1}"
}

/** 副标题只放语言、采样率这类中立信息，不需要新词条。 */
private fun trackSubtitle(group: Tracks.Group, panel: Panel): String? {
    val format = group.getTrackFormat(0)
    val language = format.language?.takeIf { it.isNotBlank() }?.uppercase()
    val parts = when (panel) {
        Panel.AUDIO -> listOfNotNull(
            language,
            if (format.sampleRate > 0) "${format.sampleRate / 1000} kHz" else null,
            if (format.channelCount > 0) "${format.channelCount} ch" else null
        )

        else -> listOfNotNull(language.takeIf { it != format.label?.toString()?.uppercase() })
    }
    return parts.joinToString(" · ").takeIf { it.isNotBlank() }
}

/**
 * 选集面板。
 *
 * 换集走 Player.seekToDefaultPosition：播放器进页面时就建好单了，
 * 这里只要把指针挪过去。重建队列反而会把进度记忆、字幕偏移那套按集记账的状态打断。
 */
@Composable
fun QueuePanel(
    videos: List<VideoItem>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    landscape: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    PanelScaffold(
        landscape = landscape,
        title = stringResource(R.string.panel_queue),
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        // 面板整体是个按内容收高的 Column，weight(fill = false) = 「有多少剩余空间就用多少」：
        // 集数少就贴着内容收，集数多到自己滚动，不会把底部留白顶掉。
        val first = currentIndex.coerceIn(0, (videos.size - 1).coerceAtLeast(0))
        LazyColumn(
            state = rememberLazyListState(initialFirstVisibleItemIndex = first),
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .padding(horizontal = LumenSpacing.m, vertical = LumenSpacing.xs)
        ) {
            // 队列不会中途重排，但同一集重进播放页时 id 才是稳定标识
            itemsIndexed(videos, key = { _, video -> video.id }) { index, video ->
                QueueRow(
                    video = video,
                    number = index + 1,
                    current = index == currentIndex,
                    onClick = { onSelect(index) }
                )
            }
        }
    }
}

@Composable
private fun QueueRow(
    video: VideoItem,
    number: Int,
    current: Boolean,
    onClick: () -> Unit
) {
    val fill by animateColorAsState(
        targetValue = if (current) PlayerPalette.accent.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = LumenMotion.snappy<Color>(),
        label = "queueRowFill"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(fill)
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.m, vertical = LumenSpacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "$number",
            color = if (current) PlayerPalette.accent else PlayerPalette.controlDim,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(28.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                video.displayName,
                color = if (current) PlayerPalette.accent else PlayerPalette.control,
                fontSize = 15.sp,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(
                stringResource(R.string.now_playing).takeIf { current },
                Format.duration(video.durationMs / 1000).takeIf { it.isNotEmpty() },
                if (video.sizeBytes > 0) Format.size(video.sizeBytes) else null
            )
            Text(
                meta.joinToString(" · "),
                color = if (current) PlayerPalette.accent.copy(alpha = 0.85f) else PlayerPalette.controlDim,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun trimSpeed(speed: Float): String =
    speed.toString().trimEnd('0').trimEnd('.')

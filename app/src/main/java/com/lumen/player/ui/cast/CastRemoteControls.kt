package com.lumen.player.ui.cast

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumen.player.R
import com.lumen.player.ui.player.CircleAction
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.ui.theme.PlayerPalette
import com.lumen.player.util.Format
import kotlin.math.roundToLong

/**
 * 大屏遥控：设备名 + 连接状态灯、可拖动的进度条、播放/跳转/停止、大号音量加减、
 * 切回本机播放，以及异常断连时的一键重连。
 *
 * 进度数值只来自 [CastManager] 的轮询，这里不碰网络：拖动期间预览值由本版面持有，
 * 同时请状态机冻住轮询回写，松手才发一次 seek——SOAP 一问一答要几百毫秒，
 * 按住不动时每帧发一次会把接收端刷死，也会被下一拍的回声抽回去。
 */
@Composable
internal fun CastRemoteControls(
    cast: CastManager,
    onDisconnect: () -> Unit
) {
    val label = castLabel()
    val status = remoteStatus(cast)
    val total = cast.durationMs
    // 拖动的预览值只活在这里：松手就交还给轮询驱动的真实进度
    var dragging by remember { mutableStateOf(false) }
    var preview by remember { mutableFloatStateOf(0f) }
    val seekable = cast.phase == CastManager.Phase.Casting && total > 0L
    val liveFraction = if (total > 0L) (cast.positionMs.toFloat() / total).coerceIn(0f, 1f) else 0f
    val shownFraction = if (dragging) preview else liveFraction
    val shownMs = if (dragging) (preview * total).roundToLong() else cast.positionMs

    Column(
        Modifier
            // 竖屏面板高度按内容撑开，遥控版面比原来的设备列表高不少，小屏留个滚动余地
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LumenSpacing.l)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusLight(status)
            Text(
                status.text(cast),
                style = label,
                color = status.tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = LumenSpacing.s)
            )
            if (cast.message != null) {
                // 失联原因跟在状态后面，别让「电视端无响应」凭空冒出来
                Text(
                    cast.message.orEmpty(),
                    style = label,
                    color = PlayerPalette.controlDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = LumenSpacing.s)
                )
            }
        }

        Text(
            cast.deviceName.ifBlank { stringResource(R.string.cast_remote_title) },
            color = PlayerPalette.control,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = LumenSpacing.s)
        )
        if (cast.castTitle.isNotBlank()) {
            Text(
                cast.castTitle,
                style = label,
                color = PlayerPalette.controlDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // 画面和声音已经不在手机上了，这句话得留在遥控器里，不然用户会以为本机卡住
        Text(
            stringResource(R.string.cast_local_paused),
            style = label,
            color = PlayerPalette.controlDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = LumenSpacing.xs)
        )

        RemoteSeekBar(
            fraction = shownFraction,
            dragging = dragging,
            seekable = seekable,
            modifier = Modifier.padding(top = LumenSpacing.m),
            onStart = {
                cast.beginScrub()
                preview = liveFraction
                dragging = true
            },
            onDrag = { preview = it },
            onEnd = {
                dragging = false
                cast.endScrub((preview * total).roundToLong())
            },
            onCancel = {
                dragging = false
                // 手势被抢走（滚动、断开）时不补 seek，只把轮询解冻
                cast.endScrub(null)
            }
        )

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                Format.time(shownMs),
                style = label,
                color = if (dragging) PlayerPalette.accent else PlayerPalette.control,
                maxLines = 1
            )
            Box(Modifier.weight(1f))
            Text(
                if (total > 0L) Format.time(total) else "--:--",
                style = label,
                color = PlayerPalette.controlDim,
                maxLines = 1
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = LumenSpacing.s),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val step = cast.seekStepMs
            CircleAction(
                icon = Icons.Filled.FastRewind,
                contentDescription = Format.signed(-step),
                onClick = { cast.seekBy(-step) },
                size = 52.dp,
                iconSize = 26.dp
            )
            CircleAction(
                icon = if (cast.remotePlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (cast.remotePlaying) R.string.pause else R.string.play),
                onClick = { cast.togglePlay() },
                size = 72.dp,
                iconSize = 36.dp,
                accented = true
            )
            CircleAction(
                icon = Icons.Filled.FastForward,
                contentDescription = Format.signed(step),
                onClick = { cast.seekBy(step) },
                size = 52.dp,
                iconSize = 26.dp
            )
            CircleAction(
                icon = Icons.Filled.Stop,
                contentDescription = stringResource(R.string.cast_stop),
                onClick = { cast.stopRemote() },
                size = 52.dp,
                iconSize = 24.dp
            )
        }

        VolumeRow(cast, label)

        // 控制指令没落地时明说，别让用户对着一个默默弹回来的图标猜
        cast.controlNote?.let {
            Text(
                it,
                style = label,
                color = PlayerPalette.warn,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = LumenSpacing.xs)
            )
        }

        // 单条指令没落地还不至于要重连，得是状态机真的报了失联原因才给这个入口，
        // 否则投屏中点个失败按钮，既重连不了（还在 Casting）又白占一行
        if (cast.message != null) {
            ReconnectAction(cast, emphasized = true)
        }

        PanelAction(
            label = stringResource(R.string.cast_back_local),
            emphasized = true,
            icon = Icons.Filled.PhoneAndroid,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = LumenSpacing.s),
            // 交还本机这件事由播放页统一处理（要先读远端进度再断开）
            onClick = onDisconnect
        )
    }
}

/** 电视音量：大号的加/减按钮，步长走状态机，音量未知时不显示数字。 */
@Composable
private fun VolumeRow(cast: CastManager, label: TextStyle) {
    val percent = cast.volume
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = LumenSpacing.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.cast_volume),
            style = label,
            color = PlayerPalette.controlDim,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        CircleAction(
            icon = Icons.Filled.VolumeDown,
            contentDescription = stringResource(R.string.cast_volume_down),
            onClick = { cast.stepVolume(-CastManager.VOLUME_STEP) },
            size = 52.dp,
            iconSize = 26.dp
        )
        // volume == -1 是「问不到」，不是 0%，宁可不显示也不给个假数字
        Text(
            if (percent >= 0) "$percent%" else "--",
            style = label.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            color = if (percent >= 0) PlayerPalette.control else PlayerPalette.controlDim,
            maxLines = 1,
            modifier = Modifier
                .width(58.dp)
                .padding(horizontal = LumenSpacing.s)
        )
        CircleAction(
            icon = Icons.Filled.VolumeUp,
            contentDescription = stringResource(R.string.cast_volume_up),
            onClick = { cast.stepVolume(CastManager.VOLUME_STEP) },
            size = 52.dp,
            iconSize = 26.dp
        )
    }
    if (percent >= 0) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = LumenSpacing.xs)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(PlayerPalette.track)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(percent / 100f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(PlayerPalette.accent)
            )
        }
    }
}

/**
 * 一键重连。没记住设备/片子时整个不出现；点下去没发起成功（例如还卡在建立连接里）
 * 就退回触发一次搜索，别让人对着一个没反应的按钮。
 */
@Composable
internal fun ReconnectAction(cast: CastManager, emphasized: Boolean) {
    if (cast.lastDevice == null) return
    PanelAction(
        label = stringResource(R.string.cast_reconnect),
        emphasized = emphasized,
        icon = Icons.Filled.Refresh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = LumenSpacing.s),
        onClick = {
            if (!cast.reconnect() && !cast.active) cast.search()
        }
    )
}

private enum class RemoteStatus {
    Connecting,
    Linked,
    Unresponsive;

    val tint: Color
        get() = when (this) {
            Connecting, Linked -> PlayerPalette.accent
            Unresponsive -> PlayerPalette.warn
        }

    @Composable
    fun text(cast: CastManager): String = when (this) {
        // 重连这几秒说清楚是重连，不跟首次连接混成同一句
        Connecting -> stringResource(
            if (cast.reconnecting) R.string.cast_reconnecting else R.string.cast_connecting
        )
        Linked -> stringResource(R.string.cast_connected)
        Unresponsive -> stringResource(R.string.cast_lost)
    }
}

/**
 * 状态灯只由已有的 phase / controlNote / message 推导，不加任何网络探测：
 * 正在建立连接 → 连接中；投放中但最近一条指令没落地，或已经收到失联原因 → 电视端无响应；
 * 其余（远端在放、进度还在回来）→ 已连接。
 */
private fun remoteStatus(cast: CastManager): RemoteStatus = when {
    cast.phase == CastManager.Phase.Connecting -> RemoteStatus.Connecting
    cast.phase == CastManager.Phase.Failed || cast.message != null -> RemoteStatus.Unresponsive
    cast.phase == CastManager.Phase.Casting && cast.controlNote != null -> RemoteStatus.Unresponsive
    else -> RemoteStatus.Linked
}

@Composable
private fun StatusLight(status: RemoteStatus) {
    val dot = 9.dp
    if (status == RemoteStatus.Connecting) {
        // 连接中让它呼吸一下，静止的圆点分不出「还在等」和「已经死了」
        val transition = rememberInfiniteTransition(label = "cast-status")
        val breath by transition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(760, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "cast-status-breath"
        )
        Box(
            Modifier
                .size(dot)
                .clip(CircleShape)
                .background(status.tint.copy(alpha = breath))
        )
    } else {
        Box(
            Modifier
                .size(dot)
                .clip(CircleShape)
                .background(status.tint)
        )
    }
}

/**
 * 大屏进度条。自己画而不用 Slider：要的是按住即变粗、轨道占满面板宽、
 * 命中高度远大于视觉高度，这几点拿 Slider 的槽位去凑反而更绕。
 * 手势只回传 0..1 的预览比例，发不发 seek 由调用方在松手时决定一次。
 */
@Composable
private fun RemoteSeekBar(
    fraction: Float,
    dragging: Boolean,
    seekable: Boolean,
    modifier: Modifier = Modifier,
    onStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit
) {
    val thumbRadius = 9.dp
    // pointerInput 只会启动一次，直接用它就会把首次组合的回调（连同里面的 durationMs）
    // 冻在手势里；过一道 rememberUpdatedState，松手时才拿到当下那一份
    val onBegin = rememberUpdatedState(onStart)
    val onMove = rememberUpdatedState(onDrag)
    val onCommit = rememberUpdatedState(onEnd)
    val onAbort = rememberUpdatedState(onCancel)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .then(
                if (!seekable) Modifier else Modifier.pointerInput(Unit) {
                    val edge = thumbRadius.toPx()
                    fun at(x: Float): Float =
                        ((x - edge) / (size.width - edge * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    detectHorizontalDragGestures(
                        // 按下的那一刻就进拖动态，不然要等过 touch slop 才响应，
                        // 手指已经动了进度条还纹丝不动
                        onDragStart = { down ->
                            val atDown = at(down.x)
                            onBegin.value.invoke()
                            onMove.value.invoke(atDown)
                        },
                        onDragEnd = { onCommit.value.invoke() },
                        onDragCancel = { onAbort.value.invoke() }
                    ) { change, _ ->
                        change.consume()
                        onMove.value.invoke(at(change.position.x))
                    }
                }
            )
    ) {
        val centerY = size.height / 2f
        val barHeight = if (dragging) 12.dp.toPx() else 7.dp.toPx()
        val radius = CornerRadius(barHeight / 2f)
        val thumbX = (fraction.coerceIn(0f, 1f) * size.width)
            .coerceIn(thumbRadius.toPx(), (size.width - thumbRadius.toPx()).coerceAtLeast(thumbRadius.toPx()))
        drawRoundRect(
            color = PlayerPalette.track,
            topLeft = Offset(0f, centerY - barHeight / 2f),
            size = Size(size.width, barHeight),
            cornerRadius = radius
        )
        drawRoundRect(
            color = PlayerPalette.accent,
            topLeft = Offset(0f, centerY - barHeight / 2f),
            size = Size(thumbX.coerceAtLeast(1f), barHeight),
            cornerRadius = radius
        )
        drawCircle(
            color = PlayerPalette.control,
            radius = thumbRadius.toPx(),
            center = Offset(thumbX, centerY)
        )
    }
}

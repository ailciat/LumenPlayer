package com.lumen.player.ui.cast

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumen.player.R
import com.lumen.player.data.Prefs
import com.lumen.player.data.RecentDevice
import com.lumen.player.ui.player.PanelScaffold
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.ui.theme.PlayerPalette
import com.yinnho.upnpcast.DLNACast

/** 面板统一用小号中字重标签，读起来跟底栏角标一个层级。 */
@Composable
internal fun castLabel() = MaterialTheme.typography.labelLarge
    .copy(fontSize = 13.sp, fontWeight = FontWeight.Medium)

/**
 * 投屏面板：未连接时是设备列表（置顶常用设备），连上之后变成大屏遥控器。
 * 复用播放页的 PanelScaffold，横屏从右侧推入、竖屏从底部升起。
 */
@Composable
fun CastPanel(
    cast: CastManager,
    landscape: Boolean,
    onPick: (DLNACast.Device) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    PanelScaffold(
        landscape = landscape,
        title = if (cast.active) cast.deviceName.ifBlank { stringResource(R.string.cast) }
        else stringResource(R.string.cast_devices),
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        if (cast.active) CastRemoteControls(cast, onDisconnect) else DeviceList(cast, landscape, onPick)
    }
}

@Composable
private fun DeviceList(
    cast: CastManager,
    landscape: Boolean,
    onPick: (DLNACast.Device) -> Unit
) {
    val label = castLabel()
    val context = LocalContext.current
    val searching = cast.phase == CastManager.Phase.Searching
    // Flow 每次组合都是新对象，不 remember 住的话 collectAsStateWithLifecycle 会反复重启采集
    val recentFlow = remember(context) { Prefs.recentDevices(context) }
    val recent by recentFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    // 点了不在当前清单里的常用设备时的临时说明，搜索一结束就收掉，免得挂着误导
    var staleNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(searching) { if (!searching) staleNote = null }

    Column {
        if (searching) {
            Row(
                Modifier.padding(
                    start = LumenSpacing.l,
                    end = LumenSpacing.l,
                    top = LumenSpacing.s,
                    bottom = LumenSpacing.m
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    color = PlayerPalette.accent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    stringResource(R.string.cast_searching),
                    style = label,
                    color = PlayerPalette.control,
                    modifier = Modifier.padding(start = LumenSpacing.m)
                )
            }
        }

        RecentDevices(
            recent = recent,
            found = cast.devices,
            collapsed = searching && recent.isEmpty(),
            onSelect = onPick,
            onStale = {
                staleNote = context.getString(R.string.cast_recent_stale)
                cast.search()
            }
        )

        // 异常断连之后画面回到设备列表，重连入口必须跟着回到这里
        if (cast.phase == CastManager.Phase.Failed) {
            ReconnectAction(cast, emphasized = true)
        }

        if (cast.devices.isEmpty() && !searching) {
            Text(
                cast.message ?: stringResource(R.string.cast_empty),
                style = label,
                color = PlayerPalette.control,
                modifier = Modifier.padding(
                    start = LumenSpacing.l,
                    end = LumenSpacing.l,
                    top = LumenSpacing.s
                )
            )
        } else if (cast.devices.isNotEmpty()) {
            // 列表吃掉面板里剩下的竖向空间：PanelScaffold 的内容本就处在一个 ColumnScope 里，
            // 横屏侧栏又被 fillMaxHeight 撑成整屏高，写死的 140dp 只会把放得下的设备裁成两行。
            // fill = false → 只按实际内容占高，1 台设备时面板不会被拉成整屏；
            // 失败原因、cast_hint、刷新按钮都是不带 weight 的同级节点，Column 先量它们
            // 再把剩余空间分给这一行，所以底部动作区永远留在屏内。
            // weight 放在链首：父级读的是最外层节点的权重。竖屏另外保留原来的 300dp 上限——
            // 底部弹层太高会把整个画面盖住，横屏侧栏本来就整屏高，不再另设上限。
            val listModifier = Modifier.weight(1f, fill = false).fillMaxWidth()
            LazyColumn(
                if (landscape) listModifier else listModifier.heightIn(max = 300.dp)
            ) {
                items(cast.devices, key = { it.id }) { device ->
                    DeviceRow(device = device, onClick = { onPick(device) })
                }
            }
            // 投放失败时列表还在，不显示原因就像点了没反应
            val failure = cast.message
            if (failure != null && !searching) {
                Text(
                    failure,
                    style = label,
                    color = Color(0xFFFF9B9B),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        start = LumenSpacing.l,
                        end = LumenSpacing.l,
                        top = LumenSpacing.s
                    )
                )
            }
        }

        staleNote?.let {
            Text(
                it,
                style = label,
                color = PlayerPalette.warn,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    start = LumenSpacing.l,
                    end = LumenSpacing.l,
                    top = LumenSpacing.s
                )
            )
        }

        Text(
            stringResource(R.string.cast_hint),
            style = label,
            color = PlayerPalette.controlDim,
            fontSize = 12.sp,
            modifier = Modifier.padding(
                start = LumenSpacing.l,
                end = LumenSpacing.l,
                top = LumenSpacing.s
            )
        )

        if (!searching) {
            PanelAction(
                label = stringResource(R.string.cast_refresh),
                emphasized = false,
                icon = Icons.Filled.Refresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = LumenSpacing.l,
                        end = LumenSpacing.l,
                        top = LumenSpacing.s
                    ),
                onClick = { cast.search() }
            )
        }
    }
}

/**
 * 常用设备置顶区。数据来自 [Prefs.recentDevices]（投放成功才入库，最多 5 条）。
 * 记的是 UDN，地址可能已经变：本轮搜得到就照常投放，搜不到仍可点，
 * 但先说清楚要重新搜索，并顺手发起一次 [CastManager.search]。
 */
@Composable
private fun RecentDevices(
    recent: List<RecentDevice>,
    found: List<DLNACast.Device>,
    collapsed: Boolean,
    onSelect: (DLNACast.Device) -> Unit,
    onStale: () -> Unit
) {
    val label = castLabel()
    if (collapsed) return
    Column(Modifier.padding(top = LumenSpacing.xs)) {
        Text(
            stringResource(R.string.cast_recent_title),
            style = label,
            color = PlayerPalette.controlDim,
            modifier = Modifier.padding(
                start = LumenSpacing.l,
                end = LumenSpacing.l,
                top = LumenSpacing.s
            )
        )
        if (recent.isEmpty()) {
            Text(
                stringResource(R.string.cast_recent_empty),
                style = label,
                color = PlayerPalette.controlDim,
                fontSize = 12.sp,
                modifier = Modifier.padding(
                    start = LumenSpacing.l,
                    end = LumenSpacing.l,
                    top = LumenSpacing.xs
                )
            )
        }
        recent.forEach { entry ->
            // 命中本轮搜索结果时用结果里那条：地址是新鲜的
            val match = found.firstOrNull { it.id == entry.id }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { if (match != null) onSelect(match) else onStale() }
                    .padding(
                        start = LumenSpacing.l,
                        end = LumenSpacing.l,
                        top = LumenSpacing.s,
                        bottom = LumenSpacing.s
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.Tv,
                    contentDescription = null,
                    tint = if (match != null) PlayerPalette.accent else PlayerPalette.controlDim,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    entry.name,
                    color = if (match != null) PlayerPalette.accent else PlayerPalette.control,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = LumenSpacing.m)
                )
                // 只报「这一台本轮有没有被发现」，不编造在线时长之类的信息
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (match != null) PlayerPalette.accent else PlayerPalette.track)
                )
            }
        }
    }
}

@Composable
private fun DeviceRow(device: DLNACast.Device, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(
                start = LumenSpacing.l,
                end = LumenSpacing.l,
                top = LumenSpacing.m,
                bottom = LumenSpacing.m
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.Tv,
            contentDescription = null,
            tint = if (device.isTV) PlayerPalette.accent else PlayerPalette.controlDim,
            modifier = Modifier.size(22.dp)
        )
        Column(Modifier.weight(1f).padding(start = LumenSpacing.m)) {
            Text(
                device.name.ifBlank { device.address },
                color = PlayerPalette.control,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                device.address,
                color = PlayerPalette.controlDim,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
    }
}

/** 面板里的整宽按钮，沿用播放页色板，不引新样式。 */
@Composable
internal fun PanelAction(
    label: String,
    emphasized: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val background = if (emphasized) PlayerPalette.accent else PlayerPalette.buttonBackground
    val tint = if (emphasized) Color(0xFF0A1B35) else PlayerPalette.control
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(50))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.l, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(18.dp)
                    .alpha(0.9f)
            )
        }
        Text(
            label,
            style = castLabel(),
            color = tint,
            modifier = Modifier.padding(start = if (icon != null) 8.dp else 0.dp)
        )
    }
}

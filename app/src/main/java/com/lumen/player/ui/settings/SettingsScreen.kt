package com.lumen.player.ui.settings

import android.app.Application
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumen.player.R
import com.lumen.player.data.Prefs
import com.lumen.player.data.Settings
import com.lumen.player.data.ThemeMode
import com.lumen.player.ui.theme.LumenMotion
import com.lumen.player.ui.theme.LumenSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 分段之间的缝隙宽度：用容器色填充，形成 M3 segmented list 的隔断感。 */
private val SegmentGap = 1.dp
private val FlatCorner = CornerSize(0.dp)
private val RowIconCircle = 40.dp
private val RowIconSize = 20.dp
private val SkipOptions = listOf(5, 10, 15, 30, 60)

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val settings by Prefs.settings(application)
        .collectAsStateWithLifecycle(initialValue = Settings())
    val scope = rememberCoroutineScope()
    var showSkipDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showClearDevicesDialog by remember { mutableStateOf(false) }

    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val versionName = remember {
        runCatching {
            application.packageManager.getPackageInfo(application.packageName, 0).versionName
        }.getOrNull() ?: "1.0.0"
    }

    val appearanceRows = listOf(
        SegmentRow(
            icon = Icons.Filled.DarkMode,
            title = stringResource(R.string.theme_mode),
            summary = stringResource(themeLabelRes(settings.themeMode)),
            block = {
                ThemeSegments(
                    current = settings.themeMode,
                    onSelect = { scope.launch { Prefs.setThemeMode(application, it) } }
                )
            }
        ),
        SegmentRow(
            icon = Icons.Filled.Palette,
            title = stringResource(R.string.dynamic_color),
            summary = stringResource(R.string.dynamic_color_desc),
            enabled = dynamicAvailable,
            onClick = {
                scope.launch { Prefs.setDynamicColor(application, !settings.dynamicColor) }
            },
            trailing = {
                LumenSwitch(
                    checked = settings.dynamicColor && dynamicAvailable,
                    enabled = dynamicAvailable,
                    onCheckedChange = {
                        scope.launch { Prefs.setDynamicColor(application, it) }
                    }
                )
            }
        )
    )

    val playbackRows = listOf(
        SegmentRow(
            icon = Icons.Filled.History,
            title = stringResource(R.string.resume_switch),
            summary = stringResource(R.string.resume_desc),
            onClick = {
                scope.launch { Prefs.setRememberPosition(application, !settings.rememberPosition) }
            },
            trailing = {
                LumenSwitch(
                    checked = settings.rememberPosition,
                    onCheckedChange = {
                        scope.launch { Prefs.setRememberPosition(application, it) }
                    }
                )
            }
        ),
        SegmentRow(
            icon = Icons.Filled.Forward10,
            title = stringResource(R.string.double_tap_skip),
            summary = stringResource(R.string.seconds_value, settings.skipSeconds),
            onClick = { showSkipDialog = true },
            trailing = { Chevron() }
        ),
        SegmentRow(
            icon = Icons.AutoMirrored.Filled.PlaylistPlay,
            title = stringResource(R.string.auto_next),
            summary = stringResource(R.string.auto_next_desc),
            onClick = {
                scope.launch { Prefs.setAutoPlayNext(application, !settings.autoPlayNext) }
            },
            trailing = {
                LumenSwitch(
                    checked = settings.autoPlayNext,
                    onCheckedChange = {
                        scope.launch { Prefs.setAutoPlayNext(application, it) }
                    }
                )
            }
        ),
        SegmentRow(
            icon = Icons.Filled.Tune,
            title = stringResource(R.string.gesture_switch),
            summary = stringResource(R.string.gesture_desc),
            onClick = {
                scope.launch { Prefs.setGestures(application, !settings.gesturesEnabled) }
            },
            trailing = {
                LumenSwitch(
                    checked = settings.gesturesEnabled,
                    onCheckedChange = { scope.launch { Prefs.setGestures(application, it) } }
                )
            }
        ),
        SegmentRow(
            icon = Icons.Filled.ScreenRotation,
            title = stringResource(R.string.auto_rotate),
            summary = stringResource(R.string.auto_rotate_desc),
            onClick = {
                scope.launch { Prefs.setAutoLandscape(application, !settings.autoLandscape) }
            },
            trailing = {
                LumenSwitch(
                    checked = settings.autoLandscape,
                    onCheckedChange = { scope.launch { Prefs.setAutoLandscape(application, it) } }
                )
            }
        ),
        SegmentRow(
            icon = Icons.Filled.BrightnessHigh,
            title = stringResource(R.string.keep_screen_on),
            summary = null,
            onClick = {
                scope.launch { Prefs.setKeepScreenOn(application, !settings.keepScreenOn) }
            },
            trailing = {
                LumenSwitch(
                    checked = settings.keepScreenOn,
                    onCheckedChange = { scope.launch { Prefs.setKeepScreenOn(application, it) } }
                )
            }
        ),
        // 兼容模式（libVLC）两档：一档是「出错才换」，一档是「一律用它」。
        // 打开后小窗与投屏在那些视频上就没有了，说明文案里写清楚。
        SegmentRow(
            icon = Icons.Filled.Bolt,
            title = stringResource(R.string.compat_auto),
            summary = stringResource(R.string.compat_auto_desc),
            onClick = {
                scope.launch { Prefs.setCompatAuto(application, !settings.compatAuto) }
            },
            trailing = {
                LumenSwitch(
                    checked = settings.compatAuto,
                    onCheckedChange = { scope.launch { Prefs.setCompatAuto(application, it) } }
                )
            }
        ),
        SegmentRow(
            icon = Icons.Filled.Extension,
            title = stringResource(R.string.compat_always),
            summary = stringResource(R.string.compat_always_desc),
            onClick = {
                scope.launch { Prefs.setCompatAlways(application, !settings.compatAlways) }
            },
            trailing = {
                LumenSwitch(
                    checked = settings.compatAlways,
                    onCheckedChange = { scope.launch { Prefs.setCompatAlways(application, it) } }
                )
            }
        )
    )

    /**
     * 记录分组：无痕开关 + 两类清理。
     * 这里只负责把 incognito 落盘，真正「不写进度」的拦截在播放页读取 Settings 那边做。
     */
    val dataRows = listOf(
        SegmentRow(
            icon = Icons.Filled.VisibilityOff,
            title = stringResource(R.string.incognito_switch),
            summary = stringResource(R.string.incognito_desc),
            onClick = {
                scope.launch { Prefs.setIncognito(application, !settings.incognito) }
            },
            trailing = {
                LumenSwitch(
                    checked = settings.incognito,
                    onCheckedChange = { scope.launch { Prefs.setIncognito(application, it) } }
                )
            }
        ),
        SegmentRow(
            icon = Icons.Filled.Delete,
            title = stringResource(R.string.clear_positions),
            summary = null,
            onClick = { showClearDialog = true },
            trailing = { Chevron() }
        ),
        SegmentRow(
            icon = Icons.Filled.Cast,
            title = stringResource(R.string.clear_recent_devices),
            summary = stringResource(R.string.clear_recent_devices_desc),
            onClick = { showClearDevicesDialog = true },
            trailing = { Chevron() }
        )
    )

    val aboutRows = listOf(
        SegmentRow(
            icon = Icons.Filled.Info,
            title = stringResource(R.string.supported_formats),
            summary = stringResource(R.string.supported_formats_desc)
        ),
        SegmentRow(
            icon = Icons.Filled.Code,
            title = stringResource(R.string.opensource),
            summary = stringResource(R.string.opensource_desc)
        ),
        SegmentRow(
            icon = Icons.Filled.OndemandVideo,
            title = stringResource(R.string.app_name),
            summary = stringResource(R.string.version),
            trailing = { ValueChip(versionName) }
        )
    )

    val appearanceHeader = stringResource(R.string.appearance)
    val playbackHeader = stringResource(R.string.playback)
    val dataHeader = stringResource(R.string.data_group)
    val aboutHeader = stringResource(R.string.about)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SettingsTopBar(onBack = onBack)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = LumenSpacing.l,
                end = LumenSpacing.l,
                bottom = 40.dp
            )
        ) {
            segmentGroup(0, appearanceHeader, appearanceRows)
            segmentGroup(1, playbackHeader, playbackRows)
            segmentGroup(2, dataHeader, dataRows)
            segmentGroup(3, aboutHeader, aboutRows)
        }
    }

    if (showSkipDialog) {
        SkipDialog(
            current = settings.skipSeconds,
            onSelect = { scope.launch { Prefs.setSkipSeconds(application, it) } },
            onDismiss = { showSkipDialog = false }
        )
    }

    if (showClearDialog) {
        ClearDialog(
            title = stringResource(R.string.clear_positions),
            body = stringResource(R.string.clear_positions_desc),
            onConfirm = {
                scope.launch {
                    Prefs.clearAllPositions(application)
                    // 设置页没有 SnackbarHost，沿用播放器那边已有的 Toast 反馈方式，代价最小
                    Toast.makeText(application, R.string.clear_done, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showClearDialog = false }
        )
    }

    if (showClearDevicesDialog) {
        ClearDialog(
            title = stringResource(R.string.clear_recent_devices),
            body = stringResource(R.string.clear_recent_devices_desc),
            onConfirm = {
                scope.launch {
                    Prefs.clearRecentDevices(application)
                    Toast.makeText(application, R.string.clear_done, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showClearDevicesDialog = false }
        )
    }
}

@Composable
private fun SettingsTopBar(onBack: () -> Unit) {
    val backLabel = stringResource(R.string.back)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(WindowInsets.statusBars.asPaddingValues())
            .padding(horizontal = LumenSpacing.l)
            .height(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(RowIconCircle)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(onClickLabel = backLabel, onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = backLabel,
                modifier = Modifier.size(RowIconSize),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.width(LumenSpacing.m))
        Text(
            stringResource(R.string.settings),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

/** 一个 M3 分段列表分组：容器色打底 + 每行 surfaceContainerHigh + 1dp 缝隙。 */
@Composable
private fun SegmentGroup(rows: List<SegmentRow>) {
    val container = MaterialTheme.colorScheme.surfaceContainer
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(container)
    ) {
        rows.forEachIndexed { index, row ->
            if (index > 0) {
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .height(SegmentGap)
                        .background(container)
                )
            }
            SegmentRowView(
                row = row,
                isFirst = index == 0,
                isLast = index == rows.lastIndex
            )
        }
    }
}

@Composable
private fun SegmentRowView(row: SegmentRow, isFirst: Boolean, isLast: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val onClick = row.onClick
    val trailing = row.trailing
    val block = row.block
    val summary = row.summary
    val highlight = scheme.tertiary.copy(alpha = 0.28f)
    val rowColor = if (pressed && onClick != null) highlight else scheme.surfaceContainerHigh

    Column(
        Modifier
            .fillMaxWidth()
            .clip(segmentShape(isFirst, isLast))
            .background(rowColor)
            .alpha(if (row.enabled) 1f else 0.5f)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = ripple(),
                        enabled = row.enabled,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = LumenSpacing.l, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowIcon(row.icon)
            Spacer(Modifier.width(LumenSpacing.m))
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    row.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.Medium,
                    color = scheme.onBackground
                )
                if (summary != null) {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(LumenSpacing.m))
                trailing()
            }
        }
        if (block != null) {
            Spacer(Modifier.height(LumenSpacing.m))
            block()
        }
    }
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Box(
        Modifier
            .size(RowIconCircle)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(RowIconSize),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun Chevron() {
    Icon(
        Icons.Filled.ChevronRight,
        contentDescription = null,
        modifier = Modifier.size(RowIconSize),
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ValueChip(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
            .padding(horizontal = LumenSpacing.m, vertical = LumenSpacing.xs)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun LumenSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = scheme.primary,
            checkedThumbColor = scheme.onPrimary,
            checkedBorderColor = scheme.primary,
            uncheckedTrackColor = scheme.surfaceContainerHighest,
            uncheckedThumbColor = scheme.onSurface,
            uncheckedBorderColor = scheme.outline
        )
    )
}

@Composable
private fun ThemeSegments(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val modes = ThemeMode.entries
    val scheme = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        modes.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = mode == current,
                onClick = { onSelect(mode) },
                modifier = Modifier.weight(1f),
                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = scheme.secondaryContainer,
                    activeContentColor = scheme.onSecondaryContainer,
                    activeBorderColor = scheme.outlineVariant,
                    inactiveContainerColor = Color.Transparent,
                    inactiveContentColor = scheme.onSurfaceVariant,
                    inactiveBorderColor = scheme.outlineVariant
                ),
                icon = {},
                label = {
                    Text(
                        stringResource(themeLabelRes(mode)),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
            )
        }
    }
}

@Composable
private fun SkipDialog(current: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        DialogShell(
            title = stringResource(R.string.double_tap_skip),
            confirm = stringResource(R.string.confirm),
            onConfirm = onDismiss,
            onDismiss = onDismiss
        ) {
            SkipOptions.forEach { seconds ->
                ChoiceRow(
                    label = stringResource(R.string.seconds_value, seconds),
                    selected = seconds == current,
                    onClick = { onSelect(seconds) }
                )
            }
        }
    }
}

@Composable
private fun ClearDialog(
    title: String,
    body: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        DialogShell(
            title = title,
            body = body,
            confirm = stringResource(R.string.confirm),
            onConfirm = {
                onConfirm()
                onDismiss()
            },
            onDismiss = onDismiss
        )
    }
}

@Composable
private fun DialogShell(
    title: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    body: String? = null,
    content: (@Composable () -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerHigh,
        modifier = Modifier.width(320.dp)
    ) {
        Column(
            Modifier.padding(LumenSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(LumenSpacing.xs)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
                if (body != null) {
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            if (content != null) {
                Column(verticalArrangement = Arrangement.spacedBy(LumenSpacing.xs)) {
                    content()
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        stringResource(R.string.cancel),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.height(44.dp),
                    shape = RoundedCornerShape(percent = 50)
                ) {
                    Text(confirm, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) scheme.tertiary.copy(alpha = 0.28f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(
                start = 4.dp,
                top = LumenSpacing.m,
                end = LumenSpacing.l,
                bottom = LumenSpacing.m
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = scheme.primary,
                unselectedColor = scheme.onSurfaceVariant
            )
        )
        Spacer(Modifier.width(LumenSpacing.m))
        Text(
            label,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
            fontWeight = FontWeight.Medium,
            color = if (selected) scheme.onBackground else scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun GroupHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = LumenSpacing.l, top = LumenSpacing.xl, bottom = 10.dp)
    )
}

/** 分组的入场动画按 section index 错开，组数是个位数，最慢一组也就 200ms 出头。 */
private fun LazyListScope.segmentGroup(index: Int, header: String, rows: List<SegmentRow>) {
    item(key = "lumen_settings_$index") {
        var visible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(index * 70L)
            visible = true
        }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(LumenMotion.enter()) +
                slideInVertically(animationSpec = LumenMotion.enter(), initialOffsetY = { it / 8 })
        ) {
            Column(Modifier.fillMaxWidth()) {
                GroupHeader(header)
                SegmentGroup(rows)
            }
        }
    }
}

/**
 * 首行取 [MaterialTheme.shapes] large 的上圆角、末行取下圆角，中间行直角，
 * 拼出分段列表的连续圆角效果。
 */
@Composable
@ReadOnlyComposable
private fun segmentShape(isFirst: Boolean, isLast: Boolean): Shape {
    val large = MaterialTheme.shapes.large
    return RoundedCornerShape(
        topStart = if (isFirst) large.topStart else FlatCorner,
        topEnd = if (isFirst) large.topEnd else FlatCorner,
        bottomStart = if (isLast) large.bottomStart else FlatCorner,
        bottomEnd = if (isLast) large.bottomEnd else FlatCorner
    )
}

private fun themeLabelRes(mode: ThemeMode): Int = when (mode) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

/**
 * 分段行描述。图标 + 标题 + 当前值摘要 + 尾部控件（开关 / 箭头 / 值 chip），
 * 主题行额外带一段分段按钮（[block]）。
 */
private class SegmentRow(
    val icon: ImageVector,
    val title: String,
    val summary: String? = null,
    val enabled: Boolean = true,
    val onClick: (() -> Unit)? = null,
    val trailing: (@Composable () -> Unit)? = null,
    val block: (@Composable () -> Unit)? = null
)

package com.lumen.player.ui.player

import android.util.TypedValue
import androidx.annotation.OptIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.lumen.player.R
import com.lumen.player.data.Prefs
import com.lumen.player.data.Settings
import com.lumen.player.data.SubtitleSize
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.ui.theme.PlayerPalette
import java.util.Locale
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 底部边距的离散步进，跟设置页保持一致，不做无级调节。 */
private val BottomSteps = listOf(0, 8, 20, 32)

/** 时间轴校准一档 0.5 秒。 */
private const val OffsetStepMs = 500

/** 默认字号档位，用来判断「用户是否明确自定义过样式」。 */
private val DefaultSize = SubtitleSize.MEDIUM

/**
 * 字幕样式面板。
 * 前三项写 Prefs 后由 PlayerScreen 的 LaunchedEffect 落到 SubtitleView；
 * 时间轴偏移走 controller，因为它要重写字幕档并换 MediaItem。
 */
@Composable
fun SubtitleStylePanel(
    controller: PlayerUiController,
    settings: Settings,
    landscape: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val write = rememberCoroutineScope()

    PanelScaffold(
        landscape = landscape,
        title = stringResource(R.string.subtitle_style),
        onDismiss = { controller.closePanel() },
        modifier = modifier
    ) {
        SectionTitle(stringResource(R.string.subtitle_font_size))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpacing.l),
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s)
        ) {
            SubtitleSize.entries.forEach { size ->
                OptionPill(
                    label = stringResource(sizeLabel(size)),
                    selected = settings.subtitleSize == size,
                    onClick = { write.launch { Prefs.setSubtitleSize(context, size) } }
                )
            }
        }

        SectionTitle(stringResource(R.string.subtitle_bottom))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpacing.l),
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.s)
        ) {
            BottomSteps.forEach { dp ->
                OptionPill(
                    label = stringResource(R.string.subtitle_bottom_value, dp),
                    selected = settings.subtitleBottomDp == dp,
                    onClick = { write.launch { Prefs.setSubtitleBottomDp(context, dp) } }
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    write.launch { Prefs.setSubtitleBackground(context, !settings.subtitleBackground) }
                }
                .padding(horizontal = LumenSpacing.l, vertical = LumenSpacing.m),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.subtitle_background),
                    color = PlayerPalette.control,
                    fontSize = 15.sp
                )
                Text(
                    stringResource(R.string.subtitle_background_desc),
                    color = PlayerPalette.controlDim,
                    fontSize = 12.sp
                )
            }
            Switch(
                checked = settings.subtitleBackground,
                onCheckedChange = { on ->
                    write.launch { Prefs.setSubtitleBackground(context, on) }
                }
            )
        }

        SectionTitle(stringResource(R.string.subtitle_offset))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpacing.l),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepButton(Icons.Filled.Remove, stringResource(R.string.subtitle_offset_minus)) {
                controller.setSubtitleOffset(controller.subtitleOffsetMs - OffsetStepMs)
            }
            Text(
                offsetLabel(controller.subtitleOffsetMs),
                style = MaterialTheme.typography.titleMedium,
                color = PlayerPalette.control,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = LumenSpacing.s)
            )
            StepButton(Icons.Filled.Add, stringResource(R.string.subtitle_offset_plus)) {
                controller.setSubtitleOffset(controller.subtitleOffsetMs + OffsetStepMs)
            }
            StepButton(Icons.Filled.Restore, stringResource(R.string.subtitle_offset_zero)) {
                controller.setSubtitleOffset(0)
            }
        }
        // 校准只对外挂档有效，先说清楚，省得用户以为内嵌字幕也能移
        Text(
            controller.subtitleNote ?: stringResource(R.string.subtitle_offset_embedded),
            style = MaterialTheme.typography.bodySmall,
            color = if (controller.subtitleNote != null) PlayerPalette.warn else PlayerPalette.controlDim,
            modifier = Modifier.padding(
                start = LumenSpacing.l,
                end = LumenSpacing.l,
                top = LumenSpacing.xs
            )
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = PlayerPalette.controlDim,
        modifier = Modifier.padding(
            start = LumenSpacing.l,
            end = LumenSpacing.l,
            top = LumenSpacing.l,
            bottom = LumenSpacing.xs
        )
    )
}

@Composable
private fun StepButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Icon(
        icon,
        contentDescription = description,
        tint = PlayerPalette.control,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(LumenSpacing.s)
            .size(22.dp)
    )
}

private fun sizeLabel(size: SubtitleSize): Int = when (size) {
    SubtitleSize.SMALL -> R.string.size_small
    SubtitleSize.MEDIUM -> R.string.size_medium
    SubtitleSize.LARGE -> R.string.size_large
}

/** 0.5s 步进，一位小数就够表达。 */
@Composable
private fun offsetLabel(offsetMs: Int): String {
    val seconds = abs(offsetMs) / 1000f
    return stringOf(
        R.string.subtitle_offset_value,
        if (offsetMs < 0) "-" else "+",
        String.format(Locale.US, "%.1f", seconds)
    )
}

@Composable
private fun stringOf(res: Int, first: String, second: String): String =
    stringResource(res, first, second)

/**
 * 把字幕样式落到 PlayerView 的 SubtitleView。
 *
 * · 字号选 `setFixedTextSize(SP)` 而不是 `setFractionalTextSize`：
 *   分数制是按 SubtitleView 高度算的，竖屏、横屏、小窗差好几倍，
 *   用户要的是「我选的这一档」，固定 SP 在三处都稳定。
 * · 底衬用 `setStyle(CaptionStyleCompat)`，windowColor/edge 都置空——
 *   只要一层半透明黑底，不要描边，描边和内嵌样式叠起来会糊。
 * · 没自定义过样式时不碰 `setStyle`/`setApplyEmbeddedStyles`，
 *   否则ASS/内嵌字幕自带的颜色加粗会全部丢掉。
 *
 * 返回 true 代表已经落到一个已完成布局的 SubtitleView 上。
 */
@OptIn(UnstableApi::class)
internal fun applySubtitleStyle(
    host: PlayerView?,
    size: SubtitleSize,
    background: Boolean,
    bottomDp: Int
): Boolean {
    // 某些机型 PlayerView 用的是 SurfaceView 之外的字幕宿主，取不到就直接放弃，不影响播放
    val view = runCatching { host?.subtitleView }.getOrNull() ?: return false
    val customized = size != DefaultSize || background
    return runCatching {
        val unitSp = when (size) {
            SubtitleSize.SMALL -> 15f
            SubtitleSize.MEDIUM -> 18f
            SubtitleSize.LARGE -> 22f
        }
        view.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, unitSp)
        if (customized) {
            val backing = if (background) 0xB3000000.toInt() else 0
            view.setStyle(
                // 参数顺序是 (前景, 背景, 窗口, edgeType, edgeColor, typeface)——
                // edgeType 在 edgeColor 前面，位置写反会命中 @IntDef 校验并报 WrongConstant。
                CaptionStyleCompat(
                    /* foregroundColor = */ 0xFFFFFFFF.toInt(),
                    /* backgroundColor = */ backing,
                    /* windowColor = */ 0,
                    /* edgeType = */ CaptionStyleCompat.EDGE_TYPE_NONE,
                    /* edgeColor = */ 0x00000000,
                    /* typeface = */ null
                )
            )
            view.setApplyEmbeddedStyles(false)
        }
        val height = view.height
        if (height > 0) {
            // dp 先换成像素，再按当前字幕区高度折算比例；横竖屏切换后重新进来会再算一次
            val density = view.resources.displayMetrics.density
            val fraction = (bottomDp * density) / height
            view.setBottomPaddingFraction(fraction.coerceIn(0f, MaxBottomFraction))
        }
        height > 0
    }.getOrDefault(false)
}

/** 边距最多让掉四成半画面，再多字幕就该出屏了。 */
private const val MaxBottomFraction = 0.45f

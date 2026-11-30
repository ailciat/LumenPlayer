package com.lumen.player.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lumen.player.R
import com.lumen.player.data.VideoItem
import com.lumen.player.ui.theme.LumenMedia
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.util.Format

/**
 * 「继续观看」焦点横滑区。
 * 它被塞进影片网格的第一行（跨整行），而不是常驻在列表上方：
 * 续播是回头看的场景，占死首屏不如让它跟着片单一起滚走，
 * 顺带也让下面的卡片有机会滑进状态栏后面。
 *
 * 没有可续播内容时整个区块直接不渲染，不留一个空标题在那儿。
 */
@Composable
fun ContinueWatchingRow(
    focus: List<VideoItem>,
    queue: List<VideoItem>,
    positions: Map<Long, Long>,
    onPlay: (List<VideoItem>, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (focus.isEmpty()) return
    // 按窗口实际宽度取六成：装得下一张 16:9 封面，又必然让下一张露头，暗示可以横滑。
    // 用 containerSize 而不是屏幕尺寸，分屏和折叠屏上才不会被算宽。
    val cardWidth = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp() * LumenMedia.FOCUS_WIDTH_FRACTION
    }

    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(LumenSpacing.s))
            Text(
                stringResource(R.string.resume_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(LumenSpacing.m))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(LumenSpacing.m),
            // 左侧留给网格自身的 contentPadding，右侧补一份，最后一张才不会贴死在屏幕边
            contentPadding = PaddingValues(end = LumenSpacing.gridPadding)
        ) {
            // ViewModel 已经裁到 FOCUS_LIMIT，这里再兜一次，保证任何时候都不会滑出第四张
            itemsIndexed(focus.take(LibraryUiState.FOCUS_LIMIT)) { _, video ->
                ResumeCard(
                    video = video,
                    positionMs = positions[video.id] ?: 0L,
                    width = cardWidth,
                    onClick = {
                        // 续播位置由播放页自己读 Prefs，这里只负责把「从哪一部开始」交代清楚；
                        // 交整份片单过去，播放页左右切换时才不至于只在这三部里打转。
                        val index = queue.indexOfFirst { it.id == video.id }.coerceAtLeast(0)
                        onPlay(queue, index)
                    }
                )
            }
        }
    }
}

/** 焦点卡：整张就是封面，文字与进度条压在底部渐层上。 */
@Composable
private fun ResumeCard(
    video: VideoItem,
    positionMs: Long,
    width: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val fraction = if (video.durationMs > 0) {
        (positionMs.toFloat() / video.durationMs).coerceIn(0f, 1f)
    } else 0f

    Box(
        modifier
            .width(width)
            .aspectRatio(LumenMedia.posterRatio)
            .lumenPress(interaction, 0.97f)
            .clip(MaterialTheme.shapes.medium)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
    ) {
        PosterImage(video.uri, Modifier.matchParentSize())

        // 压一层由透明到 ~0xB3 的渐层，白字才敢直接落在画面上
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.42f to Color(0x40000000),
                        1f to Color(0xB3000000)
                    )
                )
        )

        QualityBadges(video, Modifier.align(Alignment.TopStart).padding(LumenSpacing.m))

        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = LumenSpacing.m)) {
                Text(
                    video.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(LumenSpacing.xs))
                Text(
                    stringResource(R.string.resume_progress_hint, Format.time(positionMs)),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(LumenSpacing.m))
            }
            ProgressLine(
                fraction.coerceAtLeast(0.03f),
                modifier = Modifier.padding(
                    start = LumenSpacing.m,
                    end = LumenSpacing.m,
                    bottom = LumenSpacing.m
                )
            )
        }
    }
}

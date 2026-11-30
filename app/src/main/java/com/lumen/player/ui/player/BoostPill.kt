package com.lumen.player.ui.player

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumen.player.R
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.ui.theme.PlayerPalette

private const val PulseMs = 620

/**
 * 长按临时加速的顶部胶囊。
 *
 * 加速是「按住才有」的瞬时状态，没有明确反馈用户会以为播放器自己变快了，
 * 所以用一颗来回呼吸的胶囊把「此刻是临时值」说清楚；
 * alpha/scale 同步反向，比单纯闪一下更不刺眼。
 */
@Composable
fun BoostPill(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "boostPulse")
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(PulseMs),
            repeatMode = RepeatMode.Reverse
        ),
        label = "boostBreath"
    )
    Row(
        modifier
            .alpha(0.72f + breath * 0.28f)
            .scale(0.97f + breath * 0.05f)
            .clip(RoundedCornerShape(50))
            .background(PlayerPalette.pill)
            .padding(horizontal = LumenSpacing.l, vertical = LumenSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            Icons.Filled.Speed,
            contentDescription = stringResource(R.string.speed_boost_hint),
            tint = PlayerPalette.accent,
            modifier = Modifier.size(16.dp)
        )
        Text(
            stringResource(R.string.speed_boosting, "${PlayerUiController.BOOST_SPEED}x"),
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
            color = PlayerPalette.control,
            maxLines = 1
        )
    }
}

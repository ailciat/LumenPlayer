package com.lumen.player.ui.theme

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 全局动效规格：入场快、退场缓，统一 spring 参数，避免各页面各写各的时长。
 */
object LumenMotion {
    const val ENTER_MS = 160
    const val EXIT_MS = 240
    const val PANEL_IN_MS = 260
    const val PANEL_OUT_MS = 200
    const val CROSSFADE_MS = 300
    const val TAB_MS = 260

    /** Material 3 Expressive 的空间 spring：damping 0.8 / stiffness 380。 */
    const val SPATIAL_DAMPING = 0.8f
    const val SPATIAL_STIFFNESS = 380f

    fun <T> enter() = tween<T>(ENTER_MS, easing = LinearOutSlowInEasing)
    fun <T> exit() = tween<T>(EXIT_MS, easing = FastOutLinearInEasing)

    fun <T> snappy() = spring<T>(dampingRatio = SPATIAL_DAMPING, stiffness = SPATIAL_STIFFNESS)

    /** 卡片按下缩放用的 spring：轻微回弹，不弹过头。 */
    fun <T> pressScale() = spring<T>(dampingRatio = 0.72f, stiffness = 420f)

    fun <T> slide() = tween<T>(PANEL_IN_MS, easing = FastOutSlowInEasing)
}

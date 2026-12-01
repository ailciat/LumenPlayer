package com.lumen.player.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.lumen.player.data.Settings
import com.lumen.player.data.ThemeMode

/**
 * 间距刻度：所有页面只用这几档，避免出现 13/14/18/26 这种随意数值。
 */
object LumenSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp

    /** 海报网格：列宽按最小可读宽度推导，视频与文件夹共用一套列。 */
    val posterMinWidth = 132.dp
    val folderMinWidth = 104.dp
    val gridGap = 12.dp
    val gridPadding = 16.dp
}

/**
 * 海报/缩略图统一比例：视频网格、文件夹卡片、继续观看焦点卡共用这一个常数，
 * 换比例时只改这里，保证整站的缩略图不会因为某处漏改而错位。
 */
object LumenMedia {
    val posterRatio = 16f / 9f
    val portraitRatio = 2f / 3f

    /**
     * 焦点区卡片占容器宽度的比例。
     * 0.62 是首发的值，实测太大——一张卡就吃掉大半屏，下面的影片网格被推到首屏之外，
     * 看起来不像「续播提示」而像另一个页面。收到 0.46：仍能看清封面与压字，
     * 下一张露出的边也更多，横滑的暗示更强。
     */
    const val FOCUS_WIDTH_FRACTION = 0.46f

    /** 卡片宽度的硬夹限：平板 / 折叠屏展开时按比例算会宽到失真，小窗时又不够放文字。 */
    val focusCardMinWidth = 152.dp
    val focusCardMaxWidth = 228.dp
}

private val LumenShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFA8C7FF),
    onPrimary = Color(0xFF002F65),
    primaryContainer = Color(0xFF134079),
    onPrimaryContainer = Color(0xFFD7E6FF),
    secondary = Color(0xFF8FDCD0),
    onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF1B4E46),
    onSecondaryContainer = Color(0xFFCCF2EA),
    tertiary = Color(0xFFD9B8FF),
    onTertiary = Color(0xFF3D1A6B),
    tertiaryContainer = Color(0xFF54299B),
    onTertiaryContainer = Color(0xFFEEDCFF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0A0B10),
    onBackground = Color(0xFFE6E7F0),
    surface = Color(0xFF0A0B10),
    onSurface = Color(0xFFE6E7F0),
    surfaceVariant = Color(0xFF23262F),
    onSurfaceVariant = Color(0xFFC2C6D4),
    surfaceContainer = Color(0xFF14161C),
    surfaceContainerHigh = Color(0xFF1B1E25),
    surfaceContainerHighest = Color(0xFF23262E),
    surfaceContainerLow = Color(0xFF101218),
    surfaceContainerLowest = Color(0xFF060709),
    outline = Color(0xFF5C5F6C),
    outlineVariant = Color(0xFF3A3D47),
    inverseSurface = Color(0xFFE6E7F0),
    inverseOnSurface = Color(0xFF1A1B21)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF2A5BD7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF001947),
    secondary = Color(0xFF00695C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFA6F2E4),
    onSecondaryContainer = Color(0xFF00201B),
    tertiary = Color(0xFF6A4FA6),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEBDCFF),
    onTertiaryContainer = Color(0xFF240A56),
    background = Color(0xFFF8F8FC),
    onBackground = Color(0xFF191B22),
    surface = Color(0xFFF8F8FC),
    onSurface = Color(0xFF191B22),
    surfaceVariant = Color(0xFFE4E7F0),
    onSurfaceVariant = Color(0xFF474A55),
    surfaceContainer = Color(0xFFF1F2F8),
    surfaceContainerHigh = Color(0xFFEBEDF4),
    surfaceContainerHighest = Color(0xFFE5E7EF),
    surfaceContainerLow = Color(0xFFF7F8FC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    outline = Color(0xFF474A55),
    outlineVariant = Color(0xFFC8CBD7)
)

/**
 * 播放器界面固定深色：控制条压在画面上，白色配色会失读。
 */
object PlayerPalette {
    val scrimTop = Color(0xCC000000)
    val scrimBottom = Color(0xE6000000)
    val control = Color(0xFFFFFFFF)
    val controlDim = Color(0xFFB8BCC9)
    val track = Color(0x40FFFFFF)
    val buffered = Color(0x8CFFFFFF)
    val buttonBackground = Color(0x4D000000)
    val panelSurface = Color(0xF5101116)
    val panelScrim = Color(0x8C000000)
    val pill = Color(0x99000000)
    val accent = Color(0xFFA8C7FF)
    val warn = Color(0xFFFFC58F)
    val doubleTapArc = Color(0x26FFFFFF)
}

private val LumenTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 34.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 30.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 27.sp),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp,
        letterSpacing = 0.1.sp
    ),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp,
        letterSpacing = 0.4.sp
    )
)

@Composable
fun LumenTheme(
    settings: Settings = Settings(),
    content: @Composable () -> Unit
) {
    val dark = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val context = LocalContext.current
    val colorScheme = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dynamic = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            // 动态取色时只借用强调色，容器色仍保留我们自己的层级，避免界面发灰。
            if (dark) DarkScheme.copy(
                primary = dynamic.primary,
                onPrimary = dynamic.onPrimary,
                primaryContainer = dynamic.primaryContainer,
                onPrimaryContainer = dynamic.onPrimaryContainer,
                secondary = dynamic.secondary,
                onSecondary = dynamic.onSecondary,
                secondaryContainer = dynamic.secondaryContainer,
                onSecondaryContainer = dynamic.onSecondaryContainer,
                tertiary = dynamic.tertiary,
                onTertiary = dynamic.onTertiary,
                tertiaryContainer = dynamic.tertiaryContainer,
                onTertiaryContainer = dynamic.onTertiaryContainer
            ) else LightScheme.copy(
                primary = dynamic.primary,
                onPrimary = dynamic.onPrimary,
                primaryContainer = dynamic.primaryContainer,
                onPrimaryContainer = dynamic.onPrimaryContainer,
                secondary = dynamic.secondary,
                onSecondary = dynamic.onSecondary,
                secondaryContainer = dynamic.secondaryContainer,
                onSecondaryContainer = dynamic.onSecondaryContainer,
                tertiary = dynamic.tertiary,
                onTertiary = dynamic.onTertiary,
                tertiaryContainer = dynamic.tertiaryContainer,
                onTertiaryContainer = dynamic.onTertiaryContainer
            )
        }
        dark -> DarkScheme
        else -> LightScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LumenTypography,
        shapes = LumenShapes,
        content = content
    )
}

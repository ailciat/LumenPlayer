package com.lumen.player.ui

import android.content.Context
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lumen.player.MainActivity
import com.lumen.player.data.MediaLibrary
import com.lumen.player.data.Prefs
import com.lumen.player.data.Settings
import com.lumen.player.data.VideoItem
import com.lumen.player.player.PlayQueue
import com.lumen.player.ui.library.FolderScreen
import com.lumen.player.ui.library.LibraryScreen
import com.lumen.player.ui.player.CompatScreen
import com.lumen.player.ui.player.PlayerScreen
import com.lumen.player.ui.settings.SettingsScreen
import java.io.File
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

object Route {
    const val LIBRARY = "library"
    const val PLAYER = "player"
    const val SETTINGS = "settings"
    const val FOLDER_ARG = "bucketId"
    const val FOLDER = "folder/{$FOLDER_ARG}"
    const val INDEX_ARG = "index"
    const val COMPAT = "compat/{$INDEX_ARG}"
    fun folder(bucketId: Long) = "folder/$bucketId"
    fun compat(index: Int) = "compat/$index"
}

/**
 * 统一用侧滑（shared-X-axis）：新页面从右侧整屏推入，旧页面往左让出 1/4 屏并淡出；
 * 返回时反向，播放页整屏滑回右侧、下面的页面从左侧落回。
 * 播放页是 SurfaceView，淡入淡出可能被系统合成器忽略，所以整屏位移是主动作，
 * 这样即使 alpha 不生效也能看清是「滑走」而不是「切断」。
 */
private const val RouteInMs = 320
private const val RouteOutMs = 240
private const val ParallaxDivisor = 4

@Composable
fun LumenRoot(
    activity: MainActivity,
    incoming: StateFlow<VideoItem?>,
    shortcutTarget: StateFlow<MainActivity.ShortcutTarget?>,
    inPictureInPicture: StateFlow<Boolean>,
    onConsumeIncoming: () -> Unit,
    onConsumeShortcut: () -> Unit
) {
    val navController = rememberNavController()
    val pending by incoming.collectAsStateWithLifecycle()
    val shortcut by shortcutTarget.collectAsStateWithLifecycle()
    val pip by inPictureInPicture.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // 其它 App 通过「打开方式」送进来的视频
    LaunchedEffect(pending) {
        val video = pending ?: return@LaunchedEffect
        PlayQueue.set(listOf(video), 0)
        navController.navigate(Route.PLAYER) { launchSingleTop = true }
        onConsumeIncoming()
    }

    // 桌面长按快捷方式。先清状态再解析，MediaStore 查询期间用户退回上一页也不会二次触发。
    LaunchedEffect(shortcut) {
        val target = shortcut ?: return@LaunchedEffect
        onConsumeShortcut()
        val video = if (target == MainActivity.ShortcutTarget.Resume) resumeVideo(context) else null
        if (video != null) {
            PlayQueue.set(listOf(video), 0)
            navController.navigate(Route.PLAYER) { launchSingleTop = true }
        } else {
            // 没权限 / 没记录 / 文件已删：安静地退回媒体库，不弹错误打断用户
            navController.openLibrary()
        }
    }

    NavHost(
        navController = navController,
        startDestination = Route.LIBRARY,
        enterTransition = {
            slideInHorizontally(tween(RouteInMs, easing = FastOutSlowInEasing)) { it } +
                fadeIn(tween(RouteOutMs, delayMillis = 80, easing = LinearOutSlowInEasing))
        },
        exitTransition = {
            slideOutHorizontally(tween(RouteInMs, easing = FastOutSlowInEasing)) { -it / ParallaxDivisor } +
                fadeOut(tween(RouteOutMs, easing = FastOutLinearInEasing))
        },
        popEnterTransition = {
            slideInHorizontally(tween(RouteInMs, easing = FastOutSlowInEasing)) { -it / ParallaxDivisor } +
                fadeIn(tween(RouteOutMs, delayMillis = 60, easing = LinearOutSlowInEasing))
        },
        popExitTransition = {
            slideOutHorizontally(tween(RouteInMs, easing = FastOutSlowInEasing)) { it } +
                fadeOut(tween(RouteOutMs, easing = FastOutLinearInEasing))
        }
    ) {
        composable(Route.LIBRARY) {
            LibraryScreen(
                onPlay = { videos, index ->
                    PlayQueue.set(videos, index)
                    navController.navigate(Route.PLAYER) { launchSingleTop = true }
                },
                // 长按卡片里的「用兼容模式播放」：照样建队，只是入口换成 libVLC 那一页，
                // 连播与进度记忆因此和主播放页完全一致
                onCompat = { videos, index ->
                    PlayQueue.set(videos, index)
                    navController.navigate(Route.compat(index)) { launchSingleTop = true }
                },
                onOpenFolder = { navController.navigate(Route.folder(it)) },
                onOpenSettings = { navController.navigate(Route.SETTINGS) }
            )
        }

        composable(
            route = Route.FOLDER,
            arguments = listOf(navArgument(Route.FOLDER_ARG) { type = NavType.LongType })
        ) { entry ->
            FolderScreen(
                bucketId = entry.arguments?.getLong(Route.FOLDER_ARG) ?: -1L,
                onBack = { navController.popBackStack() },
                onPlay = { videos, index ->
                    PlayQueue.set(videos, index)
                    navController.navigate(Route.PLAYER) { launchSingleTop = true }
                },
                // 长按卡片里的「用兼容模式播放」：与视频库同一套建队方式，连播与进度记忆都对得上
                onCompat = { videos, index ->
                    PlayQueue.set(videos, index)
                    navController.navigate(Route.compat(index)) { launchSingleTop = true }
                }
            )
        }

        composable(Route.PLAYER) {
            val settings by Prefs.settings(activity)
                .collectAsStateWithLifecycle(initialValue = Settings())
            // 「始终使用兼容模式」：整页直接交给 libVLC，ExoPlayer 那一套不建
            if (settings.compatAlways) {
                CompatScreen(
                    activity = activity,
                    onBack = { navController.popBackStack() }
                )
            } else {
                PlayerScreen(
                    activity = activity,
                    inPictureInPicture = pip,
                    onCompat = { index ->
                        navController.navigate(Route.compat(index)) {
                            launchSingleTop = true
                            // 顶掉播放页而不是压在上面：兼容页退出时会清队列（它自己那份要还给媒体库），
                            // 留着播放页在栈里，返回就落进一个队列为空的黑屏壳子
                            popUpTo(Route.PLAYER) { inclusive = true }
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }

        composable(
            route = Route.COMPAT,
            arguments = listOf(navArgument(Route.INDEX_ARG) {
                type = NavType.IntType
                defaultValue = -1
            })
        ) { entry ->
            CompatScreen(
                activity = activity,
                startIndex = entry.arguments?.getInt(Route.INDEX_ARG) ?: -1,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Route.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}

/**
 * 「继续观看」快捷方式的选片规则。
 * positions 是从 DataStore 拼出来的 Map，没有写入顺序可言，退而求其次：在「有进度的视频」里
 * 取 modifiedAt 最大的那一条 —— 最近动过的那部，最可能就是看到一半还想接着看的。
 * 没权限、没记录、或对应文件已经不在了都返回 null，由调用侧退回媒体库。
 */
private suspend fun resumeVideo(context: Context): VideoItem? = runCatching {
    // 没授权时 MediaLibrary.videos() 的 callbackFlow 一条都不会发，先挡掉免得协程挂死
    if (!MediaLibrary.hasPermission(context)) return@runCatching null
    val positions = Prefs.positions(context).first()
    if (positions.isEmpty()) return@runCatching null
    // 与媒体库焦点区同一套规则：有「最后播放时间」就按它，老记录（升级前只有 pos_）退回修改时间
    val played = Prefs.lastPlayed(context).first()
    MediaLibrary(context).videos().first()
        .filter { positions.containsKey(it.id) }
        .filter { it.stillOnDisk() }
        .maxWithOrNull(
            compareByDescending<VideoItem> { played[it.id] ?: Long.MIN_VALUE }
                .thenByDescending { it.modifiedAt }
        )
}.getOrNull()

/**
 * MediaStore 的行会滞后（文件被别的 App 移走、存储被卸载），进度还在但本体已经点不开。
 * 只对有本地路径的记录实查一次，网络 / SAF 来源交给播放页自己报错。
 */
private fun VideoItem.stillOnDisk(): Boolean {
    val path = dataPath ?: return true
    return runCatching { File(path).exists() }.getOrDefault(true)
}

/**
 * 回到媒体库而不是再压一层：LIBRARY 是 startDestination，必然还在栈里，
 * 从设置页 / 播放页直接 pop 回去，用户按返回才会出 App 而不是又撞回原来的页面。
 */
private fun NavHostController.openLibrary() {
    if (currentDestination?.route == Route.LIBRARY) return
    if (!popBackStack(Route.LIBRARY, inclusive = false)) {
        navigate(Route.LIBRARY) { launchSingleTop = true }
    }
}


package com.lumen.player.ui.library

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModelProvider
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lumen.player.R
import com.lumen.player.data.MediaLibrary
import com.lumen.player.data.SortField
import com.lumen.player.data.VideoFolder
import com.lumen.player.data.VideoItem
import com.lumen.player.data.rememberVideoThumbnail
import com.lumen.player.ui.theme.LumenMedia
import com.lumen.player.ui.theme.LumenMotion
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.util.Format
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(
    onPlay: (videos: List<VideoItem>, index: Int) -> Unit,
    onOpenFolder: (Long) -> Unit,
    onCompat: (videos: List<VideoItem>, index: Int) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val factory = remember(context) {
        ViewModelProvider.AndroidViewModelFactory.getInstance(context.applicationContext as Application)
    }
    val viewModel: LibraryViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    // 回到前台补扫一次：从文件管理器 / 浏览器 / USB 拷贝回来的新视频，
    // ContentObserver 经常收不到通知，不补这一刀就只能等下次重开 App。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshIfStale()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 只剩影片 / 文件夹两个视图：「继续观看」已经上移到影片页顶部的焦点区，
    // 三选一的标签栏在这里既难读又白占一行。
    var foldersView by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        // 结果 Map 不重要：有没有授权下一步问 MediaStore 就知道，这里只要把整条订阅重来
        viewModel.refresh()
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: context.getString(R.string.tab_videos)
        onPlay(listOf(MediaLibrary.remoteItem(context, uri, name)), 0)
    }

    // 横屏竖向空间紧张，标题与标签栏各压扁一档（用窗口实际高度，分屏时也跟着走）
    val compact = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp() < 480.dp
    }

    // 顶栏改成浮层：列表铺满整屏、卡片能一路滑进状态栏后面，
    // 而「不被系统栏和标题挡住」这件事交给 contentPadding 去做。
    var barHeight by remember { mutableIntStateOf(0) }
    // 两个视图各存各的滚动位置，顶栏背板强度直接从当前这个 state 读（见 headerScrimProgress）。
    val videosGrid = rememberLazyGridState()
    val foldersGrid = rememberLazyGridState()
    val ptrState = rememberPullToRefreshState()
    // 长按卡片唤出的操作面板（详情窗是它内部的一层，见 CardActionHost）
    var sheet by remember { mutableStateOf<CardSheet?>(null) }
    val topPadding = with(LocalDensity.current) { barHeight.toDp() } +
        (if (compact) LumenSpacing.xs else LumenSpacing.m)
    // 导航栏的高度同样只进 contentPadding，滚到底时卡片仍会从导航栏下面穿过
    val bottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
        LumenSpacing.gridPadding

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { insets ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(insets)
        ) {
            AnimatedContent(
                targetState = foldersView,
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopStart,
                label = "libraryViews",
                transitionSpec = {
                    val direction = if (targetState) 1 else -1
                    (
                        slideInHorizontally(LumenMotion.slide<IntOffset>()) { width ->
                            direction * width / 4
                        } + fadeIn(tween<Float>(LumenMotion.TAB_MS))
                        ) togetherWith (
                        slideOutHorizontally(LumenMotion.slide<IntOffset>()) { width ->
                            -direction * width / 4
                        } + fadeOut(tween<Float>(LumenMotion.TAB_MS))
                        )
                }
            ) { folders ->
                // 下拉刷新只在网格真的能滚的时候有意义（静态空状态 / 无权限页不派发嵌套滚动，
                // 拉不动是正常的），刷新按钮因此保留着，滚动中也能用。
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = viewModel::refresh,
                    // 必须把外面这只 state 交进去：Indicator 读的就是它。
                    // 让 PullToRefreshBox 自己 remember 一只的话，下拉进度写在盒子内部那份状态里，
                    // 指示器全程不动，直到松手 isRefreshing 翻成 true 才突然闪出来。
                    state = ptrState,
                    modifier = Modifier.fillMaxSize(),
                    indicator = {
                        // 指示器默认贴在容器顶边，可这一页顶边就是浮层标题区（此刻背板还是透明的），
                        // 转圈会和标题字叠一起。按顶栏实测高度往下挪，正好落在列表起始处上方。
                        PullToRefreshDefaults.Indicator(
                            state = ptrState,
                            isRefreshing = state.refreshing,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = topPadding)
                        )
                    }
                ) {
                    LibraryContent(
                        folders = folders,
                        state = state,
                        gridState = if (folders) foldersGrid else videosGrid,
                        topPadding = topPadding,
                        bottomPadding = bottomPadding,
                        onPlay = onPlay,
                        onOpenFolder = onOpenFolder,
                        onGrant = { permissionLauncher.launch(MediaLibrary.permissions) },
                        onOpenFile = { openDocumentLauncher.launch(arrayOf("*/*")) },
                        onMore = { list, i -> sheet = CardSheet(list[i], list, i) }
                    )
                }
            }

            LibraryTopBar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { barHeight = it.height },
                scrimState = if (foldersView) foldersGrid else videosGrid,
                state = state,
                compact = compact,
                searching = searching,
                foldersView = foldersView,
                onSearch = { searching = !searching },
                onQuery = viewModel::setQuery,
                onSort = { showSortSheet = true },
                onRefresh = { viewModel.refresh() },
                onSettings = onOpenSettings,
                onViewChange = { foldersView = it }
            )
        }

        SortDialog(
            visible = showSortSheet,
            sort = state.sort,
            ascending = state.ascending,
            onSelect = { viewModel.setSort(it); showSortSheet = false },
            onToggleOrder = { viewModel.toggleOrder() },
            onDismiss = { showSortSheet = false }
        )

        CardActionHost(
            sheet = sheet,
            hasProgress = sheet?.let { state.positions.containsKey(it.video.id) } == true,
            onCompat = { list, index ->
                // 交的是这份列表与这个下标：兼容页照同一份队列建队，连播才对得上
                sheet = null
                onCompat(list, index)
            },
            onClearProgress = { video -> viewModel.clearProgress(video.id) },
            onDismiss = { sheet = null }
        )
    }
}

/**
 * 顶栏背板强度：0f = 完全透明（停在顶部，画面一路铺到状态栏），1f = 实色栏 + 底边细线。
 *
 * 这里直接问网格自己「还能不能往回滚」，而不是用 nestedScroll 去累计滚了多少：
 * 累计值只要漏掉一次回调（列表不在那条嵌套滚动链上、或第一帧之前就已经在滚）
 * 就会永远停在 0，于是卡片从顶栏底下一直压到标题上——真机上看到的正是这个。
 * canScrollBackward 是网格每次布局自己写回的快照状态：拖拽、fling、回弹、
 * 内容变短都跟得上，且只在「离没离开顶部」翻转时触发重组，不用逐帧重画顶栏。
 */
@Composable
internal fun headerScrimProgress(scrimState: LazyGridState): Float {
    val progress by animateFloatAsState(
        targetValue = if (scrimState.canScrollBackward) 1f else 0f,
        animationSpec = tween(LumenMotion.ENTER_MS),
        label = "headerScrim"
    )
    return progress
}

/** 浮在列表之上的标题区：滚起来之后是一整块**实色**栏 + 一条底边细线，内容从栏下面穿过去时
 * 会被这条边干净地切住；停在顶部时背板完全透明，画面一路铺到状态栏。 */
@Composable
private fun LibraryTopBar(
    scrimState: LazyGridState,
    state: LibraryUiState,
    compact: Boolean,
    searching: Boolean,
    foldersView: Boolean,
    onSearch: () -> Unit,
    onQuery: (String) -> Unit,
    onSort: () -> Unit,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
    onViewChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    // 强度本身已经是一段 160ms 的动画，颜色直接按它取 alpha，别再套一层 animateColorAsState
    // （两层缓动叠起来背板会慢半拍，卡片都已经压上来了颜色还没到位）。
    val progress = headerScrimProgress(scrimState)
    val tone = scheme.surface.copy(alpha = progress)
    // 分界线跟背板同时出现：没有它，实色栏和下面滚动的卡片只差一个颜色差，
    // 深色主题上几乎看不出来，就是用户说的「顶到上面去了、分界不明显」
    val hairline = scheme.outlineVariant.copy(alpha = progress)
    Column(
        modifier
            .fillMaxWidth()
            // 背板排在 statusBarsPadding 之前，才能一路铺到状态栏底下。
            // 这里不再是「下缘淡出」的渐变——半透明下缘正是让卡片看起来穿过来的原因。
            .background(tone)
            .statusBarsPadding()
    ) {
        LibraryHeader(
            videoCount = state.videos.size,
            folderCount = state.folders.size,
            searching = searching,
            compact = compact,
            onSearch = onSearch,
            onSort = onSort,
            onRefresh = onRefresh,
            onSettings = onSettings
        )

        AnimatedVisibility(
            visible = searching,
            enter = fadeIn(LumenMotion.enter<Float>()) + expandVertically(LumenMotion.enter<IntSize>()),
            exit = fadeOut(LumenMotion.exit<Float>()) + shrinkVertically(LumenMotion.exit<IntSize>())
        ) {
            SearchField(
                query = state.query,
                onChange = onQuery,
                onClear = { onQuery("") }
            )
        }

        // 输入框收了、过滤词还在：必须把这枚胶囊摆出来。以前收起搜索会顺手清空关键词，
        // 于是「我刚才筛的那批片」无声无息变回全量，看着像列表自己跳了；
        // 现在保留过滤并明示，要清就在胶囊上点 ×。
        // 位置跟着搜索框那一格——收起后如果跑到分段控件下面，用户找不着北。
        AnimatedVisibility(
            visible = !searching && state.query.isNotBlank(),
            enter = fadeIn(LumenMotion.enter<Float>()) + expandVertically(LumenMotion.enter<IntSize>()),
            exit = fadeOut(LumenMotion.exit<Float>()) + shrinkVertically(LumenMotion.exit<IntSize>())
        ) {
            FilterHint(
                query = state.query,
                onExpand = onSearch,
                onClear = { onQuery("") }
            )
        }

        Spacer(Modifier.height(if (compact) LumenSpacing.xs else LumenSpacing.m))

        LumenTabBar(
            labels = listOf(
                stringResource(R.string.tab_videos),
                stringResource(R.string.tab_folders)
            ),
            selected = if (foldersView) 1 else 0,
            compact = compact,
            onSelect = { onViewChange(it == 1) }
        )

        // 底边留一点呼吸空间，让分段控件不贴着那条线
        Spacer(Modifier.height(if (compact) LumenSpacing.s else LumenSpacing.m))
        HorizontalDivider(thickness = 1.dp, color = hairline)
    }
}

/** 过滤提示胶囊：点文字重新展开改词，点 × 清掉过滤。 */
@Composable
private fun FilterHint(
    query: String,
    onExpand: () -> Unit,
    onClear: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = LumenSpacing.l, vertical = LumenSpacing.xs)
            .clip(RoundedCornerShape(50))
            .background(scheme.secondaryContainer)
            .clickable(onClick = onExpand)
            .padding(start = LumenSpacing.m, end = LumenSpacing.xs, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Outlined.Search,
            contentDescription = null,
            tint = scheme.onSecondaryContainer,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(LumenSpacing.s))
        Text(
            stringResource(R.string.filter_showing, query),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            // 命中区比图形大一圈，顶栏上这颗 × 点不准很烦
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onClear),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.filter_clear),
                tint = scheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** 视频库标题区：竖屏两行大标题，横屏压成一行，把竖向空间还给内容。 */
@Composable
private fun LibraryHeader(
    videoCount: Int,
    folderCount: Int,
    searching: Boolean,
    compact: Boolean,
    onSearch: () -> Unit,
    onSort: () -> Unit,
    onRefresh: () -> Unit,
    onSettings: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val chipSize = if (compact) 40.dp else 44.dp
    val chipIcon = if (compact) 20.dp else 22.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (compact) LumenSpacing.l else LumenSpacing.xl,
                end = LumenSpacing.l,
                top = if (compact) LumenSpacing.m else LumenSpacing.l
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (compact) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.library_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (videoCount > 0) {
                    Spacer(Modifier.width(LumenSpacing.s))
                    Text(
                        pluralStringResource(R.plurals.videos_count, videoCount, videoCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    DotSeparator()
                    Text(
                        "$folderCount ${stringResource(R.string.tab_folders)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        } else {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.library_title),
                    style = MaterialTheme.typography.displaySmall,
                    color = scheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (videoCount > 0) {
                    Spacer(Modifier.height(LumenSpacing.xs))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            pluralStringResource(R.plurals.videos_count, videoCount, videoCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                        DotSeparator()
                        Text(
                            "$folderCount ${stringResource(R.string.tab_folders)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        ActionChip(
            icon = Icons.Outlined.Search,
            description = stringResource(R.string.search),
            active = searching,
            size = chipSize,
            iconSize = chipIcon,
            onClick = onSearch
        )
        Spacer(Modifier.width(LumenSpacing.xs))
        ActionChip(
            icon = Icons.Outlined.Refresh,
            description = stringResource(R.string.library_refresh),
            active = false,
            size = chipSize,
            iconSize = chipIcon,
            onClick = onRefresh
        )
        Spacer(Modifier.width(LumenSpacing.xs))
        ActionChip(
            icon = Icons.AutoMirrored.Outlined.Sort,
            description = stringResource(R.string.sort_by),
            active = false,
            size = chipSize,
            iconSize = chipIcon,
            onClick = onSort
        )
        Spacer(Modifier.width(LumenSpacing.xs))
        ActionChip(
            icon = Icons.Outlined.Settings,
            description = stringResource(R.string.settings),
            active = false,
            size = chipSize,
            iconSize = chipIcon,
            onClick = onSettings
        )
    }
}

/** 搜索框：填充式胶囊，不用描边。展开即自动聚焦并呼出键盘。 */
@Composable
private fun SearchField(
    query: String,
    onChange: (String) -> Unit,
    onClear: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val container = scheme.surfaceContainerHigh
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        // AnimatedVisibility 是先组合、下一帧才把节点挂进布局树，这一帧必须等：
        // 提前 requestFocus 会抛「FocusRequester is not initialized」。
        withFrameNanos { }
        runCatching { focusRequester.requestFocus() }
        // 程序化聚焦不带 touch 来源，系统不会自己弹键盘，得显式 show 一次
        keyboard?.show()
    }
    TextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .padding(horizontal = LumenSpacing.l, vertical = LumenSpacing.m),
        placeholder = { Text(stringResource(R.string.search), style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(22.dp)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClear),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.close),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = RoundedCornerShape(50),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            disabledContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            cursorColor = scheme.primary,
            focusedTextColor = scheme.onBackground,
            unfocusedTextColor = scheme.onBackground,
            focusedPlaceholderColor = scheme.onSurfaceVariant,
            unfocusedPlaceholderColor = scheme.onSurfaceVariant,
            focusedLeadingIconColor = scheme.onSurfaceVariant,
            unfocusedLeadingIconColor = scheme.onSurfaceVariant,
            focusedTrailingIconColor = scheme.onSurfaceVariant,
            unfocusedTrailingIconColor = scheme.onSurfaceVariant
        )
    )
}

/** 自绘分段控件：滑块在标签下方移动，不使用 Tab 的默认指示条。 */
@Composable
private fun LumenTabBar(
    labels: List<String>,
    selected: Int,
    compact: Boolean,
    onSelect: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var innerWidth by remember { mutableIntStateOf(0) }
    val shift by animateFloatAsState(
        targetValue = if (innerWidth == 0 || labels.isEmpty()) 0f
        else innerWidth.toFloat() * selected / labels.size,
        animationSpec = LumenMotion.snappy<Float>(),
        label = "tabShift"
    )
    // 亮色主题下用最低的容器色当滑块（接近白色），暗色主题下借用一个明确的深色块
    val indicatorColor = if (scheme.surfaceContainerLowest.luminance() > scheme.surfaceContainerHigh.luminance()) {
        scheme.surfaceContainerLowest
    } else {
        Color(0xFF2A2E39)
    }
    val pill = RoundedCornerShape(50)

    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = LumenSpacing.l)
            .height(if (compact) 32.dp else 40.dp)
            .clip(pill)
            .background(scheme.surfaceContainerHigh)
            .padding(LumenSpacing.xs)
            .onSizeChanged { innerWidth = it.width }
    ) {
        Box(
            Modifier
                .offset { IntOffset(shift.roundToInt(), 0) }
                .fillMaxHeight()
                .fillMaxWidth(1f / labels.size)
                .clip(pill)
                .background(indicatorColor)
        )
        Row(Modifier.matchParentSize()) {
            labels.forEachIndexed { index, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pill)
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (index == selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (index == selected) scheme.primary else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryContent(
    folders: Boolean,
    state: LibraryUiState,
    gridState: LazyGridState,
    onMore: (videos: List<VideoItem>, index: Int) -> Unit,
    topPadding: Dp,
    bottomPadding: Dp,
    onPlay: (List<VideoItem>, Int) -> Unit,
    onOpenFolder: (Long) -> Unit,
    onGrant: () -> Unit,
    onOpenFile: () -> Unit
) {
    val videos = state.visibleVideos
    val listEmpty = if (folders) state.folders.isEmpty() else videos.isEmpty()

    when {
        !state.hasPermission -> StaticArea(
            state = state,
            topPadding = topPadding,
            onGrant = onGrant
        ) {
            EmptyState(
                icon = Icons.Filled.Info,
                text = stringResource(R.string.empty_no_permission),
                subtitle = stringResource(R.string.permission_denied_permanent),
                primaryLabel = stringResource(R.string.grant_permission),
                onPrimary = onGrant,
                secondaryLabel = stringResource(R.string.open_file),
                onSecondary = onOpenFile
            )
        }

        state.loading -> ShimmerGrid(topPadding, bottomPadding)

        // 空列表也得把「部分授权」横幅留住，否则用户只会看到一片空白，
        // 完全不知道是权限只给了一半导致的。
        listEmpty -> StaticArea(
            state = state,
            topPadding = topPadding,
            onGrant = onGrant
        ) {
            EmptyState(
                icon = emptyIcon(folders, state.query),
                text = emptyText(folders, state.query),
                primaryLabel = if (state.query.isBlank() || folders) stringResource(R.string.open_file) else null,
                onPrimary = onOpenFile
            )
        }

        folders -> FolderList(
            folders = state.folders,
            onOpen = onOpenFolder,
            state = gridState,
            topPadding = topPadding,
            bottomPadding = bottomPadding,
            header = { ListHeader(state, queue = emptyList(), showFocus = false, onPlay = onPlay, onGrant = onGrant) }
        )

        else -> VideoGrid(
            videos = videos,
            positions = state.positions,
            onPlay = onPlay,
            state = gridState,
            onMore = onMore,
            topPadding = topPadding,
            bottomPadding = bottomPadding,
            header = { ListHeader(state, queue = videos, showFocus = true, onPlay = onPlay, onGrant = onGrant) }
        )
    }
}

/**
 * 列表第一行（跨整行）：部分授权横幅 + 「继续观看」焦点区。
 * 放在网格内部而不是浮在列表上方，它们才会跟着内容一起滚走，
 * 不至于永久吃掉首屏，也让卡片有机会滑到状态栏后面。
 */
@Composable
private fun ListHeader(
    state: LibraryUiState,
    queue: List<VideoItem>,
    showFocus: Boolean,
    onPlay: (List<VideoItem>, Int) -> Unit,
    onGrant: () -> Unit
) {
    Column {
        if (state.partialAccess) {
            PartialAccessBanner(onExpand = onGrant, modifier = Modifier.padding(bottom = LumenSpacing.m))
        }
        if (showFocus) {
            ContinueWatchingRow(
                focus = state.resumeFocus,
                queue = queue,
                positions = state.positions,
                onPlay = onPlay
            )
        }
    }
}

/** 不滚动的界面（空状态 / 无权限）：留出顶栏高度，顺带把横幅排在上面。 */
@Composable
private fun StaticArea(
    state: LibraryUiState,
    topPadding: Dp,
    onGrant: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(top = topPadding)) {
        if (state.partialAccess) {
            PartialAccessBanner(
                onExpand = onGrant,
                modifier = Modifier.padding(
                    start = LumenSpacing.l,
                    end = LumenSpacing.l,
                    top = LumenSpacing.m
                )
            )
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

private fun emptyIcon(folders: Boolean, query: String): ImageVector = when {
    folders -> Icons.Filled.Folder
    query.isNotBlank() -> Icons.Filled.SearchOff
    else -> Icons.Filled.OndemandVideo
}

@Composable
private fun emptyText(folders: Boolean, query: String): String = when {
    folders || query.isBlank() -> stringResource(R.string.empty_no_videos)
    else -> stringResource(R.string.no_search_result)
}

/** 视频网格。 */
@Composable
fun VideoGrid(
    videos: List<VideoItem>,
    positions: Map<Long, Long>,
    onPlay: (List<VideoItem>, Int) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    onMore: ((videos: List<VideoItem>, index: Int) -> Unit)? = null,
    topPadding: Dp = LumenSpacing.gridPadding,
    bottomPadding: Dp = topPadding,
    header: (@Composable () -> Unit)? = null
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = LumenSpacing.posterMinWidth),
        state = state,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LumenSpacing.gridPadding,
            end = LumenSpacing.gridPadding,
            top = topPadding,
            bottom = bottomPadding
        ),
        horizontalArrangement = Arrangement.spacedBy(LumenSpacing.gridGap),
        verticalArrangement = Arrangement.spacedBy(LumenSpacing.xl),
    ) {
        if (header != null) {
            // 跨整行的头一行：和卡片同一个滚动容器，才能一起滚进状态栏后面
            item(key = "listHeader", span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        gridItemsIndexed(videos, key = { _, video -> video.id }) { index, video ->
            PosterCard(
                video = video,
                positionMs = positions[video.id],
                onClick = { onPlay(videos, index) },
                onLongClick = onMore?.let { more -> { more(videos, index) } },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * 海报卡片：16:9 缩略图 + 画质/观看状态角标 + 时长 + 续播进度 + 标题 + 元信息。
 */
@Composable
fun PosterCard(
    video: VideoItem,
    positionMs: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    titleMaxLines: Int = 2,
    showMeta: Boolean = true,
    // 放在 modifier 之后：ModifierParameter 这条 lint 要求 modifier 是第一个可选参数
    onLongClick: (() -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    // 进度取原始比值：判断「看过没有 / 看完没有」都得拿真值，画条时再补最小宽度
    val fraction = if (positionMs != null && video.durationMs > 0) {
        (positionMs.toFloat() / video.durationMs).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier
            .lumenPress(interaction, 0.97f)
            .clip(MaterialTheme.shapes.small)
            // 长按得真震一下：不震的话「呼出菜单」和「按久了没反应」手感上分不开
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick?.let { action ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        action()
                    }
                }
            )
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(LumenMedia.posterRatio)
        ) {
            PosterImage(video.uri)

            // 画面上只留三样：左上 HDR（且仅有 HDR 时）、右上观看状态、右下时长。
            // 原来四角全压满，最小 132dp 宽的卡上封面的可视面积被角标吃掉一大截；
            // 画质与封装挪到标题下面一行，见下方 meta。
            if (video.hdrTypes != 0) {
                OverlayChip(
                    stringResource(R.string.badge_hdr),
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                )
            }
            WatchMark(fraction.takeIf { it > 0f }, Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (video.durationMs > 0) {
                val duration = Format.duration(video.durationMs / 1000)
                if (duration.isNotEmpty()) {
                    OverlayChip(
                        duration,
                        Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    )
                }
            }
            if (fraction > 0f) {
                // 只播了几秒也要看得见：给条一个最小宽度，否则像漏画了一格
                ProgressLine(
                    fraction.coerceAtLeast(0.02f),
                    Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        Spacer(Modifier.height(LumenSpacing.s))
        Text(
            video.displayName,
            style = MaterialTheme.typography.titleSmall.copy(lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = titleMaxLines,
            minLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (showMeta) {
            // 定高一行，不再用 FlowRow：换行会让同一屏里的卡片高矮不齐。
            // 顺序按「先看是什么再看多大」排，窄屏被省略号截掉的是尾部的日期。
            val meta = listOfNotNull(
                video.fileExtension.takeIf { it.isNotEmpty() },
                resolutionLabel(video.width, video.height),
                if (video.sizeBytes > 0) Format.size(video.sizeBytes) else null,
                Format.date(video.modifiedAt / 1000).takeIf { it.isNotEmpty() }
            )
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(LumenSpacing.xs))
                Text(
                    meta.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(LumenSpacing.xs))
    }
}

/** 缩略图本体，取不到帧时留占位块，取到后交叉淡入。 */
@Composable
internal fun PosterImage(uri: Uri, modifier: Modifier = Modifier) {
    val bitmap = rememberVideoThumbnail(uri)
    // 只留一个 alpha 动画：原来是两个 AnimatedVisibility 各挂一对 fadeIn/fadeOut，
    // 快速滑动大库时每张卡多两组动画节点与两层子组合，换来的只是占位图的淡出——
    // 让占位图一直在那儿、封面淡上来盖住它，视觉上一样，节点少一半。
    val shown by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = tween(LumenMotion.CROSSFADE_MS),
        label = "posterFade"
    )

    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.OndemandVideo,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(28.dp)
        )
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = shown },
                contentScale = ContentScale.Crop
            )
        }
    }
}

/** 海报上的半透明角标（时长 / 分辨率 / 数量）。 */
@Composable
internal fun OverlayChip(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x9E000000))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * 左上角的画质徽章：分辨率与 HDR 各一枚，取不到就不占位。
 * hdrTypes 是位掩码，非 0 就说明 MediaStore 认出了某种 HDR 传输格式。
 */
@Composable
internal fun QualityBadges(video: VideoItem, modifier: Modifier = Modifier) {
    val label = resolutionLabel(video.width, video.height)
    val hdr = video.hdrTypes != 0
    if (label == null && !hdr) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(LumenSpacing.xs)) {
        if (label != null) OverlayChip(label)
        if (hdr) OverlayChip(stringResource(R.string.badge_hdr))
    }
}

/**
 * 卡片底部的细进度条：半透明白做轨道、primary 做填充，两端都收圆。
 * 视频网格与焦点区共用同一条，避免同一个 App 里出现两种进度条。
 */
@Composable
internal fun ProgressLine(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp
) {
    val pill = RoundedCornerShape(50)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(pill)
            .background(Color(0x59FFFFFF))
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(pill)
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

/**
 * 右上角的观看状态：看过的是实心点，看完（>=97%）换成细环，没看过什么都不画。
 * 记号只有 7dp，语义交给 contentDescription——读屏和视觉上说的是同一套话。
 */
@Composable
internal fun WatchMark(fraction: Float?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val done = fraction != null && fraction >= LibraryUiState.FINISHED_FRACTION
    val label = stringResource(
        if (fraction == null) R.string.state_unwatched else R.string.state_watched
    )
    Box(
        modifier
            .size(7.dp)
            .semantics(mergeDescendants = true) { contentDescription = label }
    ) {
        if (fraction != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(CircleShape)
                    .background(if (done) Color.Transparent else scheme.primary)
                    .border(if (done) 1.5.dp else 1.dp, if (done) scheme.primary else Color(0x66000000), CircleShape)
            )
        }
    }
}

/** 竖屏视频不标分辨率，避免和观感冲突。 */
internal fun resolutionLabel(width: Int, height: Int): String? {
    if (width <= 0 || height <= 0 || width < height) return null
    val short = minOf(width, height)
    return when {
        short >= 2160 -> "2160p"
        short >= 1440 -> "1440p"
        short >= 1080 -> "1080p"
        short >= 720 -> "720p"
        short >= 480 -> "480p"
        else -> null
    }
}

/** 元信息胶囊：大小 / 日期各自成段，中间用圆点隔开，不做字符串拼接。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MetaChips(parts: List<String>, modifier: Modifier = Modifier) {
    val visible = parts.filter { it.isNotEmpty() }
    if (visible.isEmpty()) return
    val scheme = MaterialTheme.colorScheme

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(LumenSpacing.xs)
    ) {
        visible.forEachIndexed { index, part ->
            if (index > 0) {
                Box(
                    Modifier
                        .size(3.dp)
                        .align(Alignment.CenterVertically)
                        .clip(CircleShape)
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.55f))
                )
            }
            Text(
                part,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 文件夹网格：叠层卡片 + 封面缩略图 + 数量角标，比例与影片卡一致。 */
@Composable
fun FolderList(
    folders: List<VideoFolder>,
    onOpen: (Long) -> Unit,
    state: LazyGridState = rememberLazyGridState(),
    topPadding: Dp = LumenSpacing.gridPadding,
    bottomPadding: Dp = topPadding,
    header: (@Composable () -> Unit)? = null
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = LumenSpacing.folderMinWidth),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LumenSpacing.gridPadding,
            end = LumenSpacing.gridPadding,
            top = topPadding,
            bottom = bottomPadding
        ),
        horizontalArrangement = Arrangement.spacedBy(LumenSpacing.gridGap),
        verticalArrangement = Arrangement.spacedBy(LumenSpacing.xl),
    ) {
        if (header != null) {
            item(key = "listHeader", span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        gridItemsIndexed(folders, key = { _, folder -> folder.bucketId }) { _, folder ->
            FolderTile(folder, onOpen)
        }
    }
}

@Composable
private fun FolderTile(folder: VideoFolder, onOpen: (Long) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.small
    val ghost = MaterialTheme.colorScheme.surfaceContainerHigh

    Column(
        Modifier
            .fillMaxWidth()
            .lumenPress(interaction, 0.97f)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = ripple()) { onOpen(folder.bucketId) }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(LumenMedia.posterRatio)
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .offset(y = 6.dp)
                    .scale(0.92f)
                    .clip(shape)
                    .background(ghost.copy(alpha = 0.35f))
            )
            Box(
                Modifier
                    .matchParentSize()
                    .offset(y = 3.dp)
                    .scale(0.96f)
                    .clip(shape)
                    .background(ghost.copy(alpha = 0.6f))
            )
            Box(
                Modifier
                    .matchParentSize()
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                folder.coverUri?.let { PosterImage(it) }
                Box(Modifier.matchParentSize().background(Color(0x66000000)))

                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(LumenSpacing.s),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Folder,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(LumenSpacing.xs))
                    Text(
                        folder.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                OverlayChip(
                    pluralStringResource(R.plurals.videos_count, folder.count, folder.count),
                    Modifier.align(Alignment.TopEnd).padding(6.dp)
                )
            }
        }
        Spacer(Modifier.height(LumenSpacing.m))
    }
}

@Composable
internal fun DotSeparator() {
    Spacer(Modifier.width(LumenSpacing.s))
    Box(
        Modifier
            .size(3.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
    )
    Spacer(Modifier.width(LumenSpacing.s))
}

/** 加载中的骨架屏：一层扫过的高光，不依赖任何三方库。 */
@Composable
internal fun ShimmerGrid(
    topPadding: Dp = LumenSpacing.gridPadding,
    bottomPadding: Dp = topPadding
) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "shimmer")
    val slide by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerSlide"
    )
    val base = scheme.surfaceContainerHigh
    val highlight = scheme.surfaceContainerHighest
    val center = slide * 720f
    val brush = Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(center - 360f, 0f),
        end = Offset(center + 360f, 0f)
    )

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = LumenSpacing.posterMinWidth),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(LumenSpacing.gridPadding),
        horizontalArrangement = Arrangement.spacedBy(LumenSpacing.gridGap),
        verticalArrangement = Arrangement.spacedBy(LumenSpacing.xl),
        userScrollEnabled = false
    ) {
        items(6) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(LumenMedia.posterRatio)
                    .clip(MaterialTheme.shapes.small)
                    .background(brush)
            )
        }
    }
}

/** 顶栏图标按钮：默认无底，激活/按下时才出现容器色，避免三个灰色圆块。 */
@Composable
internal fun ActionChip(
    icon: ImageVector,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    val pressed by interaction.collectIsPressedAsState()
    val container by animateColorAsState(
        targetValue = when {
            active -> scheme.secondaryContainer
            pressed -> scheme.surfaceContainerHigh
            else -> Color.Transparent
        },
        animationSpec = tween(LumenMotion.ENTER_MS),
        label = "actionContainer"
    )
    val tint by animateColorAsState(
        targetValue = if (active) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        animationSpec = tween(LumenMotion.ENTER_MS),
        label = "actionTint"
    )

    Box(
        Modifier
            .size(size)
            .lumenPress(interaction, 0.9f)
            .clip(CircleShape)
            .background(container)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/** 按下时整体轻微收缩，与卡片共用一套 spring。 */
@Composable
internal fun Modifier.lumenPress(
    interactionSource: MutableInteractionSource,
    scale: Float
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val target by animateFloatAsState(
        targetValue = if (pressed) scale else 1f,
        animationSpec = LumenMotion.pressScale<Float>(),
        label = "press"
    )
    return this.graphicsLayer {
        scaleX = target
        scaleY = target
    }
}

/** 「仅所选视频」授权提示条。 */
@Composable
internal fun PartialAccessBanner(
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surfaceContainerHigh)
            .padding(horizontal = LumenSpacing.m, vertical = LumenSpacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.Info,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(LumenSpacing.s))
        Text(
            stringResource(R.string.partial_access_hint),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(LumenSpacing.s))
        Text(
            stringResource(R.string.expand_access),
            style = MaterialTheme.typography.labelLarge,
            color = scheme.primary,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onExpand)
                .padding(horizontal = LumenSpacing.s, vertical = 6.dp)
        )
    }
}

@Composable
internal fun EmptyState(
    icon: ImageVector,
    text: String,
    subtitle: String? = null,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = LumenSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(120.dp)
                    .background(
                        Brush.radialGradient(
                            listOf(scheme.primary.copy(alpha = 0.18f), Color.Transparent)
                        )
                    )
            )
            Box(
                Modifier
                    .size(90.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = scheme.secondary,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            color = scheme.onBackground,
            textAlign = TextAlign.Center
        )
        if (subtitle != null) {
            Spacer(Modifier.height(LumenSpacing.s))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        if (primaryLabel != null && onPrimary != null) {
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = onPrimary,
                shape = RoundedCornerShape(50),
                modifier = Modifier.height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary
                )
            ) {
                Text(primaryLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
        if (secondaryLabel != null && onSecondary != null) {
            Spacer(Modifier.height(LumenSpacing.m))
            TextButton(onClick = onSecondary) {
                Text(secondaryLabel, style = MaterialTheme.typography.labelLarge, color = scheme.primary)
            }
        }
    }
}

/** 长按卡片选中的那一条：连所在队列与下标一起存，兼容模式要照同一份队列建队。 */
internal class CardSheet(val video: VideoItem, val queue: List<VideoItem>, val index: Int)

/**
 * 长按卡片之后的一整套浮层：操作面板 + 面板里点开的详情窗。
 * 媒体库与文件夹详情页共用，两边只差「怎么建队、往哪跳」。
 */
@Composable
internal fun CardActionHost(
    sheet: CardSheet?,
    hasProgress: Boolean,
    onCompat: (videos: List<VideoItem>, index: Int) -> Unit,
    onClearProgress: (VideoItem) -> Unit,
    onDismiss: () -> Unit
) {
    val target = sheet ?: return
    val context = LocalContext.current
    var info by remember(target) { mutableStateOf(false) }

    VideoActionSheet(
        video = target.video,
        // 没进度记录就不给「清除进度」这一行，点了也没东西可清
        hasProgress = hasProgress,
        onCompat = { onCompat(target.queue, target.index) },
        onClear = {
            // 写入必须落在 ViewModel 的 viewModelScope 里。要是在这儿 rememberCoroutineScope
            // 然后 launch：那个作用域挂在 CardActionHost 的组合上，而下一行的 onDismiss 立刻把
            // sheet 置空 → 本函数提前 return → 作用域被取消，DataStore 那次 edit 稍慢一点就整笔
            // 丢掉，进度看着清了、列表一刷新又回来。
            onClearProgress(target.video)
            // 「继续观看」读的是同一份 positions，写下去焦点区自己就把这条摘掉了
            Toast.makeText(context, R.string.clear_done, Toast.LENGTH_SHORT).show()
            onDismiss()
        },
        onInfo = { info = true },
        onDismiss = onDismiss
    )
    if (info) {
        VideoInfoDialog(video = target.video, onDismiss = { info = false })
    }
}

/**
 * 卡片长按出来的操作面板。
 * 只放「点击卡片做不到」的三件事：换引擎播、清这一条的进度、看它到底是什么文件。
 * 故意不放「播放」——点一下就播了，菜单里再摆一颗是占位。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoActionSheet(
    video: VideoItem,
    hasProgress: Boolean,
    onCompat: () -> Unit,
    onClear: () -> Unit,
    onInfo: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface
    ) {
        Column(Modifier.padding(bottom = LumenSpacing.xl)) {
            Text(
                video.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    start = LumenSpacing.l,
                    end = LumenSpacing.l,
                    bottom = LumenSpacing.m
                )
            )
            SheetAction(Icons.Filled.Bolt, stringResource(R.string.compat_entry), onCompat)
            if (hasProgress) {
                SheetAction(Icons.Filled.DeleteSweep, stringResource(R.string.clear_one_progress), onClear)
            }
            SheetAction(Icons.Filled.Info, stringResource(R.string.video_info), onInfo)
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = LumenSpacing.l, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(LumenSpacing.l))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
    }
}

/** 视频详情：只列 MediaStore 真给得出的字段，缺的直接不占行，不放「未知」占位。 */
@Composable
internal fun VideoInfoDialog(video: VideoItem, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val rows = buildList {
        if (video.width > 0 && video.height > 0) {
            add(stringResource(R.string.info_resolution) to "${video.width} × ${video.height}")
        }
        video.mimeType?.takeIf { it.isNotBlank() }
            ?.let { add(stringResource(R.string.info_mime) to it) }
        if (video.sizeBytes > 0) add(stringResource(R.string.info_size) to Format.size(video.sizeBytes))
        if (video.durationMs > 0) {
            Format.duration(video.durationMs / 1000).takeIf { it.isNotEmpty() }
                ?.let { add(stringResource(R.string.info_duration) to it) }
        }
        Format.date(video.modifiedAt / 1000).takeIf { it.isNotEmpty() }
            ?.let { add(stringResource(R.string.info_modified) to it) }
        // SAF / 网络来源没有真实路径，这一行就不出现
        video.dataPath?.takeIf { it.isNotBlank() }
            ?.let { add(stringResource(R.string.info_path) to it) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpacing.xxl)
        ) {
            Column(Modifier.padding(LumenSpacing.xl)) {
                Text(
                    video.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(LumenSpacing.l))
                Column(
                    // 长路径会把窗撑高，所以先按剩余高度截住再让它自己滚
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(LumenSpacing.m)
                ) {
                    rows.forEach { (label, value) ->
                        Column {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                value,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onBackground
                            )
                        }
                    }
                }
                Spacer(Modifier.height(LumenSpacing.m))
                TextButton(onClick = onDismiss) {
                    Text(
                        stringResource(R.string.close),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SortDialog(
    visible: Boolean,
    sort: SortField,
    ascending: Boolean,
    onSelect: (SortField) -> Unit,
    onToggleOrder: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val scheme = MaterialTheme.colorScheme
    val options = listOf(
        SortField.DATE to stringResource(R.string.sort_date),
        SortField.NAME to stringResource(R.string.sort_name),
        SortField.SIZE to stringResource(R.string.sort_size),
        SortField.DURATION to stringResource(R.string.sort_duration)
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LumenSpacing.xxl)
        ) {
            Column(Modifier.padding(LumenSpacing.xl)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.sort_by),
                        style = MaterialTheme.typography.titleLarge,
                        color = scheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    val orderInteraction = remember { MutableInteractionSource() }
                    Box(
                        Modifier
                            .size(40.dp)
                            .lumenPress(orderInteraction, 0.94f)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainerHighest)
                            .clickable(
                                interactionSource = orderInteraction,
                                indication = ripple(),
                                onClick = onToggleOrder
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                            contentDescription = stringResource(R.string.sort_by),
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.height(LumenSpacing.l))

                options.forEachIndexed { index, (field, label) ->
                    if (index > 0) Spacer(Modifier.height(LumenSpacing.xs))
                    SortOption(
                        icon = when (field) {
                            SortField.DATE -> Icons.Filled.Schedule
                            SortField.NAME -> Icons.AutoMirrored.Outlined.Sort
                            SortField.SIZE -> Icons.Filled.DataUsage
                            SortField.DURATION -> Icons.Filled.AccessTime
                        },
                        label = label,
                        selected = sort == field,
                        onClick = { onSelect(field) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SortOption(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val background = if (selected) scheme.tertiary.copy(alpha = 0.28f) else Color.Transparent
    val content = if (selected) scheme.onTertiaryContainer else scheme.onSurface

    Row(
        Modifier
            .fillMaxWidth()
            .lumenPress(interaction, 0.98f)
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .padding(horizontal = 14.dp, vertical = LumenSpacing.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(LumenSpacing.m))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = scheme.tertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

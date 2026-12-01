package com.lumen.player.ui.library

import android.app.Application
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataUsage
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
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
    val scrim = rememberHeaderScrim(barHeight)
    val topPadding = with(LocalDensity.current) { barHeight.toDp() } +
        (if (compact) LumenSpacing.xs else LumenSpacing.m)
    // 导航栏的高度同样只进 contentPadding，滚到底时卡片仍会从导航栏下面穿过
    val bottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
        LumenSpacing.gridPadding
    LaunchedEffect(foldersView) { scrim.progress.floatValue = 0f }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { insets ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(insets)
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .then(scrim.modifier)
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
                    LibraryContent(
                        folders = folders,
                        state = state,
                        topPadding = topPadding,
                        bottomPadding = bottomPadding,
                        onPlay = onPlay,
                        onOpenFolder = onOpenFolder,
                        onGrant = { permissionLauncher.launch(MediaLibrary.permissions) },
                        onOpenFile = { openDocumentLauncher.launch(arrayOf("*/*")) }
                    )
                }
            }

            LibraryTopBar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { barHeight = it.height },
                scrim = scrim,
                state = state,
                compact = compact,
                searching = searching,
                foldersView = foldersView,
                onSearch = {
                    searching = !searching
                    if (!searching) viewModel.setQuery("")
                },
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
    }
}

/**
 * 顶栏滚动渐层的强度来源。
 * 用 nestedScroll 累计「列表自己消费掉的滚动距离」：Lazy 网格没有可靠的绝对 offset
 * （首整行滚出视野后 firstVisibleItemIndex 会跳、offset 归零），而这里只关心滚了多少，
 * 累加 consumed.y 最直观，fling 阶段也照样有逐帧回调。
 */
internal class HeaderScrim(
    val progress: MutableFloatState,
    val modifier: Modifier
)

@Composable
internal fun rememberHeaderScrim(barHeightPx: Int): HeaderScrim {
    val progress = remember { mutableFloatStateOf(0f) }
    // 普通数组而非 State：写入它不需要触发重绘，只是给回调算百分比用。
    // 分母取栏高的 55% 而不是整栏：滚过半栏就该让背板彻底到位，再晚用户已经看到
    // 卡片压在标题字上了。
    val bounds = remember { IntArray(1) { 1 } }
    bounds[0] = (barHeightPx * 0.55f).toInt().coerceAtLeast(1)
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y != 0f) {
                    progress.floatValue =
                        (progress.floatValue + consumed.y / bounds[0]).coerceIn(0f, 1f)
                }
                return Offset.Zero
            }
        }
    }
    return HeaderScrim(progress, remember(connection) { Modifier.nestedScroll(connection) })
}

/** 浮在列表之上的标题区：滚起来之后是一整块**实色**栏 + 一条底边细线，内容从栏下面穿过去时
 * 会被这条边干净地切住；停在顶部时背板完全透明，画面一路铺到状态栏。 */
@Composable
private fun LibraryTopBar(
    scrim: HeaderScrim,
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
    // 强度直接跟手，颜色再补一段短 tween，避免快速回滚时背板一闪一闪
    val tone by animateColorAsState(
        targetValue = scheme.surface.copy(alpha = scrim.progress.floatValue),
        animationSpec = tween(LumenMotion.ENTER_MS),
        label = "topBarScrim"
    )
    // 分界线跟背板同时出现：没有它，实色栏和下面滚动的卡片只差一个颜色差，
    // 深色主题上几乎看不出来，就是用户说的「顶到上面去了、分界不明显」
    val hairline by animateColorAsState(
        targetValue = scheme.outlineVariant.copy(alpha = scrim.progress.floatValue),
        animationSpec = tween(LumenMotion.ENTER_MS),
        label = "topBarHairline"
    )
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

/** 搜索框：填充式胶囊，不用描边。 */
@Composable
private fun SearchField(
    query: String,
    onChange: (String) -> Unit,
    onClear: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val container = scheme.surfaceContainerHigh
    TextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier
            .fillMaxWidth()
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
            topPadding = topPadding,
            bottomPadding = bottomPadding,
            header = { ListHeader(state, queue = emptyList(), showFocus = false, onPlay = onPlay, onGrant = onGrant) }
        )

        else -> VideoGrid(
            videos = videos,
            positions = state.positions,
            onPlay = onPlay,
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
    topPadding: Dp = LumenSpacing.gridPadding,
    bottomPadding: Dp = topPadding,
    header: (@Composable () -> Unit)? = null
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = LumenSpacing.posterMinWidth),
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
        gridItemsIndexed(videos) { index, video ->
            PosterCard(
                video = video,
                positionMs = positions[video.id],
                onClick = { onPlay(videos, index) },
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
    showMeta: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    // 进度取原始比值：判断「看过没有 / 看完没有」都得拿真值，画条时再补最小宽度
    val fraction = if (positionMs != null && video.durationMs > 0) {
        (positionMs.toFloat() / video.durationMs).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier
            .lumenPress(interaction, 0.97f)
            .clip(MaterialTheme.shapes.small)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(LumenMedia.posterRatio)
        ) {
            PosterImage(video.uri)

            // 四个角各说一件事：左上画质、右上观看状态、左下封装格式、右下时长
            QualityBadges(video, Modifier.align(Alignment.TopStart).padding(6.dp))
            WatchMark(fraction.takeIf { it > 0f }, Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (video.fileExtension.isNotEmpty()) {
                OverlayChip(
                    video.fileExtension,
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                )
            }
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
            Spacer(Modifier.height(LumenSpacing.xs))
            MetaChips(
                listOfNotNull(
                    if (video.sizeBytes > 0) Format.size(video.sizeBytes) else null,
                    Format.date(video.modifiedAt / 1000).takeIf { it.isNotEmpty() }
                )
            )
        }
        Spacer(Modifier.height(LumenSpacing.xs))
    }
}

/** 缩略图本体，取不到帧时留占位块，取到后交叉淡入。 */
@Composable
internal fun PosterImage(uri: Uri, modifier: Modifier = Modifier) {
    val bitmap = rememberVideoThumbnail(uri)
    val crossfade = tween<Float>(LumenMotion.CROSSFADE_MS)

    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(visible = bitmap == null, enter = fadeIn(crossfade), exit = fadeOut(crossfade)) {
            Icon(
                Icons.Filled.OndemandVideo,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(28.dp)
            )
        }
        AnimatedVisibility(visible = bitmap != null, enter = fadeIn(crossfade), exit = fadeOut(crossfade)) {
            bitmap?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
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
    topPadding: Dp = LumenSpacing.gridPadding,
    bottomPadding: Dp = topPadding,
    header: (@Composable () -> Unit)? = null
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = LumenSpacing.folderMinWidth),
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
        gridItemsIndexed(folders) { _, folder ->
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

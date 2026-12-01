package com.lumen.player.ui.library


import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lumen.player.R
import com.lumen.player.data.VideoFolder
import com.lumen.player.data.VideoItem
import com.lumen.player.ui.theme.LumenSpacing
import com.lumen.player.util.Format
@Composable
fun FolderScreen(
    bucketId: Long,
    onBack: () -> Unit,
    onPlay: (videos: List<VideoItem>, index: Int) -> Unit,
    onCompat: (videos: List<VideoItem>, index: Int) -> Unit
) {
    val context = LocalContext.current
    val factory = remember(context) {
        ViewModelProvider.AndroidViewModelFactory.getInstance(context.applicationContext as Application)
    }
    val viewModel: LibraryViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val folder = state.folder(bucketId)
    val videos = folder?.videos ?: state.videos.filter { it.bucketId == bucketId }

    // 与视频库同一套沉浸布局：标题浮在列表之上，列表自己用 contentPadding 让位，
    // 于是卡片能一路滚进状态栏，而首屏又不会被系统栏和标题挡住。
    var barHeight by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()
    val ptrState = rememberPullToRefreshState()
    // 长按卡片唤出的操作面板（详情窗是它内部的一层，见 CardActionHost）
    var sheet by remember { mutableStateOf<CardSheet?>(null) }
    val topPadding = with(LocalDensity.current) { barHeight.toDp() } + LumenSpacing.m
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
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = viewModel::refresh,
                // 指示器读的是外面这只 state，必须一并交进盒子：盒子自己 remember 一份的话，
                // 下拉位移全写进它内部那份，转圈整程不动，松手才突然闪出来。
                state = ptrState,
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = ptrState,
                        isRefreshing = state.refreshing,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = topPadding)
                    )
                }
            ) {
                when {
                    state.loading -> ShimmerGrid(topPadding, bottomPadding)

                    videos.isEmpty() -> Box(
                        Modifier
                            .fillMaxSize()
                            .padding(top = topPadding)
                    ) {
                        EmptyState(
                            icon = Icons.Filled.Folder,
                            text = stringResource(R.string.empty_no_videos),
                            primaryLabel = stringResource(R.string.back),
                            onPrimary = onBack
                        )
                    }

                    else -> VideoGrid(
                        videos = videos,
                        positions = state.positions,
                        onPlay = onPlay,
                        state = gridState,
                        onMore = { list, index -> sheet = CardSheet(list[index], list, index) },
                        topPadding = topPadding,
                        bottomPadding = bottomPadding
                    )
                }
            }

            FolderTopBar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { barHeight = it.height },
                scrimState = gridState,
                folder = folder,
                videos = videos,
                onBack = onBack
            )

            CardActionHost(
                sheet = sheet,
                hasProgress = sheet?.let { state.positions.containsKey(it.video.id) } == true,
                onCompat = { list, index ->
                    // 交的是这个文件夹的列表与下标：兼容页照同一份队列建队，连播才对得上
                    sheet = null
                    onCompat(list, index)
                },
                onClearProgress = { video -> viewModel.clearProgress(video.id) },
                onDismiss = { sheet = null }
            )
        }
    }
}

/** 文件夹页顶栏：与视频库同一套——滚起来是实色栏 + 一条底边细线，停在顶部时完全透明。 */
@Composable
private fun FolderTopBar(
    scrimState: LazyGridState,
    folder: VideoFolder?,
    videos: List<VideoItem>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val progress = headerScrimProgress(scrimState)
    val tone = scheme.surface.copy(alpha = progress)
    val hairline = scheme.outlineVariant.copy(alpha = progress)
    Column(
        modifier
            .fillMaxWidth()
            // 实色而非「下缘淡出」的渐变：半透明下缘会让卡片看着像压在标题上
            .background(tone)
            .statusBarsPadding()
    ) {
        FolderHeader(folder, videos, onBack)
        Spacer(Modifier.height(LumenSpacing.m))
        HorizontalDivider(thickness = 1.dp, color = hairline)
    }
}

/** 顶部：返回色块 + 文件夹名 + 数量、体积与最近更新。 */
@Composable
private fun FolderHeader(
    folder: VideoFolder?,
    videos: List<VideoItem>,
    onBack: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = LumenSpacing.m,
                end = LumenSpacing.l,
                top = LumenSpacing.l
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActionChip(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            description = stringResource(R.string.back),
            active = false,
            onClick = onBack
        )
        Spacer(Modifier.width(LumenSpacing.xs))
        Column(Modifier.weight(1f)) {
            Text(
                folder?.name ?: stringResource(R.string.tab_folders),
                style = MaterialTheme.typography.headlineMedium,
                color = scheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (videos.isNotEmpty()) {
                Spacer(Modifier.height(LumenSpacing.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        pluralStringResource(R.plurals.videos_count, videos.size, videos.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    folder?.let { source ->
                        MetaChips(
                            parts = listOfNotNull(
                                if (source.totalSize > 0) Format.size(source.totalSize) else null,
                                Format.date(source.lastModified / 1000).takeIf { it.isNotEmpty() }
                            ),
                            modifier = Modifier.padding(start = LumenSpacing.m)
                        )
                    }
                }
            }
        }
    }
}

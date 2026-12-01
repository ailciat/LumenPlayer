package com.lumen.player.ui.library

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lumen.player.data.MediaLibrary
import com.lumen.player.data.Prefs
import com.lumen.player.data.SortField
import com.lumen.player.data.VideoFolder
import com.lumen.player.data.VideoItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val videos: List<VideoItem> = emptyList(),
    val folders: List<VideoFolder> = emptyList(),
    val positions: Map<Long, Long> = emptyMap(),
    val sort: SortField = SortField.DATE,
    val ascending: Boolean = false,
    val query: String = "",
    val loading: Boolean = true,
    val hasPermission: Boolean = false,
    /** Android 14+「仅所选视频」授权：这种模式下新拷进去的文件 MediaStore 根本不会给我们。 */
    val partialAccess: Boolean = false,
    /**
     * id → 最后一次播放的 wall-clock 毫秒。跟 positions 一样只是附加情报，
     * 缺了也不能影响列表渲染，所以给空 Map 兜底，别处构造 LibraryUiState 也不会崩。
     */
    val lastPlayed: Map<Long, Long> = emptyMap(),
    /**
     * 正在重查媒体库（下拉刷新 / 点刷新 / 回前台补扫）。
     * 与 loading 分开：loading 只管首屏骨架屏，重查时列表内容还在，
     * 把它设成 true 会让整个网格换成骨架、闪一下像清空了。
     */
    val refreshing: Boolean = false
) {
    /** 按当前排序与搜索词整理后的视频。 */
    val visibleVideos: List<VideoItem>
        get() {
            val keyword = query.trim()
            val base = if (keyword.isEmpty()) videos else videos.filter {
                it.title.contains(keyword, ignoreCase = true) ||
                    it.bucketName.contains(keyword, ignoreCase = true)
            }
            val sorted = when (sort) {
                SortField.DATE -> base.sortedByDescending { it.modifiedAt }
                SortField.NAME -> base.sortedBy { it.title.lowercase() }
                SortField.SIZE -> base.sortedByDescending { it.sizeBytes }
                SortField.DURATION -> base.sortedByDescending { it.durationMs }
            }
            return if (ascending) sorted.reversed() else sorted
        }

    /** 有播放记录的那些，顺序跟随当前排序与搜索词。 */
    val continueWatching: List<VideoItem>
        get() = visibleVideos.filter { positions.containsKey(it.id) && it.durationMs > 0 }

    /**
     * 首页顶部焦点区要的那几部：看完的不必再催用户回去，所以直接排除，
     * 并且只取前三——再多这一段就不像「焦点」而像第二个列表了。
     *
     * 顺序这里刻意不看用户选的排序字段：续播关心的是「最近摸过哪一部」，
     * 所以先按最后播放时间倒序；升级前留下的老 pos_ 记录没有播放时间，
     * 用 Long.MIN_VALUE 沉到末尾再按入库时间倒序，老数据也还有稳定的次序。
     */
    val resumeFocus: List<VideoItem>
        get() = continueWatching
            .filter { progressOf(it) < FINISHED_FRACTION }
            .sortedWith(
                compareByDescending<VideoItem> { lastPlayed[it.id] ?: Long.MIN_VALUE }
                    .thenByDescending { it.modifiedAt }
            )
            .take(FOCUS_LIMIT)

    /** 0..1 的观看进度；没有记录或时长未知时返回 0。 */
    fun progressOf(video: VideoItem): Float {
        val position = positions[video.id] ?: return 0f
        if (video.durationMs <= 0L) return 0f
        return (position.toFloat() / video.durationMs).coerceIn(0f, 1f)
    }

    fun folder(bucketId: Long): VideoFolder? = folders.firstOrNull { it.bucketId == bucketId }

    companion object {
        /** 进度到这个比例以上就当「已看完」：卡片换标记，焦点区也不再展示。 */
        const val FINISHED_FRACTION = 0.97f

        /** 焦点区最多几张卡片。 */
        const val FOCUS_LIMIT = 3
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val library = MediaLibrary(application)
    private val sortState = MutableStateFlow(SortField.DATE)
    private val ascendingState = MutableStateFlow(false)
    private val queryState = MutableStateFlow("")
    private val refreshSignal = MutableStateFlow(0)
    private val refreshingState = MutableStateFlow(false)
    private var lastRefreshAt = 0L

    /**
     * videos() 是冷流（callbackFlow + ContentObserver），只在被订阅的那一刻注册观察者。
     * 直接 combine 它的话，refreshSignal 变化只会用"上一次查到的旧列表"重算界面，
     * 既不会重新查库、也不会补注册观察者 —— 权限刚授予、或用户手动刷新时全都无效。
     * flatMapLatest 才是这里要的语义：信号一跳，整条订阅重来（重新注册 + 立即重查）。
     */
    val state: StateFlow<LibraryUiState> = combine(
        // 查询结果一落地就把「刷新中」关掉：videos() 前面挂着 debounce(300)，
        // 首条 emission 必然是这次重查的产物，不会把上一次的值误当成新结果。
        refreshSignal.flatMapLatest { library.videos().onEach { refreshingState.value = false } },
        Prefs.positions(application),
        // 最后播放时间：焦点区要靠它排序，缺了也不影响其余渲染
        Prefs.lastPlayed(application),
        refreshingState,
        combine(sortState, ascendingState, queryState) { sort, asc, query ->
            Triple(sort, asc, query)
        }
    ) { videos, positions, lastPlayed, refreshing, sortTuple ->
        val (sort, ascending, query) = sortTuple
        LibraryUiState(
            videos = videos,
            folders = library.foldersOf(videos),
            positions = positions,
            sort = sort,
            ascending = ascending,
            query = query,
            loading = false,
            hasPermission = MediaLibrary.hasPermission(application),
            partialAccess = MediaLibrary.partialAccess(application),
            lastPlayed = lastPlayed,
            refreshing = refreshing
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    private companion object {
        /** 补扫节流：比一次进入/退出动画长，又不至于让用户觉得点了没反应。 */
        const val RESCAN_THROTTLE_MS = 1_500L
    }

    fun setSort(field: SortField) {
        sortState.value = field
    }

    fun toggleOrder() {
        ascendingState.value = !ascendingState.value
    }

    fun setQuery(value: String) {
        queryState.value = value
    }

    /** 重新查一遍媒体库：权限授予后、回到前台、用户点刷新都用它。 */
    fun refresh() {
        lastRefreshAt = SystemClock.elapsedRealtime()
        refreshingState.value = true
        refreshSignal.value = refreshSignal.value + 1
    }

    /**
     * 清掉一条影片的观看记录（长按卡片面板里的「清除播放进度」）。
     * 写在 viewModelScope 而不是调用方的组合作用域：面板一收，组合里的协程就跟着取消了，
     * 那次 DataStore 编辑可能整笔丢掉；viewModelScope 不受组合影响，退出这一页也打断不了它。
     */
    fun clearProgress(videoId: Long) {
        // 非法 id 由 Prefs.clearPosition 自己挡掉，这里不再重复判一次
        // 成员函数里拿不到主构造器的 application（那是 AndroidViewModel 的私有属性），走 getApplication()
        viewModelScope.launch { Prefs.clearPosition(getApplication(), videoId) }
    }

    /**
     * 回到前台时的补扫：USB / MTP 拷进去的文件、别的 App 触发的媒体扫描，
     * ContentObserver 不一定收得到。带节流，避免权限对话框开合这类动作反复全表重扫。
     */
    fun refreshIfStale(intervalMs: Long = RESCAN_THROTTLE_MS) {
        if (SystemClock.elapsedRealtime() - lastRefreshAt < intervalMs) return
        refresh()
    }
}

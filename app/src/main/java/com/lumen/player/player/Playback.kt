package com.lumen.player.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.lumen.player.data.VideoItem
import java.io.File

/** 待播放队列：列表页写入，播放页消费。 */
object PlayQueue {
    var videos: List<VideoItem> = emptyList()
        private set
    var startIndex: Int = 0
        private set

    /** 每次换队列 +1，用来判断某个播放页是否还是当前队列的主人。 */
    var generation: Long = 0L
        private set

    fun set(list: List<VideoItem>, index: Int) {
        videos = list
        startIndex = if (list.isEmpty()) 0 else index.coerceIn(0, list.lastIndex)
        generation++
    }

    fun clear() {
        videos = emptyList()
        startIndex = 0
        generation++
    }

    /** 一次性取快照，避免异步加载队列时读到被别的页面清过的中间状态。 */
    fun snapshot(): Queue = Queue(videos, startIndex, generation)

    data class Queue(val videos: List<VideoItem>, val startIndex: Int, val generation: Long) {
        val isEmpty: Boolean get() = videos.isEmpty()
    }
}

@OptIn(UnstableApi::class)
object Playback {

    private val filesCollection: Uri = MediaStore.Files.getContentUri("external")

    /**
     * 外挂字幕的扩展名。四个都是纯文本格式，Media3 侧都有对应解析器：
     * SRT / WebVTT 自不必说，ASS·SSA 走 `androidx.media3.extractor.text.ssa.SsaParser`
     * （`MimeTypes.TEXT_SSA` = `text/x-ssa`，1.11.1 的 media3-extractor 里就在）。
     * 不含 `.sub`（MicroDVD）与 `.idx/.sub`（VobSub 图片轨），Media3 认不了。
     */
    private val subtitleExtensions = setOf("srt", "vtt", "ass", "ssa")

    fun buildMediaItem(video: VideoItem, subtitles: List<MediaItem.SubtitleConfiguration>): MediaItem {
        val builder = MediaItem.Builder()
            .setUri(video.uri)
            .setMediaId(video.id.toString())
            .setSubtitleConfigurations(subtitles)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(video.title)
                    .setArtist(video.bucketName)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
                    .build()
            )
        // 只有媒体库记录才带上 MediaStore 的 MIME，网络地址交给 ExoPlayer 自行嗅探
        val mime = video.mimeType
        if (video.id > 0 && !mime.isNullOrBlank() && mime != "video/*") {
            builder.setMimeType(mime)
        }
        return builder.build()
    }

    /** 常见的外挂字幕目录名；MediaStore 的 LIKE 对 ASCII 不区分大小写，File 扫描再自己比一次。 */
    private val subtitleDirNames = setOf("subs", "subtitles", "sub")
    private val textMimes = setOf(MimeTypes.APPLICATION_SUBRIP, MimeTypes.TEXT_VTT, MimeTypes.TEXT_SSA)

    /** 一條候选字幕；[inSubDir] 决定它落在优先级的哪一档。 */
    private class Hit(val name: String, val uri: Uri, val inSubDir: Boolean)

    /**
     * 目录列表缓存。整队建单时同一目录会被问到几百次，扫盘一次就够了；
     * 只做有界 LRU，避免长时间停留在播放页时把内存吃回去。
     */
    private val listingCache = object : LinkedHashMap<String, List<File>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<File>>?) = size > 12
    }

    fun buildMediaItems(context: Context, videos: List<VideoItem>): List<MediaItem> =
        videos.map { buildMediaItem(it, findSubtitles(context, it)) }

    /**
     * 只换字幕清单、其余字段原样搬过去，用于字幕时间轴校准后的 replaceMediaItem。
     * Media3 的 MediaItem.Builder 没有公开的 clone，只能把本地播放用得上的几栏自己抄一遍；
     * 网络地址（localConfiguration 为空）直接回传原对象，不做无意义的重建。
     */
    fun withSubtitles(item: MediaItem, subtitles: List<MediaItem.SubtitleConfiguration>): MediaItem {
        val local = item.localConfiguration ?: return item
        return MediaItem.Builder()
            .setMediaId(item.mediaId)
            .setUri(local.uri)
            .setMimeType(local.mimeType)
            .setSubtitleConfigurations(subtitles)
            .setMediaMetadata(item.mediaMetadata)
            .setClippingConfiguration(item.clippingConfiguration)
            .setCustomCacheKey(local.customCacheKey)
            .setTag(local.tag)
            .build()
    }

    /**
     * 查找外挂字幕：同目录 + 同目录下的 Subs / Subtitles / subs 子目录（大小写不敏感）。
     * 优先级：完全同名 > 子目录同名 > 同目录前缀匹配 > 其他，只把最匹配的一条设默认。
     *
     * 两条来源都走：API 29+ 用 MediaStore（分区存储下别人的目录不一定能遍历），
     * 子目录靠视频自身的 RELATIVE_PATH 拼 `Sub%` 去查；同时仍尝试 File 扫描，
     * 因为很多 ROM 根本不把字幕文件索引进媒体库。两边结果按 Uri 去重后一起排序，
     * 任何一步失败都只是少一条候选，不影响起播。
     */
    fun findSubtitles(context: Context, video: VideoItem): List<MediaItem.SubtitleConfiguration> {
        val hits = ArrayList<Hit>()
        val seen = HashSet<String>()
        val parent = video.dataPath?.takeIf { it.isNotBlank() }?.let { File(it).parentFile }

        if (Build.VERSION.SDK_INT >= 29 && video.bucketId >= 0) {
            runCatching { querySameBucket(context, video, seen, hits) }
            runCatching { querySubDirectories(context, video, seen, hits) }
        }
        runCatching { scanDirectory(parent, inSubDir = false, seen = seen, into = hits) }
        runCatching {
            listDir(parent)?.forEach { dir ->
                if (dir.isDirectory && dir.name.lowercase() in subtitleDirNames) {
                    scanDirectory(dir, inSubDir = true, seen = seen, into = hits)
                }
            }
        }

        val stem = video.title.substringBeforeLast('.')
        return hits
            // 同一个档可能同时被 MediaStore（content://）和扫盘（file://）命中，按名字+来源层去重
            .distinctBy { it.name.lowercase() + '|' + it.inSubDir }
            .sortedBy { rank(it, stem) }
            .mapIndexed { index, hit ->
                MediaItem.SubtitleConfiguration.Builder(hit.uri)
                    .setMimeType(subtitleMime(hit.name))
                    .setLabel(hit.name.substringBeforeLast('.'))
                    // 只把最匹配的一条设为默认，避免多语言字幕时行为不确定
                    .setSelectionFlags(if (index == 0) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
    }

    /** 按扩展名定 MIME：VTT / ASS·SSA 各有专属解析器，剩下都当 SubRip。 */
    fun subtitleMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "vtt" -> MimeTypes.TEXT_VTT
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        else -> MimeTypes.APPLICATION_SUBRIP
    }

    /**
     * 同名 > 子目录同名 > 同目录前缀 > 其他。
     * 排序稳定，同档内保持扫到的顺序，同名的外挂字幕永远排第一并被自动挂载。
     */
    private fun rank(hit: Hit, stem: String): Int {
        val name = hit.name.substringBeforeLast('.')
        val exact = name.equals(stem, ignoreCase = true)
        val prefix = stem.isNotEmpty() && name.startsWith(stem, ignoreCase = true)
        return when {
            exact && !hit.inSubDir -> 0
            exact -> 1
            prefix && !hit.inSubDir -> 2
            else -> 3
        }
    }

    private fun addHit(into: MutableList<Hit>, seen: HashSet<String>, name: String, uri: Uri, inSubDir: Boolean) {
        if (name.substringAfterLast('.', "").lowercase() !in subtitleExtensions) return
        if (!seen.add(uri.toString())) return
        into += Hit(name, uri, inSubDir)
    }

    /** 带缓存的目录列举：分区存储下 listFiles 多半返回 null，交给调用方容错。 */
    private fun listDir(dir: File?): List<File>? {
        if (dir == null || !dir.isDirectory) return null
        val key = dir.path
        synchronized(listingCache) { listingCache[key]?.let { return it } }
        val files = runCatching { dir.listFiles()?.toList() }.getOrNull() ?: return null
        synchronized(listingCache) { listingCache[key] = files }
        return files
    }

    /** 同目录：沿用 BUCKET_ID 精确匹配，最快也最不容易漏。 */
    private fun querySameBucket(
        context: Context,
        video: VideoItem,
        seen: HashSet<String>,
        into: MutableList<Hit>
    ) {
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME
        )
        context.contentResolver.query(
            filesCollection,
            projection,
            "${MediaStore.Files.FileColumns.BUCKET_ID} = ? AND " +
                "${MediaStore.Files.FileColumns._ID} != ?",
            arrayOf(video.bucketId.toString(), video.id.toString()),
            null
        )?.use { cursor ->
            val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
            val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
            if (idCol < 0 || nameCol < 0) return
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameCol) ?: continue
                addHit(
                    into, seen, name,
                    ContentUris.withAppendedId(filesCollection, cursor.getLong(idCol)),
                    inSubDir = false
                )
            }
        }
    }

    /**
     * 子目录：先取视频自己的 RELATIVE_PATH（形如 `Movies/Show/`），
     * 再按 `Movies/Show/Sub%` 捞 Subs / Subtitles / sub 里的字幕（LIKE 不区分大小写，
     * 而 `Sub%` 同时盖住 Sub、Subs、Subtitles 三种写法）。
     * RELATIVE_PATH 读不到（旧 ROM 或被裁剪）就直接放弃，外层还有 File 扫描兜底。
     */
    private fun querySubDirectories(
        context: Context,
        video: VideoItem,
        seen: HashSet<String>,
        into: MutableList<Hit>
    ) {
        val relative = runCatching {
            context.contentResolver.query(
                filesCollection,
                arrayOf(MediaStore.Files.FileColumns.RELATIVE_PATH),
                "${MediaStore.Files.FileColumns._ID} = ?",
                arrayOf(video.id.toString()),
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val col = cursor.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
                if (col < 0) null else cursor.getString(col)
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME
        )
        runCatching {
            context.contentResolver.query(
                filesCollection,
                projection,
                "${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ? AND " +
                    "${MediaStore.Files.FileColumns._ID} != ?",
                arrayOf(relative + "Sub%", video.id.toString()),
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                if (idCol < 0 || nameCol < 0) return@runCatching
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    addHit(
                        into, seen, name,
                        ContentUris.withAppendedId(filesCollection, cursor.getLong(idCol)),
                        inSubDir = true
                    )
                }
            }
        }
    }

    private fun scanDirectory(
        dir: File?,
        inSubDir: Boolean,
        seen: HashSet<String>,
        into: MutableList<Hit>
    ) {
        listDir(dir)?.forEach { file ->
            if (file.isFile) addHit(into, seen, file.name, Uri.fromFile(file), inSubDir)
        }
    }

    /** 偏移生效后可能只剩这两种容器格式，供上层判断能不能重写。 */
    fun isShiftable(mime: String?): Boolean = textMimes.any { it.equals(mime, ignoreCase = true) }
}

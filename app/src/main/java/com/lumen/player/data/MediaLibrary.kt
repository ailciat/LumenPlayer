package com.lumen.player.data

import android.Manifest
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.net.toUri
import com.lumen.player.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * 通过 MediaStore 读取设备中的视频，并在内容变化时自动刷新。
 */
class MediaLibrary(private val context: Context) {

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun videos(): Flow<List<VideoItem>> = callbackFlow {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }

            /**
             * Android 8.0 起 MediaProvider 批量通知走的是这条带 uri 的重载。
             * 只覆盖 onChange(Boolean) 在部分 ROM 上收不到"新文件入库"的回调 ——
             * 表现就是列表里有旧片、新拷进去的永远不出现。
             */
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                trySend(Unit)
            }
        }
        // 两个都订：视频表 + 整个 media authority（descendants=true）。
        // 有的系统只在 authority 根上发通知（例如下载器写完触发的那次全局 scan）。
        // AUTHORITY_URI 是 API 29 才公开的字段，26~28 上只能订视频表那一条。
        val uris = ArrayList<Uri>(2).apply {
            add(VIDEO_ROOT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(MediaStore.AUTHORITY_URI)
        }
        if (hasPermission(context)) {
            uris.forEach { runCatching { resolver.registerContentObserver(it, true, observer) } }
            trySend(Unit)
        }
        awaitClose {
            uris.forEach { runCatching { resolver.unregisterContentObserver(observer) } }
        }
    }.debounce(300)
        .map { if (hasPermission(context)) queryVideos() else emptyList() }
        .flowOn(Dispatchers.IO)

    private fun queryVideos(): List<VideoItem> {
        // hdr_types 是 API 33 才公开的列（31/32 带着也拿不到值，所以门槛按 33，省掉一次
        // 注定白跑的 query），而且个别 ROM 会直接在 projection 层拒绝它、让整个 query 抛错。
        // 先带它查一次，失败再退回不带——宁可少一个徽章，也不能因为一个可选字段把整个媒体库变成空列表。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            scan(BASE_PROJECTION + HDR_COLUMN)?.let { return it }
        }
        return scan(BASE_PROJECTION).orEmpty()
    }

    /** 查询失败返回 null，由调用方决定是否降级重试。 */
    private fun scan(columns: Array<String>): List<VideoItem>? {
        val result = ArrayList<VideoItem>(64)
        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                columns,
                null,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.columnIndex(MediaStore.Video.Media._ID)
                val nameCol = cursor.columnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val durationCol = cursor.columnIndex(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.columnIndex(MediaStore.Video.Media.SIZE)
                val widthCol = cursor.columnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.columnIndex(MediaStore.Video.Media.HEIGHT)
                val dateCol = cursor.columnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val bucketIdCol = cursor.columnIndex(MediaStore.Video.Media.BUCKET_ID)
                val bucketCol = cursor.columnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val dataCol = cursor.columnIndex(MediaStore.Video.Media.DATA)
                val mimeCol = cursor.columnIndex(MediaStore.Video.Media.MIME_TYPE)
                // provider 没接受这一列时索引是 -1，getIntOr 会直接退回 0
                val hdrCol = cursor.columnIndex(HDR_COLUMN)

                while (cursor.moveToNext()) {
                    val id = cursor.getLongOr(idCol, -1L)
                    if (id < 0) continue
                    val name = cursor.getStringOr(nameCol).orEmpty()
                        .ifBlank { context.getString(R.string.untitled_video, id) }
                    result += VideoItem(
                        id = id,
                        uri = android.content.ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id
                        ),
                        title = name,
                        durationMs = cursor.getLongOr(durationCol, 0L),
                        sizeBytes = cursor.getLongOr(sizeCol, 0L),
                        width = cursor.getIntOr(widthCol, 0),
                        height = cursor.getIntOr(heightCol, 0),
                        modifiedAt = cursor.getLongOr(dateCol, 0L) * 1000L,
                        bucketId = cursor.getLongOr(bucketIdCol, -1L),
                        bucketName = cursor.getStringOr(bucketCol).orEmpty().ifBlank { context.getString(R.string.folder_other) },
                        dataPath = cursor.getStringOr(dataCol),
                        mimeType = cursor.getStringOr(mimeCol),
                        hdrTypes = cursor.getIntOr(hdrCol, 0)
                    )
                }
            }
        } catch (_: Exception) {
            // 权限被撤销、MediaStore 暂时不可用，或 projection 不被接受时返回 null，
            // 由 queryVideos 决定是降级重试还是直接交回空列表
            return null
        }
        return result
    }

    fun foldersOf(videos: List<VideoItem>): List<VideoFolder> =
        videos.groupBy { it.bucketId }
            .map { (bucketId, items) ->
                VideoFolder(
                    bucketId = bucketId,
                    name = items.firstOrNull()?.bucketName?.takeIf { it.isNotBlank() } ?: context.getString(R.string.folder_other),
                    path = items.firstOrNull()?.dataPath?.substringBeforeLast('/', "") ?: "",
                    videos = items.sortedByDescending { it.modifiedAt }
                )
            }
            .sortedByDescending { it.lastModified }

    fun videosOf(videos: List<VideoItem>, bucketId: Long): List<VideoItem> =
        videos.filter { it.bucketId == bucketId }

    companion object {
        /** 视频表根 URI，注册观察者与查询都用它。 */
        private val VIDEO_ROOT: android.net.Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

        private val BASE_PROJECTION = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.MIME_TYPE
        )

        /**
         * HDR 类型位掩码的列名，值就是官方列名 "hdr_types"，等价于
         * MediaStore.Files.FileColumns.HDR_TYPES。
         *
         * 为什么写死字面量而不是引用常量：当前 compileSdk 36 的 android.jar 里
         * 根本没有公开 HDR_TYPES 这个常量（MediaStore$Files$FileColumns 与
         * MediaStore$MediaColumns 都查不到），直接引用会编译不过。
         * 另外该字段是 API 33 才公开的，31/32 上即使把列名传进去也基本拿不到值——
         * 所以下面那道 API 判断只是「别在明显不支持的版本上做多余尝试」，
         * 真正的兜底是 cursor 的列索引检查：取不到就退回 0，绝不让扫描失败。
         */
        private const val HDR_COLUMN = "hdr_types"

        val permission: String =
            if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO
            else Manifest.permission.READ_EXTERNAL_STORAGE

        /**
         * Android 14 起申请媒体权限要**一次请求两个**，系统才会给出"仅所选 / 全部允许"的选择框；
         * 只报 READ_MEDIA_VIDEO 时用户一旦点了"仅所选"，之后新放进去的视频一律查不到。
         */
        val permissions: Array<String> = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                PARTIAL_PERMISSION
            )

            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        /** 系统权限名，但只有 34+ 才有；低版本传进去只会得到"未授予"。 */
        const val PARTIAL_PERMISSION = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"

        private fun granted(context: Context, name: String): Boolean =
            androidx.core.content.ContextCompat.checkSelfPermission(context, name) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED

        /**
         * 用户只授予了"选中的视频"：完全授权没有，部分授权有。
         * 这种模式下 MediaStore 会把未入选的行全部滤掉，新视频不会出现在列表里，
         * 而且不是我们的 bug —— 必须让用户知道去把授权范围改成"全部允许"。
         */
        fun partialAccess(context: Context): Boolean =
            Build.VERSION.SDK_INT >= 34 &&
                !granted(context, Manifest.permission.READ_MEDIA_VIDEO) &&
                granted(context, PARTIAL_PERMISSION)

        fun hasPermission(context: Context): Boolean =
            granted(context, permission) || partialAccess(context)

        /** 从任意 Uri（SAF、http、file）构造一条可直接播放的记录。 */
        fun remoteItem(context: Context, uri: android.net.Uri, title: String): VideoItem = VideoItem(
            id = -(System.currentTimeMillis() % 1_000_000L) - 1,
            uri = uri,
            title = title.substringAfterLast('/'),
            durationMs = 0L,
            sizeBytes = 0L,
            width = 0,
            height = 0,
            modifiedAt = System.currentTimeMillis(),
            bucketId = -1L,
            bucketName = uri.host ?: context.getString(R.string.folder_network),
            dataPath = if (uri.scheme == "file") uri.path else null,
            mimeType = null
        )

        fun uriOf(path: String): android.net.Uri = path.toUri()
    }

    private fun android.database.Cursor.columnIndex(name: String): Int =
        try {
            getColumnIndexOrThrow(name)
        } catch (_: IllegalArgumentException) {
            -1
        }

    private fun android.database.Cursor.getLongOr(index: Int, fallback: Long): Long =
        if (index >= 0 && !isNull(index)) getLong(index) else fallback

    private fun android.database.Cursor.getIntOr(index: Int, fallback: Int): Int =
        if (index >= 0 && !isNull(index)) getInt(index) else fallback

    private fun android.database.Cursor.getStringOr(index: Int): String? =
        if (index >= 0 && !isNull(index)) getString(index) else null
}

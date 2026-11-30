package com.lumen.player.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 视频缩略图缓存。使用 MediaStore 官方接口，不需要第三方图片库。
 */
object ThumbnailStore {
    private val cache = object : LruCache<Uri, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: Uri, value: Bitmap): Int = value.byteCount
    }

    /**
     * 取帧尺寸按 16:9 给，和 LumenMedia.posterRatio 对齐，卡片里就不用再裁掉上下。
     * 焦点区那种接近半屏宽的卡片用 512 宽会糊，640 是一张图的合理上限（约 0.9MB）。
     */
    private const val FRAME_WIDTH = 640
    private const val FRAME_HEIGHT = 360

    suspend fun load(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        cache[uri]?.let { return@withContext it }
        val bitmap = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(
                    uri,
                    android.util.Size(FRAME_WIDTH, FRAME_HEIGHT),
                    null
                ) ?: retrieverFrame(context, uri)
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Video.Thumbnails.getThumbnail(
                    context.contentResolver,
                    uri.lastPathSegment?.filter { it.isDigit() }?.toLongOrNull() ?: -1L,
                    MediaStore.Video.Thumbnails.MINI_KIND,
                    null
                ) ?: retrieverFrame(context, uri)
            }
        }.getOrNull() ?: runCatching { retrieverFrame(context, uri) }.getOrNull()
        if (bitmap != null) cache.put(uri, bitmap)
        bitmap
    }

    /** 兜底方案：直接从视频流里取一帧，适合 loadThumbnail 拿不到的文件。 */
    private fun retrieverFrame(context: Context, uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                retriever.setDataSource(pfd.fileDescriptor)
                // 从 1.5s 而不是 0 起步：很多片子开头是几帧黑场或台标
                retriever.getFrameAtTime(1_500_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?.let { scale(it, FRAME_WIDTH, FRAME_HEIGHT) }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scale(source: Bitmap, width: Int, height: Int): Bitmap {
        if (source.width <= width * 2 && source.height <= height * 2) return source
        val ratio = minOf(width.toFloat() / source.width, height.toFloat() / source.height)
        val target = Bitmap.createScaledBitmap(
            source,
            (source.width * ratio).toInt().coerceAtLeast(1),
            (source.height * ratio).toInt().coerceAtLeast(1),
            true
        )
        if (target !== source) source.recycle()
        return target
    }
}

/** 加载并展示一张视频缩略图，加载中/失败时显示占位图标。 */
@Composable
fun rememberVideoThumbnail(uri: Uri): ImageBitmap? {
    val context = androidx.compose.ui.platform.LocalContext.current
    var image by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(uri) {
        val bitmap = ThumbnailStore.load(context, uri)
        image = bitmap?.asImageBitmap()
    }
    return image
}

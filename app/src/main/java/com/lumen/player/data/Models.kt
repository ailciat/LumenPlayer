package com.lumen.player.data

import android.net.Uri
import com.lumen.player.util.Format

/** 一条本地或网络视频。 */
data class VideoItem(
    val id: Long,
    val uri: Uri,
    val title: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    /** 毫秒 */
    val modifiedAt: Long,
    val bucketId: Long,
    val bucketName: String,
    val dataPath: String?,
    val mimeType: String?,
    /**
     * MediaStore 的 hdr_types 位掩码（HDR10 / HLG / Dolby Vision 各占一位），
     * 该列 API 33 起才公开。0 = 未知或非 HDR；低版本系统、SAF 打开的外部文件都拿不到。
     */
    val hdrTypes: Int = 0
) {
    val aspectRatio: Float
        get() = if (height > 0 && width > 0) width.toFloat() / height.toFloat() else 16f / 9f

    /** 大写扩展名，用作卡片角标；判定规则见 Format.extension。 */
    val fileExtension: String
        get() = Format.extension(title)

    /** 卡片标题：去掉扩展名，扩展名由角标显示。 */
    val displayName: String
        get() = Format.nameWithoutExtension(title)
}

data class VideoFolder(
    val bucketId: Long,
    val name: String,
    val path: String,
    val videos: List<VideoItem>
) {
    val count: Int get() = videos.size
    val totalSize: Long get() = videos.sumOf { it.sizeBytes }
    val lastModified: Long get() = videos.maxOfOrNull { it.modifiedAt } ?: 0L
    val coverUri: Uri? get() = videos.maxByOrNull { it.modifiedAt }?.uri
}

enum class SortField { DATE, NAME, SIZE, DURATION }

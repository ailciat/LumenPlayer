package com.lumen.player.util

import android.text.format.DateUtils
import java.util.Locale

/** 时间与文件大小的展示格式。 */
object Format {

    /** 0:07 / 12:35 / 1:02:03 */
    fun time(millis: Long): String {
        val totalSeconds = (millis.coerceAtLeast(0L)) / 1000
        val seconds = totalSeconds % 60
        val minutes = (totalSeconds / 60) % 60
        val hours = totalSeconds / 3600
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /** 带符号的时间增量，例如 +0:10 / -0:10 */
    fun signed(millis: Long): String {
        val sign = if (millis >= 0) "+" else "-"
        return sign + time(kotlin.math.abs(millis))
    }

    fun size(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024 && index < units.lastIndex) {
            value /= 1024
            index++
        }
        return if (index == 0) {
            "${bytes} B"
        } else {
            String.format(Locale.US, if (value >= 100) "%.0f %s" else "%.1f %s", value, units[index])
        }
    }

    /** DATE_MODIFIED 在 MediaStore 中是秒 */
    fun date(secondsSinceEpoch: Long): String {
        if (secondsSinceEpoch <= 0) return ""
        val now = System.currentTimeMillis()
        val millis = secondsSinceEpoch * 1000L
        // 三天以内交给系统，"今天/昨天/前天" 会跟随系统语言显示
        if (millis in (now - 3L * 24L * 60L * 60L * 1000L) until now) {
            return DateUtils.getRelativeTimeSpanString(
                millis, now, DateUtils.DAY_IN_MILLIS
            ).toString()
        }
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = secondsSinceEpoch * 1000
        val year = cal.get(java.util.Calendar.YEAR)
        val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val month = cal.get(java.util.Calendar.MONTH) + 1
        val day = cal.get(java.util.Calendar.DAY_OF_MONTH)
        return if (year == thisYear) {
            String.format(Locale.US, "%d-%02d", month, day)
        } else {
            String.format(Locale.US, "%d-%02d-%02d", year, month, day)
        }
    }

    /** 时长文本，直接复用系统的格式化，避免自己拼中文单位。 */
    fun duration(seconds: Long): String =
        if (seconds <= 0) "" else DateUtils.formatElapsedTime(seconds)

    /**
     * 文件名的大写扩展名，用于卡片角标。
     * 长度异常、点开头或纯数字（如 v1.2.34）都当作没有扩展名。
     */
    fun extension(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return ""
        val ext = name.substring(dot + 1)
        return if (ext.length in 2..4 && ext.all { it.isLetterOrDigit() } && ext.any { it.isLetter() }) {
            ext.uppercase()
        } else {
            ""
        }
    }

    /** 去掉扩展名后的展示名。 */
    fun nameWithoutExtension(name: String): String {
        val ext = extension(name)
        return if (ext.isEmpty()) name else name.substring(0, name.length - ext.length - 1)
    }
}

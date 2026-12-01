package com.lumen.player.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import java.io.File
import java.nio.charset.Charset
import java.util.Locale
import java.util.regex.Pattern

/**
 * 字幕时间轴位移。
 *
 * Media3 1.11.1 没有播放时实时偏移字幕的 API（既无 TextRendererSettings，
 * Player 层也只有音轨的 offset），要偏移只能把字幕档重写一份再换 MediaItem。
 * 因此这里把「时间戳加减」抽成不依赖 Android 的纯函数，其余只是 IO 包装。
 */
object SubtitleShift {

    /** 字幕档大小上限：正常字幕不会到几 MB，超大的多半是压缩过的二进制垃圾或选错了文件。 */
    private const val MaxInputBytes = 8L * 1024 * 1024

    /** UTF-8 解不出来时依次尝试的编码，Android 上这几个 charset 都由 ICU 提供。 */
    private val FallbackCharsets = listOf("GBK", "GB18030", "Big5")

    /**
     * 时间戳行的形状：行首（可缩进）一个时间戳 + `-->` + 第二个时间戳 + 可选的 cue 设置。
     *
     * 同时要求箭头右侧也是时间戳，这样对话内容里偶尔出现的
     * `1 --> 2` 之类的文字不会被误改；分隔符同时接受 SRT 的 `,` 与 VTT 的 `.`，
     * 小数秒位数 1~3 位都吃（VTT 允许 `.5`、`.50`、`.500`）。
     */
    private val StampLine = Pattern.compile(
        "^(\\s*)" +
            "(\\d{1,2}):(\\d{2}):(\\d{2})([.,])(\\d{1,3})(\\s*-->\\s*)" +
            "(\\d{1,2}):(\\d{2}):(\\d{2})([.,])(\\d{1,3})(.*)$"
    )

    /** ASS / SSA 的对话行前缀，`Dialogue:` 之后就是 `起,止,样式,…,文本`。 */
    private val SsaDialogue = Pattern.compile("^(\\s*Dialogue:\\s*)(.*)$", Pattern.CASE_INSENSITIVE)

    /** ASS 时间戳形状：`H:MM:SS.CC`，小数部分是**百分秒**（两位），和 SRT 的毫秒不一样。 */
    private val SsaStamp = Pattern.compile("(\\d{1,2}):(\\d{2}):(\\d{2})\\.(\\d{1,2})")

    /**
     * 把一行里两个时间戳都加上 [offsetMs]；负值夹到 0，非时间戳行原样返回。
     *
     * ASS / SSA 的 `Dialogue:` 行是另一种形状（两个时间戳用逗号分隔、百分秒），
     * 先分流给 [shiftSsaLine]，其余按 SRT / VTT 的时间戳行处理。
     *
     * 已推演并用纯 JVM 用例跑过的边界样例（[shiftLine] 是纯函数，不依赖 Android）：
     * · `00:00:01,000 --> 00:00:02,500` +1500 → `00:00:02,500 --> 00:00:04,000`
     * · `00:01:00.500 --> 00:01:02.000` +500 → `00:01:01.000 --> 00:01:02.500`（VTT 的小数点）
     * · `00:00:00,200 --> 00:00:01,000` -500 → `00:00:00,000 --> 00:00:00,500`（夹到 0，不出现负号）
     * · `00:00:01.5 --> 00:00:02.25` +100 → `00:00:01.600 --> 00:00:02.350`（不满三位小数按分数右补零）
     * · `00:00:03,000-->00:00:04,000`（箭头两侧没空格）→ 原样保留写法，只换时间
     * · `2 --> 1 --> 3 秒后见`、`我说明天 09:00:00 --> 开会`（对话内容）不是时间戳形状 → 原样返回
     * · `WEBVTT` / `Kind: captions` / 序号行 / 空行 → 原样返回
     * · `Dialogue: 0,0:00:01.00,0:00:02.50,Default,,0,0,0,,你好` +1500 → 起止都后移，样式与文本不动
     */
    internal fun shiftLine(line: String, offsetMs: Int): String {
        if (offsetMs == 0) return line
        if (SsaDialogue.matcher(line).find()) return shiftSsaLine(line, offsetMs)
        val m = StampLine.matcher(line)
        if (!m.matches()) return line
        val indent = m.group(1).orEmpty()
        val arrow = m.group(7).orEmpty()
        val tail = m.group(13).orEmpty()
        // 两个时间戳各自加 offset，负值在 formatStamp 里夹到 0
        val left = formatStamp(
            millis = parseMillis(m.group(2), m.group(3), m.group(4), m.group(6)) + offsetMs,
            separator = m.group(5)!!
        )
        val right = formatStamp(
            millis = parseMillis(m.group(8), m.group(9), m.group(10), m.group(12)) + offsetMs,
            separator = m.group(11)!!
        )
        return indent + left + arrow + right + tail
    }

    /**
     * ASS / SSA 的 `Dialogue:` 行：前缀之后头两个时间戳各自加 [offsetMs]，保持百分秒写法。
     *
     * 只认前两个时间戳，样式名、层级与正文一律不碰；凑不满两个（说明这行不像话）
     * 就整行原样返回，宁可不偏移也不要改坏正文。
     */
    private fun shiftSsaLine(line: String, offsetMs: Int): String {
        val header = SsaDialogue.matcher(line)
        if (!header.find()) return line
        val prefix = header.group(1)!!
        val body = header.group(2)!!
        val stamps = SsaStamp.matcher(body)
        val out = StringBuilder(body.length)
        var cursor = 0
        var moved = 0
        while (moved < 2 && stamps.find()) {
            val millis = parseMillis(
                stamps.group(1), stamps.group(2), stamps.group(3),
                // 百分秒是两位分数：`.5` == 50cs == 500ms，`.05` 才是 50ms
                (stamps.group(4) ?: "0").padEnd(2, '0').take(2) + "0"
            )
            out.append(body, cursor, stamps.start()).append(formatSsaStamp(millis + offsetMs))
            cursor = stamps.end()
            moved++
        }
        if (moved < 2) return line
        out.append(body, cursor, body.length)
        return prefix + out
    }

    /** ASS 习惯写成一位小时、两位百分秒（`0:01:23.45`），这里照它的写法输出，负值夹到 0。 */
    private fun formatSsaStamp(millis: Long): String {
        val clamped = if (millis < 0L) 0L else millis
        // 百分秒装不下毫秒，四舍五入到最近的 10ms，免得 0.999 被截成 0.99 反复丢时间
        val rounded = (clamped + 5L) / 10L * 10L
        val totalSeconds = rounded / 1000L
        return String.format(
            Locale.US,
            "%d:%02d:%02d.%02d",
            totalSeconds / 3600L,
            (totalSeconds / 60L) % 60L,
            totalSeconds % 60L,
            ((rounded % 1000L) / 10L).toInt()
        )
    }

    /** 整段字幕文字的位移，逐行处理并保留原始换行风格（CRLF 的 \r 跟着行尾留下）。 */
    internal fun shiftText(text: String, offsetMs: Int): String {
        if (offsetMs == 0) return text
        return text.split('\n').joinToString("\n") { shiftLine(it.replace("\r", ""), offsetMs).let { s ->
            // 原档是 CRLF 时把 \r 还原回去，免得某些字幕软件把整档当成一行
            if (it.endsWith("\r")) "$s\r" else s
        } }
    }

    private fun parseMillis(h: String?, mi: String?, s: String?, fraction: String?): Long {
        // 小数秒是「分数」而不是整数：.5 == 500ms，.05 == 50ms，所以右补零再取三位
        val frac = (fraction ?: "0").padEnd(3, '0').take(3).toIntOrNull() ?: 0
        val hours = h!!.toLongOrNull() ?: 0L
        val minutes = mi!!.toLongOrNull() ?: 0L
        val seconds = s!!.toLongOrNull() ?: 0L
        return hours * 3_600_000L + minutes * 60_000L + seconds * 1_000L + frac
    }

    private fun formatStamp(millis: Long, separator: String): String {
        val clamped = if (millis < 0L) 0L else millis
        val totalSeconds = clamped / 1000L
        val ms = (clamped % 1000L).toInt()
        return String.format(
            Locale.US,
            "%02d:%02d:%02d%s%03d",
            totalSeconds / 3600L,
            (totalSeconds / 60L) % 60L,
            totalSeconds % 60L,
            separator,
            ms
        )
    }

    /**
     * 读取原字幕、写出偏移后的副本，返回可直接塞进 SubtitleConfiguration 的 Uri。
     *
     * · content:// 走 ContentResolver，file:// 与其他路径走 File；
     * · 同一来源同一偏移只生成一次（缓存档存在且非空就直接返回）；
     * · 任何失败都返回 null，调用方退回原字幕，不影响起播。
     */
    fun shiftToFile(context: Context, source: Uri, offsetMs: Int, mime: String): Uri? = runCatching {
        if (offsetMs == 0) return@runCatching null
        val raw = readText(context, source) ?: return@runCatching null
        if (raw.isBlank()) return@runCatching null
        val vtt = isVtt(mime, source)
        val shifted = shiftText(raw, offsetMs)
        val dir = File(context.cacheDir, "subs")
        if (!dir.exists() && !dir.mkdirs()) return@runCatching null
        val out = File(dir, "${sanitize(source)}.$offsetMs.${suffix(mime, source)}")
        if (out.length() > 0L) return@runCatching Uri.fromFile(out)
        // 先写临时档再改名：进程被杀在中间时不会留下一个「看起来可用」的半截档
        val tmp = File(dir, out.name + ".tmp")
        tmp.writeText(if (vtt) ensureVttHeader(shifted) else shifted)
        val ok = tmp.renameTo(out) || run {
            runCatching { out.writeBytes(tmp.readBytes()) }.isSuccess
        }
        runCatching { tmp.delete() }
        if (ok && out.length() > 0L) Uri.fromFile(out) else null
    }.getOrNull()

    private fun readText(context: Context, source: Uri): String? {
        if (source.path?.isNotEmpty() == true && (source.scheme == null || source.scheme == "file")) {
            val file = File(source.path!!)
            if (!file.isFile || file.length() > MaxInputBytes) return null
            return runCatching { decode(file.readBytes()) }.getOrNull()
        }
        return runCatching {
            // 大小问 ContentResolver：InputStream.available() 只保证「已缓冲的字节」，
            // 拿它当上限会把正常字幕误判成超大，也可能完全拦不住
            val size = context.contentResolver
                .openFileDescriptor(source, "r")
                ?.use { it.statSize }
                ?: -1L
            if (size > MaxInputBytes) return@runCatching null
            context.contentResolver.openInputStream(source)?.use { decode(it.readBytes()) }
        }.getOrNull()
    }

    /**
     * 字幕档不一定是 UTF-8：国内下载的 SRT / ASS 大量是 GBK，繁体站点常见 Big5。
     * 按 UTF-8 硬解会得到一堆替换符，写回去就是把字幕改成乱码，所以先试出来再落盘。
     */
    private fun decode(bytes: ByteArray): String {
        val text = String(bytes, Charsets.UTF_8)
        if (!text.contains('\uFFFD')) return text
        for (name in FallbackCharsets) {
            val alt = runCatching { String(bytes, Charset.forName(name)) }.getOrNull() ?: continue
            if (!alt.contains('\uFFFD')) return alt
        }
        return text
    }

    private fun isVtt(mime: String?, source: Uri): Boolean {
        if (mime.equals(MimeTypes.TEXT_VTT, ignoreCase = true)) return true
        if (mime?.endsWith("subrip", ignoreCase = true) == true) return false
        if (mime.equals(MimeTypes.TEXT_SSA, ignoreCase = true)) return false
        return ext(source) == "vtt"
    }

    private fun isSsa(mime: String?, source: Uri): Boolean {
        if (mime.equals(MimeTypes.TEXT_SSA, ignoreCase = true)) return true
        val ext = ext(source)
        return ext == "ass" || ext == "ssa"
    }

    /** 缓存档的扩展名只影响可读性（真正按 MIME 选解析器），但别写成一个骗人的名字。 */
    private fun suffix(mime: String?, source: Uri): String = when {
        isVtt(mime, source) -> "vtt"
        isSsa(mime, source) -> "ass"
        else -> "srt"
    }

    private fun ext(source: Uri): String =
        source.toString().substringAfterLast('.', "").lowercase()

    /** VTT 档第一行必须是 WEBVTT，偏移后补上，避免 ExoPlayer 直接拒绝解析。 */
    private fun ensureVttHeader(body: String): String {
        val first = body.lineSequence().firstOrNull().orEmpty()
        return if (first.startsWith("WEBVTT", ignoreCase = true)) body else "WEBVTT\n\n$body"
    }

    /** 档名里只留安全字符，偏移量与扩展名由调用端拼接。 */
    private fun sanitize(source: Uri): String {
        val raw = source.lastPathSegment ?: source.toString()
        val cleaned = raw.map { if (it.isLetterOrDigit() || it == '.' || it == '-' || it == '_') it else '_' }
            .joinToString("")
            .trim('_')
        return cleaned.ifBlank { "subtitle" }.take(80)
    }
}

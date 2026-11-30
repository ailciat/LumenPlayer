package com.lumen.player.ui.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * 投屏时手机侧的本地文件 HTTP 服务。
 *
 * 为什么不直接用库内置的那个（UPnPCast 的 LocalFileServer，基于 NanoHTTPD 2.3.1）：
 * · 它的本机 IP 取「枚举到的第一个 up 且非回环的 IPv4」，没有 site-local / VPN / 蜂窝过滤，
 *   挂了 VPN、开了热点、或多网卡时经常拿到一个电视根本回不去的地址，兜底还是 127.0.0.1；
 * · 它的 URL 形如 /file/&lt;base64token&gt;，里面没有扩展名，于是 DIDL 里猜的 mime 与
 *   HTTP 头里真实的 Content-Type 对不上（mkv 会被写成 video/mp4）；
 * · token 表是 64 条 LRU，切几集之后正在放的 URL 可能被挤掉变成 404；
 * · nanohttpd 2.3.1 发响应时会再补一条 Content-Length，线上出现两个同名头。
 * 这里只做投屏需要的那一小块：GET / HEAD + 单段 Range + 按扩展名的 Content-Type，
 * 绑 0.0.0.0 全接口，URL 由 [Lan] 现算 —— 换网卡只是换 URL，不用重启监听。
 */
object CastStream {

    /** 分段写出的缓冲区：64KB 偏慢，再大就在低内存 ROM 上浪费。 */
    private const val BUFFER_BYTES = 128 * 1024
    private const val MAX_CONCURRENT = 8
    private const val SO_TIMEOUT_MS = 30_000
    private const val MAX_LINE = 8 * 1024
    private const val PREFIX = "/stream/"

    private val random = SecureRandom()
    private val active = AtomicInteger(0)
    private val pool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "LumenCast-Http").apply { isDaemon = true }
    }

    @Volatile
    private var listener: ServerSocket? = null

    @Volatile
    private var thread: Thread? = null

    // token <-> 绝对路径。同一个文件复用同一个 token，电视端重连时 URL 不变。
    private val byToken = HashMap<String, String>()
    private val byPath = HashMap<String, String>()

    val listeningPort: Int get() = listener?.localPort ?: -1

    /** 起服务（已起就直接返回 true）。绑定失败返回 false，调用方退回库内置的流服务。 */
    fun ensureStarted(): Boolean {
        if (thread?.isAlive == true) return true
        return synchronized(this) {
            if (thread?.isAlive == true) {
                true
            } else {
                val socket = runCatching {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(0), 32)
                    }
                }.getOrNull()
                if (socket == null) {
                    false
                } else {
                    listener = socket
                    thread = Thread({ acceptLoop(socket) }, "LumenCast-Http-Listen").apply {
                        isDaemon = true
                        start()
                    }
                    true
                }
            }
        }
    }

    fun stop() {
        val socket = synchronized(this) {
            val current = listener
            listener = null
            thread = null
            byToken.clear()
            byPath.clear()
            current
        }
        runCatching { socket?.close() }
    }

    /**
     * 给一个本地文件生成设备可访问的 URL。
     * 末尾带上真实文件名（含扩展名），这样接收端即使不看 DIDL、只按 URL 猜容器格式也能猜对。
     */
    fun urlFor(host: String, file: File): String? {
        val port = listeningPort
        if (port <= 0) return null
        val path = file.absolutePath
        val token = synchronized(this) {
            byPath[path] ?: run {
                val fresh = ByteArray(6).also { random.nextBytes(it) }
                    .joinToString("") { "%02x".format(it) }
                byPath[path] = fresh
                byToken[fresh] = path
                fresh
            }
        }
        return "http://$host:$port$PREFIX$token/${encodeName(file.name)}"
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!Thread.currentThread().isInterrupted) {
            val client = try {
                socket.accept()
            } catch (_: IOException) {
                return // stop() 关掉监听套接字会走到这里
            }
            if (active.get() >= MAX_CONCURRENT) {
                runCatching { client.close() }
                continue
            }
            pool.execute {
                active.incrementAndGet()
                try {
                    serve(client)
                } catch (_: IOException) {
                    // 拖进度、切集、断开时客户端半路拔线是常态，不是错误
                } finally {
                    runCatching { client.close() }
                    active.decrementAndGet()
                }
            }
        }
    }

    private fun serve(socket: Socket) {
        socket.soTimeout = SO_TIMEOUT_MS
        val input = BufferedInputStream(socket.getInputStream(), 8 * 1024)
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val path = parts[1]
        val headers = HashMap<String, String>(8)
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).lowercase()] = line.substring(colon + 1).trim()
        }
        val out = BufferedOutputStream(socket.getOutputStream(), 32 * 1024)
        val headOnly = method == "HEAD"

        if (method == "OPTIONS") {
            writeHead(out, "204 No Content", mapOf("Allow" to "GET, HEAD, OPTIONS"))
            runCatching { out.flush() }
            return
        }
        if (method != "GET" && method != "HEAD") {
            writeBody(out, "405 Method Not Allowed", "text/plain; charset=utf-8", "GET or HEAD\n", headOnly,
                extra = mapOf("Allow" to "GET, HEAD, OPTIONS"))
            return
        }
        if (!path.startsWith(PREFIX)) {
            writeBody(out, "404 Not Found", "text/plain; charset=utf-8", "Not found\n", headOnly)
            return
        }
        val token = path.substring(PREFIX.length).substringBefore('/', "")
        val file = synchronized(this) { byToken[token] }?.let(::File)
        val size = file?.takeIf { it.isFile }?.length() ?: 0L
        if (file == null || size <= 0L) {
            // 文件被删 / 被移走：给 404 而不是 500，接收端才会老实停下，不会反复重试
            writeBody(out, "404 Not Found", "text/plain; charset=utf-8", "Gone\n", headOnly)
            return
        }

        var start = 0L
        var end = size - 1
        var partial = false
        when (val range = parseRange(headers["range"], size)) {
            is Segment -> {
                start = range.start
                end = range.end
                partial = true
            }
            is Unsatisfiable -> {
                writeHead(out, "416 Range Not Satisfiable", mapOf(
                    "Content-Type" to "text/plain; charset=utf-8",
                    "Content-Range" to "bytes */${range.size}",
                    "Content-Length" to "0"
                ))
                runCatching { out.flush() }
                return
            }
            NoRange -> Unit
        }

        val extra = linkedMapOf(
            "Content-Type" to mimeOf(file.name),
            "Accept-Ranges" to "bytes",
            "Content-Length" to (end - start + 1).toString()
        )
        if (partial) extra["Content-Range"] = "bytes $start-$end/$size"
        writeHead(out, if (partial) "206 Partial Content" else "200 OK", extra)
        runCatching { out.flush() }
        if (headOnly) return
        pipeFile(file, start, end - start + 1, out)
        runCatching { out.flush() }
    }

    /** 分段写出。客户端半路拔线时静默收尾，不抛给上层刷日志。 */
    private fun pipeFile(file: File, start: Long, length: Long, out: OutputStream) {
        val buffer = ByteArray(BUFFER_BYTES)
        runCatching {
            BufferedInputStream(file.inputStream(), BUFFER_BYTES).use { stream ->
                var skipped = 0L
                while (skipped < start) {
                    val n = stream.skip(start - skipped)
                    if (n <= 0L) return@use
                    skipped += n
                }
                var left = length
                while (left > 0L) {
                    val want = minOf(buffer.size.toLong(), left).toInt()
                    val read = stream.read(buffer, 0, want)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    left -= read
                }
            }
        }
    }

    private fun writeHead(out: OutputStream, status: String, headers: Map<String, String>) {
        val sb = StringBuilder(256)
        sb.append("HTTP/1.1 ").append(status).append("\r\n")
        sb.append("Connection: close\r\n")
        headers.forEach { (key, value) -> sb.append(key).append(": ").append(value).append("\r\n") }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.US_ASCII))
    }

    private fun writeBody(
        out: OutputStream,
        status: String,
        contentType: String,
        text: String,
        headOnly: Boolean,
        extra: Map<String, String> = emptyMap()
    ) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val headers = LinkedHashMap<String, String>(extra.size + 2)
        headers.putAll(extra)
        headers["Content-Type"] = contentType
        headers["Content-Length"] = bytes.size.toString()
        writeHead(out, status, headers)
        if (!headOnly) out.write(bytes)
        runCatching { out.flush() }
    }

    /** 逐字节读一行（请求头只有几行，比 BufferedReader 更容易在超时时保住已读到的内容）。 */
    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder(64)
        var seen = 0
        while (true) {
            val byte = input.read()
            if (byte < 0) return if (sb.isEmpty()) null else sb.toString()
            if (++seen > MAX_LINE) return null
            if (byte == 10) {
                val line = sb.toString()
                return if (line.endsWith("\r")) line.dropLast(1) else line
            }
            sb.append(byte.toChar())
        }
    }

    /** 文件名只留安全字符，空格和中文按百分号转义（不依赖 android.net.Uri，这样能在 JVM 上直接测）。 */
    private fun encodeName(name: String): String = buildString {
        for (byte in name.toByteArray(Charsets.UTF_8)) {
            val code = byte.toInt() and 0xFF
            when {
                code in 0x30..0x39 || code in 0x41..0x5A || code in 0x61..0x7A ||
                    code == 0x2D || code == 0x2E || code == 0x5F || code == 0x7E -> append(code.toChar())
                else -> append("%%%02X".format(code))
            }
        }
    }

    private fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov", "qt" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "ts", "m2ts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "3gp" -> "video/3gpp"
        "mpg", "mpeg" -> "video/mpeg"
        "wmv" -> "video/x-ms-wmv"
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "flac" -> "audio/flac"
        "wav" -> "audio/x-wav"
        "ogg", "oga" -> "audio/ogg"
        "srt" -> "text/srt"
        "vtt" -> "text/vtt"
        "ass", "ssa" -> "text/plain"
        else -> "application/octet-stream"
    }

    /** 给 DIDL 用的同一个扩展名 → mime 映射，保持和 HTTP 头一致。 */
    fun mimeType(fileName: String): String = mimeOf(fileName)
}

private sealed interface RangeVerdict
private object NoRange : RangeVerdict
private class Unsatisfiable(val size: Long) : RangeVerdict
private class Segment(val start: Long, val end: Long) : RangeVerdict

/**
 * 单段区间解析。语义严格按 RFC 7233：
 * · bytes=start- / bytes=start-end → 对应区间
 * · bytes=-N → 最后 N 个字节（库内置实现把这条做成了 0..N，是错的）
 * · 看不懂的单位、多段区间 → 按规范允许直接忽略，回整份 200，别回 206 装成部分响应
 * · 越界（起点超过文件末尾、end < start）→ 416
 */
private fun parseRange(header: String?, size: Long): RangeVerdict {
    if (header == null) return NoRange
    if (!header.startsWith("bytes=", ignoreCase = true) || header.contains(',')) return NoRange
    val spec = header.substring(6).trim()
    val dash = spec.indexOf('-')
    if (spec.isEmpty() || dash < 0) return NoRange
    val from = spec.substring(0, dash).trim()
    val to = spec.substring(dash + 1).trim()
    val last = size - 1
    if (from.isEmpty()) {
        val tail = to.toLongOrNull() ?: return NoRange
        if (tail <= 0L) return Unsatisfiable(size)
        return Segment((size - tail).coerceAtLeast(0L), last)
    }
    val first = from.toLongOrNull() ?: return NoRange
    val requestedEnd = if (to.isEmpty()) last else (to.toLongOrNull() ?: return NoRange)
    if (first < 0L || first > last || requestedEnd < first) return Unsatisfiable(size)
    return Segment(first, requestedEnd.coerceAtMost(last))
}

/**
 * 挑一个局域网里其它设备真能访问到的本机 IPv4。
 * 先问 ConnectivityManager 要「Wi-Fi / 以太网」这类非 VPN 网络上的地址，再退到网卡枚举，
 * 两条路都排除回环、169.254.* 链路本地和非私有网段 —— 库自己那套是「枚举到第一个就用」，
 * 在多网卡 / 热点 / VPN 并存时经常挑错，挑错的表现就是电视连不上、或者干脆投不上。
 */
object Lan {

    fun ipv4(context: Context): String? {
        val manager = runCatching { context.getSystemService(ConnectivityManager::class.java) }.getOrNull()
            ?: return fallback()
        val activeNetwork = runCatching { manager.activeNetwork }.getOrNull()
        val ordered = ArrayList<Network>(4)
        activeNetwork?.let { ordered += it }
        runCatching { manager.allNetworks }.getOrNull()?.forEach { if (it != activeNetwork) ordered += it }
        for (network in ordered) {
            val caps = runCatching { manager.getNetworkCapabilities(network) }.getOrNull() ?: continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) continue
            val props: LinkProperties = runCatching { manager.getLinkProperties(network) }.getOrNull() ?: continue
            for (link in props.linkAddresses) {
                val address = link.address as? Inet4Address ?: continue
                if (address.isLoopbackAddress || address.isLinkLocalAddress || !address.isSiteLocalAddress) continue
                val host = address.hostAddress
                if (!host.isNullOrEmpty()) return host
            }
        }
        return fallback()
    }

    /** 网卡名优先级：Wi-Fi 系 > 以太网系 > 热点口 > 桥接 > 其余。 */
    private fun fallback(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { net ->
                runCatching { net.isUp && !net.isLoopback && !net.isVirtual }.getOrDefault(false)
            }
            .sortedBy { rank(it.name ?: "") }
            .asSequence()
            .flatMap { runCatching { it.inetAddresses.toList() }.getOrNull().orEmpty().asSequence() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun rank(name: String): Int = when {
        name.startsWith("wlan") || name.startsWith("wifi") || name.startsWith("ath") -> 0
        name.startsWith("eth") -> 1
        name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 2
        name.startsWith("br") || name.startsWith("lan") -> 3
        else -> 4
    }
}

/**
 * SetAVTransportURI 用的 DIDL-Lite。
 *
 * 库的 MetadataBuilder 只有在 CastOptions.metadata 为空时才自己拼，且默认不写 size / duration，
 * 还会因为 URL 里没有扩展名而把 mime 猜成 video/mp4。这里自己拼：
 * res@protocolInfo 与流服务真正回吐的 Content-Type 一致，并把时长、大小带上 ——
 * 不少电视 / 盒子是拿 duration 决定进度条能不能拖的。
 * 字幕是可选项：给了就多一条 sec:SubtitleUri 和第二个 res，设备不认时调用方会退回纯视频再投一次。
 */
object Didl {

    fun video(
        title: String,
        url: String,
        mime: String,
        sizeBytes: Long,
        durationMs: Long,
        subtitleUrl: String? = null
    ): String {
        val cleanMime = if (mime == "application/octet-stream") "video/mp4" else mime
        val root = buildString {
            append("<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" ")
            append("xmlns:dc=\"http://purl.org/dc/elements/1.1/\" ")
            append("xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\"")
            if (subtitleUrl != null) append(" xmlns:sec=\"http://www.samsung.com/sec/\"")
            append(">")
        }
        return buildString {
            append(root)
            append("\n<item id=\"0\" parentID=\"0\" restricted=\"1\">")
            append("\n<dc:title>").append(escape(title)).append("</dc:title>")
            append("\n<upnp:class>object.item.videoItem</upnp:class>")
            if (subtitleUrl != null) {
                append("\n<sec:SubtitleUri>").append(escapeUrl(subtitleUrl)).append("</sec:SubtitleUri>")
            }
            append("\n<res protocolInfo=\"http-get:*:").append(cleanMime).append(":*\"")
            if (sizeBytes > 0L) append(" size=\"").append(sizeBytes).append("\"")
            if (durationMs > 0L) append(" duration=\"").append(duration(durationMs)).append("\"")
            append(">").append(escapeUrl(url)).append("</res>")
            if (subtitleUrl != null) {
                append("\n<res protocolInfo=\"http-get:*:").append(subtitleMime(subtitleUrl)).append(":*\">")
                append(escapeUrl(subtitleUrl)).append("</res>")
            }
            append("\n</item>\n</DIDL-Lite>")
        }
    }

    private fun duration(ms: Long): String {
        val total = ms / 1000
        return "%02d:%02d:%02d.%03d".format(total / 3600, (total % 3600) / 60, total % 60, ms % 1000)
    }

    private fun subtitleMime(url: String): String {
        val name = url.substringBefore('#').substringBefore('?').substringAfterLast('/', "")
        return CastStream.mimeType(runCatching { URLDecoder.decode(name, "UTF-8") }.getOrDefault(name))
    }

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun escapeUrl(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}

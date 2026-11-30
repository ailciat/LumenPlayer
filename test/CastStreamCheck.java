// 手机侧推流服务的独立校验（不需要手机、不需要模拟器）。
//
// app/src/main/java/com/lumen/player/ui/cast/CastStream.kt 里那套 HTTP 逻辑不依赖任何
// Android API，所以可以直接在 JVM 上跑真实套接字来验：Range 的四种写法、416、HEAD、
// 半路断线、token 生命周期，以及 DIDL 与 HTTP 头是否一致。
// 跑法见同目录 run.sh（要先 ./gradlew assembleRelease 产出 kotlin-classes）。
import com.lumen.player.ui.cast.CastStream;
import com.lumen.player.ui.cast.Didl;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;

public class CastStreamCheck {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok, Object detail) {
        System.out.println((ok ? "  PASS " : "  FAIL ") + name + "  | " + detail);
        if (ok) pass++; else fail++;
    }

    static class Resp {
        String status; Map<String,String> h = new LinkedHashMap<>(); List<String> raw = new ArrayList<>(); byte[] body = new byte[0];
    }

    static Resp req(int port, String path, String range, String method, int stopAfter) throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress("127.0.0.1", port), 5000);
        s.setSoTimeout(8000);
        StringBuilder sb = new StringBuilder(method + " " + path + " HTTP/1.1\r\nHost: 127.0.0.1\r\n");
        if (range != null) sb.append("Range: ").append(range).append("\r\n");
        sb.append("Connection: close\r\n\r\n");
        s.getOutputStream().write(sb.toString().getBytes());
        s.getOutputStream().flush();
        InputStream in = s.getInputStream();
        Resp r = new Resp();
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        int prev = -1, n = 0;
        while (true) { int b = in.read(); if (b < 0) break; header.write(b); n++;
            if (b == 10 && prev == 13) { String block = header.toString("US-ASCII"); if (block.endsWith("\r\n\r\n")) break; }
            prev = b; if (n > 65536) break; }
        String block = header.toString("US-ASCII");
        String[] lines = block.split("\r\n");
        r.status = lines[0];
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isEmpty()) continue;
            r.raw.add(lines[i]);
            int c = lines[i].indexOf(':');
            if (c > 0) r.h.put(lines[i].substring(0, c).toLowerCase(), lines[i].substring(c + 1).trim());
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] buf = new byte[64 * 1024];
        int got = 0, read;
        while ((read = in.read(buf)) > 0) {
            int want = stopAfter > 0 ? Math.min(read, stopAfter - got) : read;
            if (want > 0) body.write(buf, 0, want);
            got += read;
            if (stopAfter > 0 && got >= stopAfter) break;
        }
        r.body = body.toByteArray();
        s.close();
        return r;
    }

    public static void main(String[] args) throws Exception {
        File dir = new File("/tmp/streamtest/files");
        dir.mkdirs();
        File mkv = new File(dir, "第1集 1080p.mkv");
        int size = 1_000_000;
        byte[] data = new byte[size];
        for (int i = 0; i < size; i++) data[i] = (byte) (i % 251);
        Files.write(mkv.toPath(), data);

        check("起服务", CastStream.INSTANCE.ensureStarted(), "port=" + CastStream.INSTANCE.getListeningPort());
        check("重复起服务不换端口", CastStream.INSTANCE.ensureStarted() && CastStream.INSTANCE.ensureStarted(), "port=" + CastStream.INSTANCE.getListeningPort());
        String url = CastStream.INSTANCE.urlFor("127.0.0.1", mkv);
        check("URL 生成", url != null && url.startsWith("http://127.0.0.1:"), url);
        check("同一文件 URL 稳定", url.equals(CastStream.INSTANCE.urlFor("127.0.0.1", mkv)), "ok");
        String path = URI.create(url).getPath();
        check("URL 带扩展名", path.endsWith(".mkv"), path);

        int port = CastStream.INSTANCE.getListeningPort();
        Resp full = req(port, path, null, "GET", 0);
        check("无 Range -> 200", full.status.contains("200 OK"), full.status);
        check("Content-Type", "video/x-matroska".equals(full.h.get("content-type")), full.h.get("content-type"));
        check("Accept-Ranges", "bytes".equals(full.h.get("accept-ranges")), full.h.get("accept-ranges"));
        check("整份字节数", full.body.length == size, full.body.length);
        long cl = full.raw.stream().filter(l -> l.toLowerCase().startsWith("content-length")).count();
        check("只有一个 Content-Length（库那边会重复两个）", cl == 1, cl + " 条");
        check("Content-Length 与实际一致", String.valueOf(size).equals(full.h.get("content-length")), full.h.get("content-length"));
        check("没有 Content-Range", full.h.get("content-range") == null, full.h.get("content-range"));
        boolean same = true; for (int i = 0; i < size; i++) if (full.body[i] != data[i]) { same = false; break; }
        check("整份内容逐字节相同", same, "");

        Resp seg = req(port, path, "bytes=100-199", "GET", 0);
        check("单段区间 -> 206", seg.status.contains("206"), seg.status);
        check("206 长度", seg.body.length == 100, seg.body.length);
        check("Content-Range 值", "bytes 100-199/1000000".equals(seg.h.get("content-range")), seg.h.get("content-range"));
        boolean segOk = true; for (int i = 0; i < 100; i++) if (seg.body[i] != data[100 + i]) segOk = false;
        check("区间内容正确", segOk, "");

        Resp open = req(port, path, "bytes=999990-", "GET", 0);
        check("开放式区间 bytes=999990-", open.status.contains("206") && open.body.length == 10 && "bytes 999990-999999/1000000".equals(open.h.get("content-range")), open.h.get("content-range") + " len=" + open.body.length);

        Resp suffix = req(port, path, "bytes=-5", "GET", 0);
        check("后缀区间 bytes=-5 = 最后 5 字节", suffix.status.contains("206") && suffix.body.length == 5 && "bytes 999995-999999/1000000".equals(suffix.h.get("content-range")), suffix.h.get("content-range") + " len=" + suffix.body.length);

        Resp oob = req(port, path, "bytes=2000000-3000000", "GET", 0);
        check("越界 -> 416", oob.status.contains("416"), oob.status);
        check("416 带 bytes */size", ("bytes */" + size).equals(oob.h.get("content-range")), oob.h.get("content-range"));

        Resp bad = req(port, path, "bytes=abc-def", "GET", 0);
        check("看不懂的 Range -> 忽略并回整份 200（库会假装 206）", bad.status.contains("200 OK") && bad.body.length == size && bad.h.get("content-range") == null, bad.status + " len=" + bad.body.length);

        Resp multi = req(port, path, "bytes=0-1,5-6", "GET", 0);
        check("多段区间 -> 忽略回 200", multi.status.contains("200 OK") && multi.body.length == size, multi.status + " len=" + multi.body.length);

        Resp unit = req(port, path, "items=0-1", "GET", 0);
        check("非 bytes 单位 -> 忽略回 200", unit.status.contains("200 OK") && unit.body.length == size, unit.status);

        Resp endBigger = req(port, path, "bytes=500-999999999", "GET", 0);
        check("终点超出被截到文件末尾", "bytes 500-999999/1000000".equals(endBigger.h.get("content-range")), endBigger.h.get("content-range"));

        Resp head = req(port, path, "bytes=100-199", "HEAD", 0);
        check("HEAD 只回头不给 body", head.status.contains("206") && head.body.length == 0 && "100".equals(head.h.get("content-length")), head.status + " body=" + head.body.length);

        Resp gone = req(port, "/stream/deadbeef/nope.mkv", null, "GET", 0);
        check("未知 token -> 404", gone.status.contains("404"), gone.status);

        Resp other = req(port, "/file/whatever", null, "GET", 0);
        check("非 /stream 路径 -> 404", other.status.contains("404"), other.status);

        Resp post = req(port, path, null, "POST", 0);
        check("POST -> 405 + Allow", post.status.contains("405") && "GET, HEAD, OPTIONS".equals(post.h.get("allow")), post.status);

        // 客户端半路拔线（电视拖进度 / 切集就是这个动作）
        for (int i = 0; i < 20; i++) { req(port, path, "bytes=0-", "GET", 4096); }
        Resp after = req(port, path, "bytes=100-199", "GET", 0);
        check("20 次半路断开之后仍能正常服务", after.status.contains("206") && after.body.length == 100, after.status);

        // DIDL
        String meta = Didl.INSTANCE.video("A & B <x>", url, CastStream.INSTANCE.mimeType("a.mkv"), size, 3_725_400L, "http://127.0.0.1:1/sub.srt");
        check("DIDL protocolInfo 与 HTTP 头一致", meta.contains("protocolInfo=\"http-get:*:video/x-matroska:*\""), "");
        check("DIDL 带 size", meta.contains("size=\"1000000\""), "");
        check("DIDL 时长格式 H:MM:SS.mmm", meta.contains("duration=\"01:02:05.400\""), meta.substring(meta.indexOf("duration=\""), meta.indexOf("duration=\"") + 30));
        check("DIDL 转义标题", meta.contains("A &amp; B &lt;x&gt;"), "");
        check("DIDL 字幕增强", meta.contains("sec:SubtitleUri") && meta.contains("xmlns:sec=\"http://www.samsung.com/sec/\"") && meta.contains("video/x-matroska") , "");
        check("字幕 mime 从文件名推", meta.contains("protocolInfo=\"http-get:*:text/srt:*\""), "");
        String plain = Didl.INSTANCE.video("t", url, "application/octet-stream", 0L, 0L, null);
        check("没有时长/大小时不写这两个属性", !plain.contains("size=") && !plain.contains("duration=") && plain.contains("http-get:*:video/mp4:*"), "");

        CastStream.INSTANCE.stop();
        check("stop 之后可以重新起", CastStream.INSTANCE.ensureStarted() && CastStream.INSTANCE.getListeningPort() > 0, "port=" + CastStream.INSTANCE.getListeningPort());
        Resp stale = req(CastStream.INSTANCE.getListeningPort(), path, null, "GET", 0);
        check("重启后旧 token 失效（不残留）", stale.status.contains("404"), stale.status);
        CastStream.INSTANCE.stop();
        System.out.println("== 结果：" + fail + " 项失败 / " + pass + " 项通过 ==");
        if (fail > 0) System.exit(1);
    }
}

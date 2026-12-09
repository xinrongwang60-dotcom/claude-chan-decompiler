/**
 * Routes —— 各业务路由的共享基类（v3.17.2 拆分自 ApiRoutes）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-10（v3.17.2）
 *
 * 【为什么拆】
 * ApiRoutes 原来 2000 行一个类，改一处路由要在几千行里翻。按业务拆开后：
 *   ProjectRoutes / FileRoutes / SearchRoutes / NavRoutes
 *   EngineRoutes  / AiRoutes   / HistoryRoutes / MiscRoutes
 * 每个文件只装一件事，且都继承本类拿到 server / session 与公共工具方法。
 *
 * 【约定】
 * 这里的成员一律包级可见（不是 private），供同包子类直接调用；
 * 对外仍然只有 ApiRoutes 一个入口，URL 契约完全不变。
 */
package cn.wxr.decompiler.core.http;

import cn.wxr.decompiler.core.AiChatStore;
import cn.wxr.decompiler.core.AiService;
import cn.wxr.decompiler.core.ArchiveBrowser;
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.ContentSniff;
import cn.wxr.decompiler.core.EngineOptions;
import cn.wxr.decompiler.core.GradleExporter;
import cn.wxr.decompiler.core.HistoryStore;
import cn.wxr.decompiler.core.Log;
import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.core.Json;
import cn.wxr.decompiler.core.MediaTypes;
import cn.wxr.decompiler.core.NavIndex;
import cn.wxr.decompiler.core.OfficeEdit;
import cn.wxr.decompiler.core.OfficeText;
import cn.wxr.decompiler.core.OfficeValidator;
import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.core.SecurityAudit;
import cn.wxr.decompiler.core.TextFile;
import cn.wxr.decompiler.core.TextLoader;
import cn.wxr.decompiler.core.UserData;
import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.EngineLog;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

abstract class Routes {

    final LocalApiServer server;
    final ApiRoutes.Session session;

    Routes(LocalApiServer server, ApiRoutes.Session session) {
        this.server = server;
        this.session = session;
    }

    static cn.wxr.decompiler.engine.EngineLog log(final StringBuilder sb) {
        return new cn.wxr.decompiler.engine.EngineLog() {
            public void info(String m) {
                if (m != null && !m.isEmpty() && sb.length() < 8000) sb.append(m).append('\n');
            }
        };
    }

    /** 当前引擎名。 */
    String currentEngineName() {
        Engine e = session.engine == null ? session.fernflower : session.engine;
        return e.name();
    }


    static int intOf(Object o, int def) {
        if (o instanceof Number) return ((Number) o).intValue();
        if (o == null) return def;
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return def;
        }
    }

    // ---------- 工具 ----------

    static Map<String, Object> targetJson(NavIndex.Target t) {
        Map<String, Object> m = LocalApiServer.map("kind", t.kind);
        m.put("internal", t.internal);
        m.put("sig", t.sig);
        m.put("display", t.display);
        m.put("javaRel", t.javaRel());
        return m;
    }

    /**
     * wxr 2026-12-06 安全加固：客户端传入的 rel 必须是工程内相对路径。
     * 拒绝绝对路径、盘符路径和 .. 回溯，防止越界读写。
     */
    static String safeRel(String rel) {
        if (rel == null) return null;
        String r = rel.replace('\\', '/');
        while (r.startsWith("./")) r = r.substring(2);
        if (r.startsWith("/") || r.matches("^[A-Za-z]:.*") || "..".equals(r)
                || r.contains("../") || r.endsWith("/..")) {
            throw new IllegalArgumentException("非法文件路径: " + rel);
        }
        return r;
    }

    /** 写目标必须落在解包目录或反编译目录内。 */
    static void requireInside(Project p, File target, String rel) throws Exception {
        String canon = target.getCanonicalPath();
        String dec = p.decompiledDir.getCanonicalPath();
        String unp = p.unpackedDir.getCanonicalPath();
        boolean ok = canon.equals(dec) || canon.startsWith(dec + File.separator)
                || canon.equals(unp) || canon.startsWith(unp + File.separator);
        if (!ok) throw new IllegalArgumentException("拒绝访问工程目录之外的文件: " + rel);
    }

    static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    static String baseName(String rel) {
        int i = rel.lastIndexOf('/');
        return i < 0 ? rel : rel.substring(i + 1);
    }

    static String dirName(String rel) {
        int i = rel.lastIndexOf('/');
        return i < 0 ? "" : rel.substring(0, i);
    }

    static String extOf(String rel) {
        String b = baseName(rel);
        int i = b.lastIndexOf('.');
        return i <= 0 ? "" : b.substring(i + 1);
    }

    /** v3.17.0：工作区根的类型（决定左侧树用什么图标与默认打开方式）。 */
    static String kindOf(File f) {
        if (f == null) return "file";
        if (f.isDirectory()) return "folder";
        String n = f.getName().toLowerCase();
        if (n.endsWith(".apk") || n.endsWith(".aab")) return "apk";
        if (n.endsWith(".dex")) return "dex";
        if (n.endsWith(".class")) return "class";
        // v3.18.0：统一读 FormatDetect 的清单，冷门格式（aar/xapk/jmod/crx/nupkg/whl…）也算归档
        if (cn.wxr.decompiler.core.FormatDetect.isArchiveExt(n)) return "archive";
        return "file";
    }

    static long sizeOf(Project p, String rel) {
        try {
            File f = p.javaFileFor(rel);
            if (f == null || !f.isFile()) f = p.fileInUnpacked(rel);
            return (f != null && f.isFile()) ? f.length() : 0L;
        } catch (Exception ignored) {
            return 0L;
        }
    }

    // ---------- v3.12.0 版本历史 JSON ----------

    /** 按文件识别版本组并回传完整版本列表（按内容指纹，拖入历史版本也能认出）。 */
    static Map<String, Object> versionOf(File f) throws Exception {
        HistoryStore.Group g = HistoryStore.identify(f);
        Map<String, Object> r = LocalApiServer.map("ok", true);
        r.put("path", f.getAbsolutePath());
        r.put("matched", g != null);
        if (g == null) {
            r.put("group", "");
            r.put("source", f.getAbsolutePath());
            r.put("versions", LocalApiServer.arr(new ArrayList<Object>()));
        } else {
            r.putAll(groupJson(g));
        }
        return r;
    }

    static Map<String, Object> groupJson(HistoryStore.Group g) {
        Map<String, Object> m = LocalApiServer.map("group", g.dir.getName());
        m.put("source", g.source == null ? "" : g.source);
        List<Object> vs = new ArrayList<Object>();
        for (HistoryStore.Version v : g.versions) vs.add(versionJson(v));
        m.put("versions", LocalApiServer.arr(vs));
        return m;
    }

    static Map<String, Object> versionJson(HistoryStore.Version v) {
        Map<String, Object> m = LocalApiServer.map("ts", v.ts);
        m.put("type", v.type);
        m.put("label", v.display());
        m.put("size", v.size);
        m.put("file", v.file);
        m.put("note", v.note == null ? "" : v.note);
        m.put("immutable", v.immutable);
        return m;
    }

    /** 二进制查看接口入参：绝对路径 path 或工程内 rel 二选一，必须是真实文件。 */
    File binaryFile(String path, String rel) throws Exception {
        File f = null;
        if (path != null && !path.trim().isEmpty()) {
            f = new File(path.trim());
        } else if (rel != null && !rel.trim().isEmpty()) {
            Project p = session.require();
            String safe = safeRel(rel);
            f = p.fileInUnpacked(safe);
            if (f == null || !f.isFile()) f = p.javaFileFor(safe);
            if (f != null) requireInside(p, f, safe);
        } else {
            throw new IllegalArgumentException("缺少 path / rel");
        }
        if (f == null || !f.isFile()) throw new IllegalArgumentException("文件不存在: " + (path == null ? rel : path));
        return f;
    }

    /** 压缩包接口入参校验：不存在 / 不支持的格式都给出可读错误。 */
    static File archiveFile(String path) {
        if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
        File f = new File(path.trim());
        if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
        if (!ArchiveBrowser.isArchive(f))
            throw new IllegalArgumentException(ArchiveBrowser.unsupportedReason(f.getName()));
        return f;
    }

    @SuppressWarnings("unchecked")
    static List<String> chainOf(Object o) {
        List<String> out = new ArrayList<String>();
        if (o instanceof List) {
            for (Object x : (List<Object>) o) if (x != null) out.add(String.valueOf(x));
        }
        return out;
    }

    /** 媒体接口只允许白名单扩展名，避免任意本地文件被当媒体读走。 */
    static File mediaFile(String path) {
        if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
        File f = new File(path.trim());
        if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
        if (!MediaTypes.isMedia(f.getName()))
            throw new IllegalArgumentException("不支持的媒体格式: " + f.getName());
        return f;
    }

    /**
     * v3.9.0 wxr：媒体文件流式响应。
     * 关键点：整文件绝不进 byte[]，按 Range 定位后 64KB 缓冲拷贝；
     * 浏览器拖动视频进度条走 206，首屏走 200，内存占用与文件大小无关。
     */
    static final class MediaStream implements LocalApiServer.Raw {
        final File file;
        final String mime;

        MediaStream(File file, String mime) {
            this.file = file;
            this.mime = mime;
        }

        public void send(com.sun.net.httpserver.HttpExchange ex) throws IOException {
            long size = file.length();
            long start = 0L;
            long end = size - 1L;
            int status = 200;
            String range = ex.getRequestHeaders().getFirst("Range");
            if (range != null && !range.trim().isEmpty()) {
                long[] r = parseRange(range, size);
                if (r != null) {
                    if (r[0] < 0) {
                        ex.getResponseHeaders().set("Accept-Ranges", "bytes");
                        ex.getResponseHeaders().set("Content-Range", "bytes */" + size);
                        ex.sendResponseHeaders(416, -1);
                        return;
                    }
                    start = r[0];
                    end = r[1];
                    status = 206;
                }
            }
            long length = size <= 0L ? 0L : (end - start + 1L);
            ex.getResponseHeaders().set("Content-Type", mime);
            ex.getResponseHeaders().set("Accept-Ranges", "bytes");
            ex.getResponseHeaders().set("Cache-Control", "private, max-age=3600");
            ex.getResponseHeaders().set("Content-Disposition",
                    "inline; filename*=UTF-8''" + percentEncode(file.getName()));
            if (status == 206)
                ex.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + end + "/" + size);
            if (length <= 0L) {
                ex.sendResponseHeaders(status, -1);
                return;
            }
            ex.sendResponseHeaders(status, length);
            java.io.InputStream in = new java.io.FileInputStream(file);
            try {
                skipFully(in, start);
                java.io.OutputStream out = ex.getResponseBody();
                try {
                    byte[] buf = new byte[65536];
                    long left = length;
                    while (left > 0) {
                        int want = (int) Math.min(left, buf.length);
                        int n = in.read(buf, 0, want);
                        if (n <= 0) break;
                        out.write(buf, 0, n);
                        left -= n;
                    }
                    out.flush();
                } finally {
                    try { out.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
                }
            } finally {
                try { in.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
                try { ex.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
            }
        }

        /** null = Range 头无法识别（按 200 全量返回）；{-1,-1} = 范围非法（416）。 */
        static long[] parseRange(String header, long size) {
            if (!header.regionMatches(true, 0, "bytes=", 0, 6)) return null;
            try {
                String spec = header.substring(6).trim();
                int comma = spec.indexOf(',');
                if (comma >= 0) spec = spec.substring(0, comma); // 多段 Range 只取第一段
                int dash = spec.indexOf('-');
                if (dash < 0) return new long[]{-1L, -1L};
                if (size <= 0L) return new long[]{-1L, -1L};
                long start, end;
                if (dash == 0) {
                    long suffix = Long.parseLong(spec.substring(1).trim());
                    if (suffix <= 0L) return new long[]{-1L, -1L};
                    start = Math.max(0L, size - suffix);
                    end = size - 1L;
                } else {
                    start = Long.parseLong(spec.substring(0, dash).trim());
                    String right = spec.substring(dash + 1).trim();
                    end = right.isEmpty() ? size - 1L : Long.parseLong(right);
                    if (end >= size) end = size - 1L;
                }
                if (start < 0L || start > end || start >= size) return new long[]{-1L, -1L};
                return new long[]{start, end};
            } catch (Exception e) {
                return new long[]{-1L, -1L};
            }
        }

        static void skipFully(java.io.InputStream in, long n) throws IOException {
            while (n > 0L) {
                long k = in.skip(n);
                if (k <= 0L) {
                    if (in.read() < 0) return;
                    n--;
                } else {
                    n -= k;
                }
            }
        }

        static String percentEncode(String s) {
            byte[] bytes;
            try {
                bytes = s.getBytes("UTF-8");
            } catch (Exception e) {
                bytes = s.getBytes();
            }
            StringBuilder b = new StringBuilder(bytes.length * 3);
            for (byte bb : bytes) {
                int c = bb & 0xFF;
                if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                        || c == '-' || c == '_' || c == '.' || c == '~') {
                    b.append((char) c);
                } else {
                    b.append('%');
                    b.append(Character.toUpperCase(Character.forDigit((c >> 4) & 0xF, 16)));
                    b.append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
                }
            }
            return b.toString();
        }
    }
}

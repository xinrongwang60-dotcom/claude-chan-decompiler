/**
 * ArchiveBrowser —— 压缩包逐级浏览（v3.10.0）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 *
 * 设计：
 *  - ZIP 家族（zip/jar/war/ear/apk/aar/vsix）直接用 ZipFile；
 *  - TAR / TAR.GZ / TGZ / GZ 先一次性归一化为缓存 zip，之后统一走 ZipFile；
 *  - 7z / rar 无本地库，明确拒绝并给出可读提示，不假装成功；
 *  - 所有路径做穿越清洗，条目数 / 单条目 / 总解压量三重上限，防压缩包炸弹；
 *  - 嵌套压缩包用 chain（条目名列表）逐级进入，最多 MAX_DEPTH 层。
 */
package cn.wxr.decompiler.core;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class ArchiveBrowser {
    public static final int MAX_ENTRIES = 20000;
    public static final long MAX_ENTRY = 64L * 1024 * 1024;
    public static final long MAX_TOTAL = 512L * 1024 * 1024;
    public static final int MAX_DEPTH = 5;

    private ArchiveBrowser() {
    }

    /** 能被本类处理的压缩包（不含 docx/xlsx 这类 OOXML 容器）。 */
    public static boolean isArchive(File f) {
        if (f == null || !f.isFile()) return false;
        return familyOfName(f.getName()) != Family.NONE;
    }

    public static String unsupportedReason(String name) {
        String e = ext(name);
        if (e.equals("7z") || e.equals("rar"))
            return "." + e + " 需要对应的解压组件，当前版本未内置；请用压缩软件先转为 .zip";
        return "不支持的压缩包格式: ." + e;
    }

    /** 列出一级目录内容；chain 是进入当前压缩包前依次打开的嵌套包条目。 */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> list(File archive, List<String> chain) throws IOException {
        File cur = resolve(archive, chain);
        ZipFile zf = new ZipFile(cur);
        try {
            List<Map<String, Object>> entries = new ArrayList<Map<String, Object>>();
            Enumeration<? extends ZipEntry> en = zf.entries();
            long total = 0;
            int count = 0;
            boolean truncated = false;
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String path = clean(e.getName());
                if (path.isEmpty()) continue;
                if (++count > MAX_ENTRIES || total > MAX_TOTAL) { truncated = true; break; }
                total += Math.max(0L, e.getSize());
                boolean dir = e.isDirectory();
                String name = dir ? trimSlash(path).substring(Math.max(0, trimSlash(path).lastIndexOf('/') + 1))
                        : baseName(path);
                Map<String, Object> m = map(
                        "path", path,
                        "name", name,
                        "dir", dir,
                        "size", dir ? 0L : Math.max(0L, e.getSize()),
                        "kind", dir ? "dir" : kindOf(path));
                entries.add(m);
            }
            Collections.sort(entries, new Comparator<Map<String, Object>>() {
                public int compare(Map<String, Object> a, Map<String, Object> b) {
                    boolean ad = Boolean.TRUE.equals(a.get("dir"));
                    boolean bd = Boolean.TRUE.equals(b.get("dir"));
                    if (ad != bd) return ad ? -1 : 1;
                    return String.valueOf(a.get("path")).compareToIgnoreCase(String.valueOf(b.get("path")));
                }
            });
            Map<String, Object> r = map("ok", true, "name", archive.getName(),
                    "current", cur.getName(), "entries", entries,
                    "total", entries.size(), "truncated", truncated);
            r.put("chain", chain == null ? new ArrayList<String>() : chain);
            return r;
        } finally {
            zf.close();
        }
    }

    /** 读取压缩包内文本文件（有界）。 */
    public static Map<String, Object> readText(File archive, List<String> chain, String entry) throws IOException {
        File cur = resolve(archive, chain);
        ZipFile zf = new ZipFile(cur);
        ZipEntry e = find(zf, entry);
        if (e == null) throw new IOException("压缩包内找不到条目: " + entry);
        if (e.getSize() > MAX_ENTRY) throw new IOException("条目过大，拒绝读取（>" + (MAX_ENTRY / 1048576) + "MB）");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        InputStream in = zf.getInputStream(e);
        try {
            byte[] buf = new byte[65536];
            int n;
            long got = 0;
            while ((n = in.read(buf)) > 0) {
                got += n;
                if (got > MAX_ENTRY) throw new IOException("条目过大，已截断");
                bos.write(buf, 0, n);
            }
        } finally {
            in.close();
            zf.close();
        }
        byte[] bytes = bos.toByteArray();
        String enc = TextLoader.detectEncoding(bytes);
        String text = TextLoader.decode(bytes, enc);
        return map("ok", true, "text", text, "encoding", enc,
                "size", bytes.length, "name", baseName(entry));
    }

    /** 把条目抽取到缓存目录，供 Office 分析 / 媒体流式响应使用。 */
    public static File extract(File archive, List<String> chain, String entry) throws IOException {
        File cur = resolve(archive, chain);
        ZipFile zf = new ZipFile(cur);
        ZipEntry e = find(zf, entry);
        if (e == null) throw new IOException("压缩包内找不到条目: " + entry);
        if (e.getSize() > MAX_ENTRY) throw new IOException("条目过大，拒绝解压（>" + (MAX_ENTRY / 1048576) + "MB）");
        String name = baseName(entry);
        if (name.isEmpty()) name = "entry.bin";
        String key = fingerprint(archive.getAbsolutePath() + "|" + (chain == null ? "" : chain.toString())
                + "|" + entry + "|" + e.getSize());
        File dir = dir(key);
        File out = new File(dir, name);
        if (out.isFile() && out.length() == e.getSize()) return out;
        InputStream in = zf.getInputStream(e);
        OutputStream os = new FileOutputStream(out);
        try {
            byte[] buf = new byte[65536];
            int n;
            long got = 0;
            while ((n = in.read(buf)) > 0) {
                got += n;
                if (got > MAX_ENTRY) throw new IOException("条目过大，已中止解压");
                os.write(buf, 0, n);
            }
        } finally {
            os.close();
            in.close();
            zf.close();
        }
        return out;
    }

    /** v3.10.1：从 OOXML 容器取内嵌图片 / 图表部件，不校验压缩包扩展名。 */
    public static File extractPart(File container, String entry) throws IOException {
        if (container == null || !container.isFile()) throw new IOException("文件不存在: " + container);
        String want = clean(entry);
        if (want.isEmpty()) throw new IOException("缺少部件名");
        ZipFile zf = new ZipFile(container);
        ZipEntry e = null;
        try {
            e = zf.getEntry(want);
            if (e == null) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry cur = en.nextElement();
                    if (clean(cur.getName()).equals(want)) { e = cur; break; }
                }
            }
            if (e == null) throw new IOException("部件不存在: " + entry);
            if (e.getSize() > MAX_ENTRY) throw new IOException("部件过大，拒绝读取");
        } finally {
            zf.close();
        }
        String key = fingerprint(container.getAbsolutePath() + "|" + container.lastModified()
                + "|" + container.length() + "|part|" + want);
        File dir = dir(key);
        File out = new File(dir, baseName(want));
        if (out.isFile() && out.length() == e.getSize()) return out;
        ZipFile in = new ZipFile(container);
        OutputStream os = new FileOutputStream(out);
        InputStream is = in.getInputStream(e);
        try {
            byte[] buf = new byte[65536];
            int n;
            long got = 0;
            while ((n = is.read(buf)) > 0) {
                got += n;
                if (got > MAX_ENTRY) throw new IOException("部件过大，已中止");
                os.write(buf, 0, n);
            }
        } finally {
            os.close();
            is.close();
            in.close();
        }
        return out;
    }

    /** 依次打开 chain 中的嵌套压缩包，返回最内层的实际可 ZipFile 读取的文件。 */
    public static File resolve(File archive, List<String> chain) throws IOException {
        if (chain == null || chain.isEmpty()) return normalized(archive);
        if (chain.size() > MAX_DEPTH) throw new IOException("嵌套压缩包超过 " + MAX_DEPTH + " 层");
        File cur = normalized(archive);
        for (String e : chain) {
            File next = extract(cur, new ArrayList<String>(), e);
            if (familyOfName(next.getName()) == Family.NONE)
                throw new IOException("嵌套条目不是压缩包: " + e);
            cur = normalized(next);
        }
        return cur;
    }

    public static String kindOf(String path) {
        String e = ext(path);
        if (MediaTypes.isMedia(path)) {
            String k = MediaTypes.kindOf(path);
            return k == null ? "binary" : k;
        }
        if (OfficeText.isOfficeExt(path)) return "office";
        if (family(e) != Family.NONE) return "archive";
        if (TextFile.isTextExt(path)) return "text";
        return "binary";
    }

    // ---------------- 归一化 ----------------

    private enum Family { ZIP, TAR, TGZ, GZ, NONE }

    /** 完整文件名判定：.tar.gz 必须优先于 .gz 单文件处理。 */
    private static Family familyOfName(String name) {
        if (name != null && name.toLowerCase(Locale.ROOT).endsWith(".tar.gz")) return Family.TGZ;
        return family(ext(name));
    }

    private static Family family(String e) {
        if (e.equals("zip") || e.equals("jar") || e.equals("war") || e.equals("ear")
                || e.equals("apk") || e.equals("aar") || e.equals("vsix") || e.equals("jmod")) return Family.ZIP;
        if (e.equals("tar")) return Family.TAR;
        if (e.equals("tgz")) return Family.TGZ;
        if (e.equals("gz")) return Family.GZ;
        return Family.NONE;
    }

    /** 返回可直接 ZipFile 读取的文件；tar / tar.gz / gz 转成缓存 zip。 */
    private static File normalized(File f) throws IOException {
        Family fam = familyOfName(f.getName());
        if (fam == Family.ZIP) return f;
        if (fam == Family.NONE) throw new IOException(unsupportedReason(f.getName()));
        String key = fingerprint(f.getAbsolutePath() + "|" + f.lastModified() + "|" + f.length());
        File dir = dir(key);
        File out = new File(dir, "archive.zip");
        if (out.isFile() && out.length() > 0) return out;
        InputStream raw = new FileInputStream(f);
        InputStream in = (fam == Family.TGZ || fam == Family.GZ)
                ? new GZIPInputStream(new BufferedInputStream(raw)) : raw;
        ZipOutputStream zout = new ZipOutputStream(new FileOutputStream(out));
        try {
            if (fam == Family.GZ) put(zout, stripGz(f.getName()), in, MAX_ENTRY);
            else tarToZip(in, zout);
        } finally {
            zout.close();
            in.close();
        }
        return out;
    }

    private static void tarToZip(InputStream in, ZipOutputStream zout) throws IOException {
        int count = 0;
        long total = 0;
        byte[] header = new byte[512];
        while (readFully(in, header)) {
            boolean allZero = true;
            for (byte b : header) { if (b != 0) { allZero = false; break; } }
            if (allZero) break;
            String name = field(header, 0, 100);
            String prefix = field(header, 345, 155);
            if (!prefix.isEmpty()) name = prefix + "/" + name;
            long size = octal(field(header, 124, 12));
            char type = header[156] == 0 ? '0' : (char) header[156];
            name = clean(name);
            if (name.isEmpty()) { skip(in, size); continue; }
            if (type == '5' || name.endsWith("/")) {
                putEntry(zout, ensureSlash(name), new byte[0]);
                count++;
                continue;
            }
            if (type != '0' && type != '7') { skip(in, size); continue; }
            if (++count > MAX_ENTRIES || size > MAX_ENTRY || (total += size) > MAX_TOTAL)
                throw new IOException("tar 条目超限，已中止归一化");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            long left = size;
            while (left > 0) {
                int want = (int) Math.min(left, buf.length);
                int n = in.read(buf, 0, want);
                if (n <= 0) throw new IOException("tar 内容意外结束: " + name);
                bos.write(buf, 0, n);
                left -= n;
            }
            skip(in, (512 - (size % 512)) % 512);
            putEntry(zout, name, bos.toByteArray());
        }
    }

    private static void put(ZipOutputStream zout, String name, InputStream in, long max) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        long got = 0;
        while ((n = in.read(buf)) > 0) {
            got += n;
            if (got > max) throw new IOException("gzip 解压内容过大");
            bos.write(buf, 0, n);
        }
        putEntry(zout, name, bos.toByteArray());
    }

    private static void putEntry(ZipOutputStream zout, String name, byte[] data) throws IOException {
        zout.putNextEntry(new ZipEntry(name));
        zout.write(data);
        zout.closeEntry();
    }

    private static boolean readFully(InputStream in, byte[] b) throws IOException {
        int off = 0;
        while (off < b.length) {
            int n = in.read(b, off, b.length - off);
            if (n <= 0) return false;
            off += n;
        }
        return true;
    }

    private static void skip(InputStream in, long n) throws IOException {
        byte[] buf = new byte[8192];
        while (n > 0) {
            int want = (int) Math.min(n, buf.length);
            int got = in.read(buf, 0, want);
            if (got <= 0) return;
            n -= got;
        }
    }

    private static String field(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = off; i < off + len && i < b.length; i++) {
            if (b[i] == 0) break;
            sb.append((char) (b[i] & 0xFF));
        }
        return sb.toString().trim();
    }

    private static long octal(String s) {
        long n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '7') continue;
            n = n * 8 + (c - '0');
        }
        return n;
    }

    // ---------------- 工具 ----------------

    private static ZipEntry find(ZipFile zf, String entry) throws IOException {
        if (entry == null || entry.trim().isEmpty()) throw new IOException("缺少条目名");
        String want = clean(entry);
        ZipEntry e = zf.getEntry(want);
        if (e != null) return e;
        Enumeration<? extends ZipEntry> en = zf.entries();
        while (en.hasMoreElements()) {
            ZipEntry cur = en.nextElement();
            if (clean(cur.getName()).equals(want)) return cur;
        }
        return null;
    }

    private static String clean(String p) {
        String s = String.valueOf(p == null ? "" : p).replace('\\', '/');
        while (s.startsWith("/")) s = s.substring(1);
        String[] parts = s.split("/");
        List<String> out = new ArrayList<String>();
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) { if (!out.isEmpty()) out.remove(out.size() - 1); continue; }
            out.add(part);
        }
        StringBuilder sb = new StringBuilder();
        for (String part : out) { if (sb.length() > 0) sb.append('/'); sb.append(part); }
        return sb.toString();
    }

    private static String ensureSlash(String s) {
        return s.endsWith("/") ? s : s + "/";
    }

    private static String trimSlash(String s) {
        String t = s;
        while (t.endsWith("/") && t.length() > 0) t = t.substring(0, t.length() - 1);
        return t;
    }

    private static String baseName(String p) {
        String s = trimSlash(clean(p));
        int i = s.lastIndexOf('/');
        return i >= 0 ? s.substring(i + 1) : s;
    }

    private static String stripGz(String name) {
        String n = name.toLowerCase(Locale.ROOT).endsWith(".gz")
                ? name.substring(0, name.length() - 3) : name;
        return baseName(n);
    }

    private static String ext(String name) {
        String n = String.valueOf(name == null ? "" : name).toLowerCase(Locale.ROOT);
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1);
    }

    private static File dir(String key) {
        File d = new File(new File(Config.get().workRoot, "archive-cache"), key);
        if (!d.isDirectory() && !d.mkdirs()) throw new IllegalStateException("无法创建压缩包缓存目录: " + d);
        return d;
    }

    private static String fingerprint(String s) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256")
                    .digest(s.getBytes(java.nio.charset.Charset.forName("UTF-8")));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 16; i++) sb.append(String.format("%02x", bytes[i] & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }
}

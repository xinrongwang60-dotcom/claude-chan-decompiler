/**
 * ArchiveOpener —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * 解包 class/jar/war/ear/zip/apk/dex/gz/tar 等到工作目录；
 * zip 系归档多线程并行解包（各自持有独立 ZipFile），带 zip 炸弹、路径穿越防护、进度回调与取消。
 */
public final class ArchiveOpener {
    private static final List<String> WARN = new ArrayList<String>();
    private static final long MAX_TOTAL = 4L * 1024 * 1024 * 1024;
    private static final int MAX_ENTRIES = 200000;
    private static final int WORKERS = Math.min(8, Math.max(2,
            Runtime.getRuntime().availableProcessors()));

    private ArchiveOpener() {
    }

    public static List<String> takeWarnings() {
        List<String> r = new ArrayList<String>(WARN);
        WARN.clear();
        return r;
    }

    /** 任意文件都可打开：class 按包结构放置，归档解包，其余原样拷贝（文本/二进制由界面分类显示） */
    public static boolean isSupported(File f) {
        return f != null && f.exists();
    }

    /** 兼容旧调用 */
    public static void open(File input, File unpackedDir) throws IOException {
        open(input, unpackedDir, null, null);
    }

    /** 进度：note/done/total，返回 false 中止；cancel 置 true 同样中止 */
    public static void open(File input, File unpackedDir, Project.Progress prog,
                            AtomicBoolean cancel) throws IOException {
        WARN.clear();
        checkCancel(cancel, prog);
        if (!unpackedDir.isDirectory() && !unpackedDir.mkdirs())
            throw new IOException("无法创建工作目录: " + unpackedDir);
        String n = input.getName().toLowerCase();
        FormatDetect.Info info = FormatDetect.detect(input);
        if (!info.supported)
            throw new IOException("暂不支持该格式：" + info.label + "（请先转换为 zip/jar 后再打开）");
        // v3.18.0 修复顺序：以前 archive 分支排在最前，而 APK 同时满足 archive=true，
        // 于是 APK 只解出了资源、dex 从来没转过 class —— "支持 APK" 一直是残缺的。
        // 现在的顺序是「dex 家族 → gzip/tar → zip 家族 → class → 原样拷贝」。
        if (info.dexLike) {
            openDexLike(input, n, unpackedDir, prog, cancel);
            return;
        }
        if (info.kind == FormatDetect.Kind.GZIP || n.endsWith(".gz") || n.endsWith(".tgz")) {
            openGzip(input, n, unpackedDir, prog, cancel);
            return;
        }
        if (info.kind == FormatDetect.Kind.TAR || n.endsWith(".tar")) {
            untar(input, unpackedDir, prog, cancel);
            return;
        }
        if (info.archive || info.kind == FormatDetect.Kind.ARCHIVE_ZIP) {
            extract(input, unpackedDir, new Total(), prog, cancel);
            return;
        }
        if (n.endsWith(".class") || info.kind == FormatDetect.Kind.CLASS) {
            ClassInfo ci = ClassInfo.parse(input);
            if (ci != null) {
                IoUtil.copyFile(input, new File(unpackedDir, ci.internalName + ".class"));
                return;
            }
            // 解析失败（加密/畸形）：原样放入顶层供十六进制查看
        }
        if (prog != null) prog.on("复制文件 " + input.getName(), 1, 1);
        IoUtil.copyFile(input, new File(unpackedDir, input.getName()));
    }

    private static void checkCancel(AtomicBoolean cancel, Project.Progress prog) throws IOException {
        if (cancel != null && cancel.get()) throw new IOException("已取消");
        if (prog != null && !prog.on("", 0, 0)) throw new IOException("已取消");
    }

    private static void openDexLike(File input, String lower, File unpackedDir,
                                    Project.Progress prog, AtomicBoolean cancel) throws IOException {
        File tmpJar = File.createTempFile("dcn-dex-", ".jar", unpackedDir.getParentFile());
        try {
            if (lower.endsWith(".apk") || lower.endsWith(".aab")) {
                // APK / AAB：先按 zip 解出资源与原始 dex，供树浏览；再把 dex 转成 class 合并进来
                if (prog != null) prog.on("解包 APK 资源…", 0, 1);
                try {
                    extract(input, unpackedDir, new Total(), prog, cancel);
                } catch (IOException e) {
                    WARN.add("APK 资源解包失败: " + firstLine(e.getMessage()));
                }
                if (prog != null) prog.on("dex 转 jar（dex2jar）…", 0, 1);
                try {
                    DexTool.dexToJar(input, tmpJar);
                    extract(tmpJar, unpackedDir, new Total(), prog, cancel);
                } catch (IOException e) {
                    WARN.add("APK 内 dex 转换失败（类无法反编译，仍可浏览资源）: " + firstLine(e.getMessage()));
                }
            } else {
                // 单个 .dex：必须转换成功，否则没有可看的内容
                if (prog != null) prog.on("dex 转 jar（dex2jar）…", 0, 1);
                DexTool.dexToJar(input, tmpJar);
                extract(tmpJar, unpackedDir, new Total(), prog, cancel);
            }
        } finally {
            tmpJar.delete();
        }
    }

    /** gzip：解出内容后按内容继续处理（tar → 解包；zip → 解包；其他 → 落盘） */
    private static void openGzip(File input, String lower, File unpackedDir,
                                 Project.Progress prog, AtomicBoolean cancel) throws IOException {
        String inner = lower.endsWith(".tgz") ? innerName(input.getName(), ".tgz") + ".tar"
                : innerName(input.getName(), ".gz");
        File tmp = File.createTempFile("dcn-gz-", ".bin", unpackedDir.getParentFile());
        try {
            if (prog != null) prog.on("GZIP 解压 " + input.getName() + "…", 0, 1);
            InputStream in = new GZIPInputStream(new FileInputStream(input), 65536);
            try {
                IoUtil.copyStream(in, tmp);
            } finally {
                in.close();
            }
            FormatDetect.Info ii = FormatDetect.detect(tmp);
            if (ii.kind == FormatDetect.Kind.TAR || inner.toLowerCase().endsWith(".tar")) {
                untar(tmp, unpackedDir, prog, cancel);
            } else if (ii.archive || FormatDetect.isArchiveExt(inner.toLowerCase())) {
                extract(tmp, unpackedDir, new Total(), prog, cancel);
            } else {
                IoUtil.copyFile(tmp, new File(unpackedDir, inner));
            }
        } finally {
            tmp.delete();
        }
    }

    private static String innerName(String name, String suffix) {
        return name.endsWith(suffix) ? name.substring(0, name.length() - suffix.length()) : name;
    }

    // ---------- TAR 解包（512 字节块，支持 GNU 长名与目录，跳过 pax/链接） ----------

    private static void untar(File tar, File outDir, Project.Progress prog,
                              AtomicBoolean cancel) throws IOException {
        checkCancel(cancel, prog);
        InputStream in = new FileInputStream(tar);
        try {
            byte[] hdr = new byte[512];
            String pendingLongName = null;
            long done = 0;
            while (true) {
                if (!readFull(in, hdr)) break;
                done++;
                if (isZeroBlock(hdr)) continue;
                long size = octal(hdr, 124, 12);
                String name = cstr(hdr, 0, 100);
                String prefix = cstr(hdr, 345, 155);
                if (prefix.length() > 0) name = prefix + "/" + name;
                int type = hdr[156] & 0xFF;
                if (type == 'L') { // GNU 超长文件名
                    byte[] b = new byte[(int) size];
                    readFull(in, b);
                    pendingLongName = cstr(b, 0, b.length);
                    continue;
                }
                if (type == 'x' || type == 'g' || type == 'K') { // pax 头等，跳过内容
                    skip(in, size);
                    continue;
                }
                if (pendingLongName != null) {
                    name = pendingLongName;
                    pendingLongName = null;
                }
                if (name == null || name.isEmpty()) {
                    skip(in, size);
                    continue;
                }
                String safe = safeName(name.replace('\\', '/'));
                if (safe == null) {
                    WARN.add("跳过非法路径条目: " + name);
                    skip(in, size);
                    continue;
                }
                if (type == '5') { // 目录
                    new File(outDir, safe).mkdirs();
                    continue;
                }
                if (type != '0' && type != 0 && type != '7') { // 链接等特殊类型跳过
                    skip(in, size);
                    WARN.add("跳过特殊 tar 条目: " + name);
                    continue;
                }
                File dst = new File(outDir, safe);
                File parent = dst.getParentFile();
                if (parent != null) parent.mkdirs();
                OutputStream out = new FileOutputStream(dst);
                try {
                    byte[] buf = new byte[65536];
                    long left = size;
                    while (left > 0) {
                        int want = (int) Math.min(buf.length, left);
                        int n = in.read(buf, 0, want);
                        if (n < 0) break;
                        out.write(buf, 0, n);
                        left -= n;
                    }
                } finally {
                    out.close();
                }
                skip(in, (512 - (size % 512)) % 512);
                if (cancel != null && cancel.get()) throw new IOException("已取消");
                if (prog != null && done % 64 == 0 && !prog.on("解包 TAR: " + safe, (int) Math.min(done, Integer.MAX_VALUE), -1))
                    throw new IOException("已取消");
            }
        } finally {
            in.close();
        }
        if (prog != null) prog.on("TAR 解包完成", 1, 1);
    }

    private static boolean readFull(InputStream in, byte[] b) throws IOException {
        int off = 0;
        while (off < b.length) {
            int n = in.read(b, off, b.length - off);
            if (n < 0) return off == b.length; // 整块读完才算成功，残块视为文件尾
            off += n;
        }
        return true;
    }

    private static void skip(InputStream in, long n) throws IOException {
        long left = n;
        while (left > 0) {
            long s = in.skip(left);
            if (s <= 0) {
                if (in.read() < 0) return;
                s = 1;
            }
            left -= s;
        }
    }

    private static boolean isZeroBlock(byte[] b) {
        for (int i = 0; i < 512; i++) if (b[i] != 0) return false;
        return true;
    }

    private static long octal(byte[] b, int off, int len) {
        long v = 0;
        for (int i = off; i < off + len; i++) {
            char c = (char) (b[i] & 0xFF);
            if (c == 0 || c == ' ') break;
            if (c < '0' || c > '7') return 0;
            v = v * 8 + (c - '0');
        }
        return v;
    }

    private static String cstr(byte[] b, int off, int max) {
        int end = Math.min(off + max, b.length);
        int i = off;
        while (i < end && b[i] != 0) i++;
        return new String(b, off, i - off, java.nio.charset.StandardCharsets.UTF_8);
    }

    // ---------- ZIP 系并行解包 ----------

    private static String firstLine(String s) {
        if (s == null) return "";
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }

    private static final class Total {
        long bytes;
        int entries;
    }

    private static final class Task {
        final String safe;
        final int idx; // 条目在 ZipFile.entries() 枚举中的原始下标

        Task(String safe, int idx) {
            this.safe = safe;
            this.idx = idx;
        }
    }

    /**
     * 并行解包：先扫一遍条目做安全校验/去重/预算，再 N 线程各自持有独立 ZipFile 写文件。
     * 嵌套 jar/war（如 Spring Boot 的 BOOT-INF/lib）不再递归解包，原样保留单文件。
     */
    private static void extract(File archive, File outDir, Total t, Project.Progress prog,
                                AtomicBoolean cancel) throws IOException {
        List<Task> tasks;
        try {
            ZipFile zip = new ZipFile(archive);
            try {
                // 条目名用自解析结果（兼容 GBK 文件名），失败回退 ZipFile 自带
                List<String> names = ZipNames.parse(archive);
                int idx = 0;
                LinkedHashSet<String> seen = new LinkedHashSet<String>();
                tasks = new ArrayList<Task>();
                Enumeration<? extends ZipEntry> en = zip.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    String name;
                    if (names != null && idx < names.size()) name = names.get(idx);
                    else name = e.getName();
                    int myIdx = idx;
                    idx++;
                    if (name == null || name.isEmpty() || name.endsWith("/")) continue;
                    String safe = safeName(name);
                    if (safe == null) {
                        WARN.add("跳过非法路径条目: " + name);
                        continue;
                    }
                    if (!seen.add(safe)) continue; // 重复条目只解一次
                    if (++t.entries > MAX_ENTRIES)
                        throw new IOException("条目数超过上限 " + MAX_ENTRIES + "（疑似压缩炸弹）");
                    long size = e.getSize();
                    if (size > 0) {
                        if (size > 512L * 1024 * 1024) throw new IOException("单条目解压后过大: " + name);
                        t.bytes += size;
                        if (t.bytes > MAX_TOTAL) throw new IOException("解压总量超过 4GB（疑似压缩炸弹）");
                    }
                    tasks.add(new Task(safe, myIdx));
                }
            } finally {
                zip.close();
            }
        } catch (ZipException ze) {
            throw new IOException("压缩文件损坏或不支持: " + archive.getName() + " — " + ze.getMessage());
        }
        final int total = tasks.size();
        if (total == 0) return;
        final AtomicInteger next = new AtomicInteger();
        final AtomicInteger done = new AtomicInteger();
        final AtomicInteger active = new AtomicInteger();
        final java.util.concurrent.atomic.AtomicReference<IOException> fatal =
                new java.util.concurrent.atomic.AtomicReference<IOException>();
        Thread[] threads = new Thread[Math.min(WORKERS, total)];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread("dcn-unpack-" + i) {
                public void run() {
                    ZipFile zip = null;
                    try {
                        zip = new ZipFile(archive);
                        // 每线程一次性枚举条目成数组（GBK 名称以 ZipFile 自身为准），按下标取
                        ArrayList<ZipEntry> list = new ArrayList<ZipEntry>((int) Math.min(total * 2L, 300000L));
                        Enumeration<? extends ZipEntry> en = zip.entries();
                        while (en.hasMoreElements()) list.add(en.nextElement());
                        while (true) {
                            if (fatal.get() != null) return;
                            int my = next.getAndIncrement();
                            if (my >= total || my < 0) return;
                            Task tk = tasks.get(my);
                            ZipEntry e = list.get(tk.idx);
                            String safe = tk.safe;
                            File dst = new File(outDir, safe);
                            File parent = dst.getParentFile();
                            if (parent != null) parent.mkdirs();
                            InputStream in = zip.getInputStream(e);
                            try {
                                IoUtil.copyStream(in, dst);
                            } finally {
                                in.close();
                            }
                            int d = done.incrementAndGet();
                            if (prog != null && d % 50 == 0) {
                                active.set(d);
                                if (!prog.on("解包中: " + safe, d, total)) {
                                    fatal.compareAndSet(null, new IOException("已取消"));
                                    return;
                                }
                            }
                        }
                    } catch (IOException ex) {
                        fatal.compareAndSet(null, ex);
                    } finally {
                        if (zip != null) try {
                            zip.close();
                        } catch (IOException ignored) {
                        }
                    }
                }
            };
            threads[i].start();
        }
        for (Thread th : threads) {
            try {
                th.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("解包被中断");
            }
        }
        if (fatal.get() != null) throw fatal.get();
        if (cancel != null && cancel.get()) throw new IOException("已取消");
        if (prog != null) prog.on("解包完成: " + total + " 个条目", total, total);
        checkCancel(cancel, prog);
    }

    /** 过滤 ../、绝对路径、反斜杠等危险条目名 */
    static String safeName(String name) {
        if (name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0) return null;
        String[] seg = name.split("/");
        StringBuilder b = new StringBuilder();
        for (String s : seg) {
            if (s.isEmpty() || s.equals(".")) continue;
            if (s.equals("..")) return null;
            if (b.length() > 0) b.append('/');
            b.append(s);
        }
        return b.length() == 0 ? null : b.toString();
    }
}

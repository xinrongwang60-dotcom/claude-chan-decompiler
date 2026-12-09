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
import java.util.zip.ZipInputStream;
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
        if (e.equals("7z"))
            return ".7z 使用 LZMA 容器，Java 标准库无解压能力；请先用 7-Zip 转成 .zip，或直接用 7-Zip 打开";
        if (e.equals("rar"))
            return ".rar 是专利格式，无开源零依赖实现；请先用 WinRAR/7-Zip 转成 .zip";
        if (e.equals("bz2") || e.equals("tbz") || e.equals("tbz2"))
            return ".bz2 需要 bzip2 解压组件，当前版本未内置；请先解压成 .tar 或 .zip";
        if (e.equals("xz") || e.equals("txz"))
            return ".xz 需要 LZMA 解压组件，当前版本未内置；请先解压成 .tar 或 .zip";
        if (e.equals("zst"))
            return ".zst 需要 zstd 解压组件，当前版本未内置；请先解压成 .tar 或 .zip";
        if (e.equals("cab") || e.equals("iso"))
            return "." + e + " 是安装介质格式，不是源码包；如需浏览请先挂载或用压缩软件解出";
        return "不支持的压缩包格式: ." + e;
    }

    /** v3.18.0：本机能否直接解开该文件（含魔数兜底），供前端在打开前给出准确提示。 */
    public static boolean canOpen(File f) {
        if (f == null || !f.isFile()) return false;
        if (familyOfName(f.getName()) != Family.NONE) return true;
        // 扩展名不认识但文件头是 zip / gzip / tar 的，也认（冷门扩展名兜底）
        return FormatDetect.isZipMagic(f) || FormatDetect.isGzipMagic(f) || FormatDetect.isTarMagic(f);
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
        // v3.18.0 修复句柄泄漏：以前 find() 之后直接 throw，zf 永远不关，
        // 于是"读一次不存在的条目"就会把这个包锁住，后续回写直接失败。
        try {
            ZipEntry e = find(zf, entry);
            if (e == null) throw new IOException("压缩包内找不到条目: " + entry);
            if (e.getSize() > MAX_ENTRY)
                throw new IOException("条目过大，拒绝读取（>" + (MAX_ENTRY / 1048576) + "MB）");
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
            }
            byte[] bytes = bos.toByteArray();
            String enc = TextLoader.detectEncoding(bytes);
            String text = TextLoader.decode(bytes, enc);
            return map("ok", true, "text", text, "encoding", enc,
                    "size", bytes.length, "name", baseName(entry));
        } finally {
            zf.close();
        }
    }

    /**
     * v3.18.0 wxr：把文本写回压缩包内的指定条目（**原地回写**）。
     *
     * 行为约定：
     *  - 只重写目标条目，其余条目逐条原样拷贝（保留原条目名、时间戳、注释），
     *    所以 jar 里的 MANIFEST / 签名文件 / 目录结构都不会被动到；
     *  - 先写 `xxx.ccwrite.tmp`，全部成功后才替换原文件 —— 中途失败不会留下半个包；
     *  - jmod / crx 这类带私有头的容器，会先把私有头原样写回，再追加新的 zip 数据，
     *    保持"头 + zip"的原始布局；
     *  - 嵌套压缩包（chain 非空）暂不支持，直接给可执行提示，不做半吊子写入。
     *
     * 注意：**改了条目的 jar 签名会失效**（签名覆盖的是内容摘要），
     * 这是格式决定的，任何工具都绕不开；调用方需要自己决定是否提示用户。
     */
    public static Map<String, Object> writeText(File archive, List<String> chain, String entry,
                                                String text, String encoding) throws IOException {
        if (archive == null || !archive.isFile()) throw new IOException("文件不存在: " + archive);
        String want = clean(entry);
        if (want.isEmpty()) throw new IOException("缺少条目名");
        if (chain != null && !chain.isEmpty())
            throw new IOException("嵌套压缩包内的文件暂不支持直接回写；请先把内层包导出到磁盘再修改");
        if (!isWritableText(want))
            throw new IOException("该条目不是文本文件，无法用编辑器回写：" + baseName(want));

        java.nio.charset.Charset cs;
        try {
            cs = java.nio.charset.Charset.forName(
                    encoding == null || encoding.trim().isEmpty() ? "UTF-8" : encoding.trim());
        } catch (Exception e) {
            throw new IOException("未知编码: " + encoding);
        }
        byte[] data = String.valueOf(text == null ? "" : text).getBytes(cs);
        if (data.length > MAX_ENTRY)
            throw new IOException("内容过大，拒绝写入（>" + (MAX_ENTRY / 1048576) + "MB）");

        Family fam = familyOfName(archive.getName());
        if (fam == Family.NONE && FormatDetect.isZipMagic(archive)) fam = Family.ZIP;
        if (fam != Family.ZIP)
            throw new IOException("只有 zip 家族（jar/war/apk/aar/…）支持直接回写；"
                    + "tar / tar.gz 需要重新打包，请先解压再改");

        long offset = FormatDetect.zipDataOffset(archive);
        File target = archive.getAbsoluteFile();
        File parent = target.getParentFile();
        if (parent == null) throw new IOException("无法定位父目录: " + target);
        File tmp = new File(parent, target.getName() + ".ccwrite.tmp");
        if (tmp.exists() && !tmp.delete()) throw new IOException("无法清理临时文件: " + tmp);

        int total = 0;
        boolean replaced = false;
        try {
            FileOutputStream fos = new FileOutputStream(tmp);
            try {
                if (offset > 0) copyPrefix(target, fos, offset);
                ZipOutputStream zout = new ZipOutputStream(fos);
                zout.setLevel(java.util.zip.Deflater.DEFAULT_COMPRESSION);
                if (offset > 0) {
                    // jmod / crx：ZipFile 读不了带私有头的文件，只能顺序读；
                    // 注意必须先跳过私有头，否则 ZipInputStream 从文件第 0 字节开始找 local header，
                    // 会直接返回 null（看起来就像"包是空的"）。
                    FileInputStream rawIn = new FileInputStream(target);
                    try {
                        long left = offset;
                        while (left > 0) {
                            long n = rawIn.skip(left);
                            if (n <= 0) throw new IOException("文件头长度异常，无法跳过 " + offset + " 字节");
                            left -= n;
                        }
                        ZipInputStream zin = new ZipInputStream(rawIn);
                        ZipEntry e;
                        while ((e = zin.getNextEntry()) != null) {
                            String rawName = e.getName();
                            ZipEntry ne = new ZipEntry(rawName);
                            if (e.getTime() >= 0) ne.setTime(e.getTime());
                            zout.putNextEntry(ne);
                            if (clean(rawName).equals(want)) {
                                zout.write(data);
                                replaced = true;
                            } else if (!e.isDirectory()) {
                                copyStream(zin, zout);
                            }
                            zout.closeEntry();
                            total++;
                        }
                    } finally {
                        rawIn.close();
                    }
                } else {
                    ZipFile zf = new ZipFile(target);
                    try {
                        Enumeration<? extends ZipEntry> en = zf.entries();
                        while (en.hasMoreElements()) {
                            ZipEntry e = en.nextElement();
                            String rawName = e.getName();
                            ZipEntry ne = new ZipEntry(rawName);
                            if (e.getTime() >= 0) ne.setTime(e.getTime());
                            if (e.getComment() != null) ne.setComment(e.getComment());
                            zout.putNextEntry(ne);
                            if (clean(rawName).equals(want)) {
                                zout.write(data);
                                replaced = true;
                            } else if (!e.isDirectory()) {
                                InputStream in = zf.getInputStream(e);
                                try {
                                    copyStream(in, zout);
                                } finally {
                                    in.close();
                                }
                            }
                            zout.closeEntry();
                            total++;
                        }
                    } finally {
                        zf.close();
                    }
                }
                zout.finish();
                zout.flush();
            } finally {
                fos.close();
            }
            if (!replaced) throw new IOException("压缩包内找不到条目: " + want);
            replaceFile(tmp, target);
        } catch (IOException e) {
            // 失败要把半成品清掉，避免留下 xxx.ccwrite.tmp 让用户困惑
            if (tmp.isFile()) tmp.delete();
            throw e;
        }

        return map("ok", true, "entry", want, "size", data.length,
                "encoding", cs.name(), "totalEntries", total, "replaced", true);
    }

    /** v3.18.0：把压缩包内任意条目（含二进制）导出到磁盘，供「另存为」与外部工具编辑。 */
    public static File exportEntry(File archive, List<String> chain, String entry, File dest) throws IOException {
        if (dest == null) throw new IOException("缺少目标路径");
        File parent = dest.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs())
            throw new IOException("无法创建目录: " + parent);
        File src = extract(archive, chain, entry);
        File out = dest.getAbsoluteFile();
        if (src.getAbsolutePath().equalsIgnoreCase(out.getAbsolutePath())) return out;
        InputStream in = new FileInputStream(src);
        OutputStream os = new FileOutputStream(out);
        try {
            copyStream(in, os);
        } finally {
            os.close();
            in.close();
        }
        return out;
    }

    /** 明显不是文本的扩展名（其余"不认识"的扩展名一律按文本处理，由调用方决定要不要编辑）。 */
    private static final String[] BINARY_EXTS = {
            "class", "dex", "bin", "dll", "exe", "so", "dylib", "pdb", "arsc", "axml",
            "ttf", "otf", "woff", "woff2", "eot", "icns", "psd", "jks", "keystore", "p12", "pfx"};

    /**
     * v3.18.0：该条目能不能用文本编辑器回写。
     * 判定顺序刻意是「先排除」而不是「先白名单」——
     * jar 里大量资源是 `.properties`、`.MF`、`.xsd`、自定义后缀，
     * 用白名单会把它们全挡在门外，而它们恰恰是最常需要改的东西。
     */
    private static boolean isWritableText(String path) {
        String e = ext(path);
        if (e.equals("svg")) return true; // SVG 本质是 XML，虽然归在媒体家族里
        if (family(e) != Family.NONE) return false;
        if (MediaTypes.isMedia(path)) return false;
        if (OfficeText.isOfficeExt(path)) return false;
        for (String b : BINARY_EXTS) if (e.equals(b)) return false;
        return true;
    }

    private static void copyPrefix(File src, OutputStream out, long n) throws IOException {        InputStream in = new FileInputStream(src);
        try {
            byte[] buf = new byte[8192];
            long left = n;
            while (left > 0) {
                int want = (int) Math.min(left, buf.length);
                int got = in.read(buf, 0, want);
                if (got <= 0) throw new IOException("文件头长度异常，无法读取 " + n + " 字节");
                out.write(buf, 0, got);
                left -= got;
            }
        } finally {
            in.close();
        }
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    /**
     * v3.18.0：原子替换目标文件。
     *
     * Windows 上 `Files.move(REPLACE_EXISTING)` 会因为「目标被别的句柄持有」而失败，
     * 常见三种情况：用户自己用压缩软件开着这个包、杀毒软件刚扫完还没放手、
     * 以及本进程刚读完的 ZipFile 还没完全释放。前两种等 100~300ms 就恢复，
     * 第三种删掉再改名即可。三次都失败才报错，并把原因翻译成用户能懂的话。
     */
    private static void replaceFile(File tmp, File target) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                java.nio.file.Files.move(tmp.toPath(), target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                last = e;
                // 退一步：先删目标再改名（对"目标文件被本进程短暂持有"有效）
                try {
                    if (target.isFile() && target.delete()) {
                        java.nio.file.Files.move(tmp.toPath(), target.toPath());
                        return;
                    }
                } catch (IOException ignored) {
                    // 继续重试
                }
                try {
                    Thread.sleep(120L * (attempt + 1));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        throw new IOException("无法写回压缩包：" + target.getName()
                + "（文件可能正被压缩软件或杀毒软件占用，请关闭后重试）", last);
    }

    /** 把条目抽取到缓存目录，供 Office 分析 / 媒体流式响应使用。 */
    public static File extract(File archive, List<String> chain, String entry) throws IOException {
        File cur = resolve(archive, chain);
        ZipFile zf = new ZipFile(cur);
        try {
            ZipEntry e = find(zf, entry);
            if (e == null) throw new IOException("压缩包内找不到条目: " + entry);
            if (e.getSize() > MAX_ENTRY)
                throw new IOException("条目过大，拒绝解压（>" + (MAX_ENTRY / 1048576) + "MB）");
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
            }
            return out;
        } finally {
            zf.close();
        }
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
        // v3.18.0：统一读 FormatDetect.ZIP_EXTS，避免两处清单不一致。
        // （曾经 jmod 在 FormatDetect 里算归档、在这里却打不开，就是双清单的锅）
        if (!e.isEmpty() && FormatDetect.isZipFamilyExt("." + e)) return Family.ZIP;
        if (e.equals("tar")) return Family.TAR;
        if (e.equals("tgz")) return Family.TGZ;
        if (e.equals("gz")) return Family.GZ;
        return Family.NONE;
    }

    /** 返回可直接 ZipFile 读取的文件；tar / tar.gz / gz 转成缓存 zip，jmod / crx 剥掉私有头。 */
    private static File normalized(File f) throws IOException {
        Family fam = familyOfName(f.getName());
        if (fam == Family.NONE) {
            // v3.18.0：扩展名不认识但文件头是 zip 的（冷门/无扩展名包）也放行
            if (FormatDetect.isZipMagic(f)) fam = Family.ZIP;
            else if (FormatDetect.isGzipMagic(f)) fam = Family.GZ;
            else if (FormatDetect.isTarMagic(f)) fam = Family.TAR;
            else throw new IOException(unsupportedReason(f.getName()));
        }
        if (fam == Family.ZIP) {
            long off = FormatDetect.zipDataOffset(f);
            if (off <= 0) return f;
            // jmod / crx：ZipFile 要求文件从 zip 头开始，把私有头剥掉复制一份到缓存
            String key = fingerprint(f.getAbsolutePath() + "|" + f.lastModified() + "|" + f.length() + "|off" + off);
            File dir = dir(key);
            File out0 = new File(dir, "archive.zip");
            if (out0.isFile() && out0.length() > 0) return out0;
            InputStream raw = new FileInputStream(f);
            OutputStream os = new FileOutputStream(out0);
            try {
                long skipped = 0;
                while (skipped < off) {
                    long n = raw.skip(off - skipped);
                    if (n <= 0) throw new IOException("文件头长度异常，无法跳过 " + off + " 字节");
                    skipped += n;
                }
                byte[] buf = new byte[65536];
                int n;
                while ((n = raw.read(buf)) > 0) os.write(buf, 0, n);
            } finally {
                os.close();
                raw.close();
            }
            return out0;
        }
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

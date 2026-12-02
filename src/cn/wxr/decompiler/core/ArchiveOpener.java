package cn.wxr.decompiler.core;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/** 解包 class/jar/war/ear/zip 到工作目录；带 zip 炸弹与路径穿越防护 */
public final class ArchiveOpener {
    private static final List<String> WARN = new ArrayList<String>();
    private static final long MAX_TOTAL = 800L * 1024 * 1024;
    private static final int MAX_ENTRIES = 60000;
    private static final int MAX_DEPTH = 3;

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

    private static boolean isArchiveName(String lower) {
        return lower.endsWith(".jar") || lower.endsWith(".war") || lower.endsWith(".ear") || lower.endsWith(".zip");
    }

    public static void open(File input, File unpackedDir) throws IOException {
        WARN.clear();
        if (!unpackedDir.isDirectory() && !unpackedDir.mkdirs())
            throw new IOException("无法创建工作目录: " + unpackedDir);
        String n = input.getName().toLowerCase();
        if (isArchiveName(n)) {
            extract(input, unpackedDir, 1, new Total());
            return;
        }
        if (DexTool.isDexLike(n)) {
            openDexLike(input, n, unpackedDir);
            return;
        }
        if (n.endsWith(".class")) {
            ClassInfo ci = ClassInfo.parse(input);
            if (ci != null) {
                IoUtil.copyFile(input, new File(unpackedDir, ci.internalName + ".class"));
                return;
            }
            // 解析失败（加密/畸形）：原样放入顶层供十六进制查看
        }
        IoUtil.copyFile(input, new File(unpackedDir, input.getName()));
    }

    private static void openDexLike(File input, String lower, File unpackedDir) throws IOException {
        File tmpJar = File.createTempFile("dcn-dex-", ".jar", unpackedDir.getParentFile());
        try {
            if (lower.endsWith(".apk")) {
                // APK：先按 zip 解出资源与原始 dex，供树浏览；再把 dex 转成 class 合并进来
                try {
                    extract(input, unpackedDir, 1, new Total());
                } catch (IOException e) {
                    WARN.add("APK 资源解包失败: " + firstLine(e.getMessage()));
                }
                try {
                    DexTool.dexToJar(input, tmpJar);
                    extract(tmpJar, unpackedDir, 1, new Total());
                } catch (IOException e) {
                    WARN.add("APK 内 dex 转换失败（类无法反编译，仍可浏览资源）: " + firstLine(e.getMessage()));
                }
            } else {
                // 单个 .dex：必须转换成功，否则没有可看的内容
                DexTool.dexToJar(input, tmpJar);
                extract(tmpJar, unpackedDir, 1, new Total());
            }
        } finally {
            tmpJar.delete();
        }
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }

    private static final class Total {
        long bytes;
        int entries;
    }

    private static void extract(File archive, File outDir, int depth, Total t) throws IOException {
        try {
            ZipFile zip = new ZipFile(archive);
            try {
                // 条目名用自解析结果（兼容 GBK 文件名），失败回退 ZipFile 自带
                List<String> names = ZipNames.parse(archive);
                int idx = 0;
                Enumeration<? extends ZipEntry> en = zip.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    String name;
                    if (names != null && idx < names.size()) name = names.get(idx);
                    else name = e.getName();
                    idx++;
                    if (name == null || name.isEmpty() || name.endsWith("/")) continue;
                    String safe = safeName(name);
                    if (safe == null) {
                        WARN.add("跳过非法路径条目: " + name);
                        continue;
                    }
                    if (++t.entries > MAX_ENTRIES)
                        throw new IOException("条目数超过上限 " + MAX_ENTRIES + "（疑似压缩炸弹）");
                    long size = e.getSize();
                    if (size > 0) {
                        if (size > 200L * 1024 * 1024) throw new IOException("单条目解压后过大: " + name);
                        t.bytes += size;
                        if (t.bytes > MAX_TOTAL) throw new IOException("解压总量超过 800MB（疑似压缩炸弹）");
                        long c = e.getCompressedSize();
                        if (c > 0 && size > 1024 * 1024 && size / c > 100)
                            throw new IOException("压缩比异常（疑似 zip 炸弹）: " + name);
                    }
                    String lower = name.toLowerCase();
                    File dst = new File(outDir, safe);
                    boolean nested = depth < MAX_DEPTH
                            && (lower.endsWith(".jar") || lower.endsWith(".war")
                                || lower.endsWith(".ear") || lower.endsWith(".zip"));
                    File parent = dst.getParentFile();
                    if (parent != null) parent.mkdirs();
                    if (nested) {
                        // 嵌套压缩包：解为同名目录，保持树内可见
                        File tmp = new File(parent, dst.getName() + ".unpack.tmp");
                        InputStream in = zip.getInputStream(e);
                        try {
                            IoUtil.copyStream(in, tmp);
                        } finally {
                            in.close();
                        }
                        try {
                            extract(tmp, dst, depth + 1, t);
                        } catch (IOException ex) {
                            WARN.add("嵌套包解压失败（跳过）: " + safe + " — " + ex.getMessage());
                            IoUtil.deleteDir(dst);
                        }
                        tmp.delete();
                    } else {
                        InputStream in = zip.getInputStream(e);
                        try {
                            IoUtil.copyStream(in, dst);
                        } finally {
                            in.close();
                        }
                    }
                }
            } finally {
                zip.close();
            }
        } catch (ZipException ze) {
            throw new IOException("压缩文件损坏或不支持: " + archive.getName() + " — " + ze.getMessage());
        }
    }

    /** 过滤 ../、绝对路径、反斜杠等危险条目名 */
    private static String safeName(String name) {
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

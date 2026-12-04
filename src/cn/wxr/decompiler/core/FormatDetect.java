/**
 * FormatDetect —— 多格式识别（扩展名 + magic bytes）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;

/**
 * 多格式识别：扩展名 + 文件头魔数双重判断。
 * 支持格式：jar/war/ear/zip 及其变体（apk/xapk/apks/aab/ipa/whl/nupkg/hpi 等）、
 * dex、class、gzip（.gz/.tgz）、tar、普通文本/其他二进制；7z/rar 识别但不支持（给出提示）。
 */
public final class FormatDetect {
    public enum Kind {
        ARCHIVE_JAR, ARCHIVE_ZIP, APK, DEX, CLASS, GZIP, TAR, SEVENZ, RAR, PLAIN
    }

    public static final class Info {
        public final Kind kind;
        public final String label;
        public final boolean archive;   // zip 系归档，可直接解包
        public final boolean dexLike;   // apk/dex，走 dex2jar
        public final boolean supported;

        Info(Kind kind, String label, boolean archive, boolean dexLike, boolean supported) {
            this.kind = kind;
            this.label = label;
            this.archive = archive;
            this.dexLike = dexLike;
            this.supported = supported;
        }
    }

    /** Office/电子书等"实为 zip 但不该拆开"的扩展名 */
    private static final String[] ZIP_BUT_NOT_ARCHIVE = {
            "docx", "docm", "pptx", "pptm", "xlsx", "xlsm", "odt", "ods", "odp", "epub"};

    private static final String[] ARCHIVE_EXTS = {
            "jar", "war", "ear", "zip", "apk", "xapk", "apks", "aab", "ipa",
            "whl", "nupkg", "hpi", "jpi", "kar", "sar", "har"};

    private FormatDetect() {
    }

    /** 只按扩展名快速判断（不解文件），用于路径过滤等场合 */
    public static boolean isArchiveExt(String lowerName) {
        for (String e : ARCHIVE_EXTS) if (lowerName.endsWith("." + e)) return true;
        return false;
    }

    public static boolean isGzipExt(String lowerName) {
        return lowerName.endsWith(".gz") || lowerName.endsWith(".tgz");
    }

    /** Office 等伪 zip 容器：扩展名排除，避免 docx 被拆包 */
    public static boolean isZipContainerExt(String lowerName) {
        for (String e : ZIP_BUT_NOT_ARCHIVE) if (lowerName.endsWith("." + e)) return true;
        return false;
    }

    /** 读文件头魔数（最多 300 字节，不影响速度） */
    private static byte[] head(File f, int n) {
        try {
            RandomAccessFile r = new RandomAccessFile(f, "r");
            try {
                byte[] b = new byte[n];
                int len = r.read(b);
                if (len <= 0) return new byte[0];
                byte[] out = new byte[len];
                System.arraycopy(b, 0, out, 0, len);
                return out;
            } finally {
                r.close();
            }
        } catch (IOException e) {
            return new byte[0];
        }
    }

    private static boolean starts(byte[] b, int... sig) {
        if (b.length < sig.length) return false;
        for (int i = 0; i < sig.length; i++)
            if ((b[i] & 0xFF) != sig[i]) return false;
        return true;
    }

    private static boolean asciiAt(byte[] b, int off, String s) {
        if (b.length < off + s.length()) return false;
        for (int i = 0; i < s.length(); i++)
            if ((b[off + i] & 0xFF) != s.charAt(i)) return false;
        return true;
    }

    public static boolean isZipMagic(File f) {
        return starts(head(f, 4), 0x50, 0x4B, 0x03, 0x04) || starts(head(f, 4), 0x50, 0x4B, 0x07, 0x08);
    }

    public static boolean isGzipMagic(File f) {
        return starts(head(f, 2), 0x1F, 0x8B);
    }

    public static boolean isTarMagic(File f) {
        return asciiAt(head(f, 262), 257, "ustar");
    }

    public static boolean isClassMagic(File f) {
        return starts(head(f, 4), 0xCA, 0xFE, 0xBA, 0xBE);
    }

    public static boolean isDexMagic(File f) {
        return asciiAt(head(f, 4), 0, "dex\n");
    }

    /** 完整识别：扩展名优先，魔数兜底 */
    public static Info detect(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".class") || (!n.contains(".") && isClassMagic(f)))
            return new Info(Kind.CLASS, "Java class 字节码", false, false, true);
        if (n.endsWith(".dex") || isDexMagic(f))
            return new Info(Kind.DEX, "Android dex", false, true, true);
        if (n.endsWith(".apk") || (isZipMagic(f) && n.endsWith(".apk")))
            return new Info(Kind.APK, "Android APK", true, true, true);
        if (n.endsWith(".jar") || n.endsWith(".war") || n.endsWith(".ear"))
            return new Info(Kind.ARCHIVE_JAR, "Java 归档（" + extOf(n).toUpperCase() + "）", true, false, true);
        if (isArchiveExt(n))
            return new Info(Kind.ARCHIVE_ZIP, "压缩归档（" + extOf(n).toUpperCase() + "）", true, false, true);
        if (n.endsWith(".gz") || n.endsWith(".tgz") || isGzipMagic(f))
            return new Info(Kind.GZIP, "GZIP 压缩包", false, false, true);
        if (n.endsWith(".tar") || isTarMagic(f))
            return new Info(Kind.TAR, "TAR 归档", false, false, true);
        if (isZipMagic(f)) {
            if (isZipContainerExt(n))
                return new Info(Kind.PLAIN, "Office/容器文档", false, false, true);
            return new Info(Kind.ARCHIVE_ZIP, "ZIP 归档（按内容识别）", true, false, true);
        }
        // 识别但不支持
        byte[] h = head(f, 8);
        if (starts(h, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C))
            return new Info(Kind.SEVENZ, "7Z 压缩包", false, false, false);
        if (asciiAt(h, 0, "Rar!"))
            return new Info(Kind.RAR, "RAR 压缩包", false, false, false);
        return new Info(Kind.PLAIN, "常规文件", false, false, true);
    }

    private static String extOf(String n) {
        int i = n.lastIndexOf('.');
        return i < 0 ? n : n.substring(i + 1);
    }
}

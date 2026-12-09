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

    /**
     * v3.18.0 wxr：**可直接解包的 zip 家族扩展名**——全项目唯一一份清单。
     * FormatDetect（识别）、ArchiveBrowser（解包）、Routes（工作区图标）都读这里，
     * 避免三处各写一份、加一个格式要改三个地方还容易漏。
     *
     * 收录标准：文件体就是 zip（或带极短私有头，见 {@link #zipDataOffset}）。
     * 刻意**不**收 docx/xlsx 这类 OOXML —— 它们归办公文档链路，拆开反而看不到内容。
     */
    public static final String[] ZIP_EXTS = {
            // Java 系
            "jar", "war", "ear", "jmod", "hpi", "jpi", "kar", "sar", "har", "lpk",
            // Android 系
            "apk", "aar", "aab", "apks", "xapk", "apkm", "apkx",
            // 通用压缩
            "zip", "zipx", "cbz", "vsix", "xpi", "crx",
            // 各语言包管理器
            "nupkg", "whl", "egg", "ipa", "orx"};

    /** 非 zip 但能归一化处理：tar / tar.gz / tgz / gz。 */
    public static final String[] TAR_EXTS = {"tar", "tgz", "gz"};

    /** 旧代码引用的合并清单（zip 家族 + tar 家族）。 */
    private static final String[] ARCHIVE_EXTS = concat(ZIP_EXTS, TAR_EXTS);

    /** 明确识别但当前版本解不开的格式（给用户可执行的提示，而不是"未知文件"）。 */
    private static final String[] UNSUPPORTED_EXTS = {"7z", "rar", "bz2", "tbz", "tbz2", "xz", "txz", "zst", "cab", "iso"};

    private static String[] concat(String[] a, String[] b) {
        String[] out = new String[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private FormatDetect() {
    }

    /** v3.19.0：明确不支持（需先转换）的归档扩展名，供 CLI / AI / MCP 展示完整能力边界。 */
    public static String[] unsupportedExts() {
        return UNSUPPORTED_EXTS.clone();
    }

    /** 只按扩展名快速判断（不解文件），用于路径过滤等场合 */
    public static boolean isArchiveExt(String lowerName) {
        for (String e : ARCHIVE_EXTS) if (lowerName.endsWith("." + e)) return true;
        return false;
    }

    /** v3.18.0：识别得到但当前版本解不开（7z/rar/xz...），用于给出可执行提示。 */
    public static boolean isUnsupportedExt(String lowerName) {        for (String e : UNSUPPORTED_EXTS) if (lowerName.endsWith("." + e)) return true;
        return false;
    }

    /** 该扩展名是否属于「zip 家族」（可直接或加偏移后 ZipFile 读取）。 */
    public static boolean isZipFamilyExt(String lowerName) {
        for (String e : ZIP_EXTS) if (lowerName.endsWith("." + e)) return true;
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

    private static int le32(byte[] b, int off) {
        if (b.length < off + 4) return 0;
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16) | ((b[off + 3] & 0xFF) << 24);
    }

    /**
     * v3.18.0 wxr：zip 数据体在文件里的起始偏移。
     *
     * 有两种常见容器在真正的 zip 前面塞了私有头，直接交给 ZipFile 会读不出来：
     *  - **jmod**（JDK 9+ 模块包）：4 字节魔数 `JM\x01\x00`，之后就是完整 zip；
     *  - **crx**（Chrome 扩展）：`Cr24` + 版本号，
     *      v2 = 16 字节头 + 公钥长度 + 签名长度；
     *      v3 = 12 字节头 + 头部长度（头部内已含公钥/签名）。
     * 其余格式返回 0，表示文件本身就是 zip。
     */
    public static long zipDataOffset(File f) {
        byte[] h = head(f, 24);
        if (h.length < 4) return 0;
        // jmod: 'J' 'M' 0x01 0x00
        if ((h[0] & 0xFF) == 0x4A && (h[1] & 0xFF) == 0x4D && h[2] == 0x01 && h[3] == 0x00) return 4L;
        // crx: 'C' 'r' '2' '4'
        if (asciiAt(h, 0, "Cr24")) {
            int ver = le32(h, 4);
            if (ver == 2) return 16L + le32(h, 8) + le32(h, 12);
            if (ver == 3) return 12L + le32(h, 8);
        }
        return 0L;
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
        // v3.18.0：aab 也是 dex 容器（base/dex/classes.dex），按 APK 同链路处理
        if (n.endsWith(".apk") || n.endsWith(".aab"))
            return new Info(Kind.APK, n.endsWith(".aab") ? "Android App Bundle" : "Android APK", true, true, true);
        if (n.endsWith(".jar") || n.endsWith(".war") || n.endsWith(".ear") || n.endsWith(".jmod"))
            return new Info(Kind.ARCHIVE_JAR, "Java 归档（" + extOf(n).toUpperCase(Locale.ROOT) + "）", true, false, true);
        // v3.18.0：zip 家族全集（含 aar/apks/xapk/apkm/apkx/vsix/xpi/crx/cbz/nupkg/whl/egg/hpi/jpi/kar/sar/har/ipa/lpk/orx/zipx）
        if (isZipFamilyExt(n))
            return new Info(Kind.ARCHIVE_ZIP, "压缩归档（" + extOf(n).toUpperCase(Locale.ROOT) + "）", true, false, true);
        if (n.endsWith(".tar") || n.endsWith(".tgz") || n.endsWith(".gz") || isGzipMagic(f) || isTarMagic(f)) {
            if (n.endsWith(".tar") || isTarMagic(f))
                return new Info(Kind.TAR, "TAR 归档", false, false, true);
            return new Info(Kind.GZIP, "GZIP 压缩包", false, false, true);
        }
        // 魔数兜底：扩展名是啥都认不出来时，看文件头
        if (isZipMagic(f)) {
            if (isZipContainerExt(n))
                return new Info(Kind.PLAIN, "Office/容器文档", false, false, true);
            return new Info(Kind.ARCHIVE_ZIP, "ZIP 归档（按内容识别）", true, false, true);
        }
        // 识别但不支持（给的是"该用什么打开"，不是"未知格式"）
        if (n.endsWith(".7z")) return new Info(Kind.SEVENZ, "7Z 压缩包", false, false, false);
        if (n.endsWith(".rar")) return new Info(Kind.RAR, "RAR 压缩包", false, false, false);
        if (isUnsupportedExt(n))
            return new Info(Kind.PLAIN, "暂不支持的压缩包（." + extOf(n) + "）", false, false, false);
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

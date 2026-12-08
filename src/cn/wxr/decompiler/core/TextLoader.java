/**
 * TextLoader —— 文本文件智能编码探测读取
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** 文本读取：UTF-8 优先，GBK 兜底，二进制返回 null */
public final class TextLoader {
    private static final Charset GBK = safeCharset("GBK");

    private TextLoader() {
    }

    public static String readText(File f, long maxBytes) {
        return readText(f, maxBytes, null);
    }

    /** forced 非 null 时跳过探测直接按该编码读 */
    public static String readText(File f, long maxBytes, Charset forced) {
        if (f == null || !f.isFile()) return null;
        long len = f.length();
        if (len == 0) return "";
        if (len > maxBytes) return "【文件较大（" + (len / 1024) + " KB），不在此预览，请导出后查看】";
        byte[] b;
        try {
            RandomAccessFile raf = new RandomAccessFile(f, "r");
            try {
                b = new byte[(int) len];
                raf.readFully(b);
            } finally {
                raf.close();
            }
        } catch (IOException e) {
            return "读取失败: " + e.getMessage();
        }
        if (forced == null) {
            // UTF-16 BOM 必须先判断：UTF-16 文本本身含大量 0 字节
            if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF)
                return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE).trim();
            if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE)
                return new String(b, 2, b.length - 2, StandardCharsets.UTF_16LE).trim();
            if (looksBinary(b)) return null;
        }
        Charset cs = forced;
        String s;
        if (cs != null) {
            s = new String(b, cs);
        } else if (decodeOk(b, StandardCharsets.UTF_8)) s = new String(b, StandardCharsets.UTF_8);
        else if (GBK != null && decodeOk(b, GBK)) s = new String(b, GBK);
        else s = new String(b, StandardCharsets.ISO_8859_1);
        if (!s.isEmpty() && s.charAt(0) == '﻿') s = s.substring(1);
        return s;
    }

    /**
     * wxr 2026-12-06：探测文本编码（供界面显示/切换）。
     * 顺序：UTF-16 BOM → UTF-8 BOM → UTF-8 → GBK → ISO-8859-1。
     */
    public static String detectEncoding(File f) {
        if (f == null || !f.isFile()) return "UTF-8";
        byte[] b;
        try {
            long len = Math.min(f.length(), 1024 * 1024);
            RandomAccessFile raf = new RandomAccessFile(f, "r");
            try {
                b = new byte[(int) len];
                raf.readFully(b);
            } finally {
                raf.close();
            }
        } catch (IOException e) {
            return "UTF-8";
        }
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) return "UTF-16BE";
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) return "UTF-16LE";
        int off = (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) ? 3 : 0;
        byte[] probe = off == 0 ? b : java.util.Arrays.copyOfRange(b, off, b.length);
        if (decodeOk(probe, StandardCharsets.UTF_8)) return "UTF-8";
        if (GBK != null && decodeOk(probe, GBK)) return "GBK";
        return "ISO-8859-1";
    }

    /** v3.10.0：对内存中的字节（如压缩包条目）按指定编码解码。 */
    public static String decode(byte[] b, String charsetName) {
        if (b == null) return "";
        Charset cs = charsetName == null ? null : safeCharset(charsetName);
        if (cs == null) cs = StandardCharsets.UTF_8;
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF)
            return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE)
            return new String(b, 2, b.length - 2, StandardCharsets.UTF_16LE);
        String s = new String(b, cs);
        if (!s.isEmpty() && s.charAt(0) == '\uFEFF') s = s.substring(1);
        return s;
    }

    /** v3.10.0：对内存字节做编码探测，供压缩包内文本使用。 */
    public static String detectEncoding(byte[] b) {
        if (b == null || b.length == 0) return "UTF-8";
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) return "UTF-16BE";
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) return "UTF-16LE";
        int off = (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) ? 3 : 0;
        byte[] probe = off == 0 ? b : java.util.Arrays.copyOfRange(b, off, b.length);
        if (decodeOk(probe, StandardCharsets.UTF_8)) return "UTF-8";
        if (GBK != null && decodeOk(probe, GBK)) return "GBK";
        return "ISO-8859-1";
    }

    /** 头 8KB 判断是否二进制：出现 0 字节，或控制字符占比超过 5% */
    private static boolean looksBinary(byte[] b) {        int n = Math.min(b.length, 8192);
        if (n <= 0) return false;
        int bad = 0;
        for (int i = 0; i < n; i++) {
            int c = b[i] & 0xFF;
            if (c == 0) return true;
            if (c < 0x09 || (c > 0x0D && c < 0x20) || c == 0x7F) bad++;
        }
        return bad * 100 > n * 5;
    }

    /** 二进制头部（十六进制预览用） */
    public static byte[] head(File f, long maxBytes) {
        if (f == null || !f.isFile()) return new byte[0];
        long len = Math.min(f.length(), maxBytes);
        byte[] b = new byte[(int) len];
        try {
            RandomAccessFile raf = new RandomAccessFile(f, "r");
            try {
                raf.readFully(b);
            } finally {
                raf.close();
            }
        } catch (IOException e) {
            return new byte[0];
        }
        return b;
    }

    static boolean strictUtf8Ok(byte[] b) {
        return decodeOk(b, StandardCharsets.UTF_8);
    }

    private static boolean decodeOk(byte[] b, Charset cs) {
        try {
            CharsetDecoder d = cs.newDecoder();
            d.onMalformedInput(CodingErrorAction.REPORT);
            d.onUnmappableCharacter(CodingErrorAction.REPORT);
            d.decode(ByteBuffer.wrap(b));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    private static Charset safeCharset(String name) {
        try {
            return Charset.forName(name);
        } catch (Exception e) {
            return null;
        }
    }
}

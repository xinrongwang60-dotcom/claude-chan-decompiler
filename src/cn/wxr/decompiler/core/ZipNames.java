/**
 * ZipNames —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** 自解析 zip 中央目录：按 EFS 标志位决定条目名编码（UTF-8 / GB18030 兜底）。
 *  背景：java.util.zip.ZipFile 固定按 UTF-8 解条目名，老国产 jar 用 GBK 文件名会乱码。
 *  返回顺序与 ZipFile.entries() 一致（中央目录顺序），供 ArchiveOpener 对位取用。 */
public final class ZipNames {
    private static final Charset GB18030 = safeCharset("GB18030");

    private ZipNames() {
    }

    /** 解析失败返回 null（调用方回退 ZipFile 自带名字） */
    public static List<String> parse(File f) {
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(f, "r");
            long len = raf.length();
            if (len < 22) return null;
            int tail = (int) Math.min(len, 66000L);
            byte[] tb = new byte[tail];
            raf.seek(len - tail);
            raf.readFully(tb);
            int eocd = -1;
            for (int i = tail - 22; i >= 0; i--) {
                if (tb[i] == 0x50 && tb[i + 1] == 0x4B && tb[i + 2] == 0x05 && tb[i + 3] == 0x06) {
                    eocd = i;
                    break;
                }
            }
            if (eocd < 0) return null;
            int cdCount = u2(tb, eocd + 10);
            long cdSize = u4(tb, eocd + 12) & 0xFFFFFFFFL;
            long cdOff = u4(tb, eocd + 16) & 0xFFFFFFFFL;
            if (cdOff == 0xFFFFFFFFL || cdSize == 0xFFFFFFFFL || cdSize <= 0 || cdSize >= len) return null; // zip64/异常
            if (cdCount <= 0 || cdCount > 200000) return null;
            raf.seek(cdOff);
            byte[] cd = new byte[(int) cdSize];
            raf.readFully(cd);
            List<String> out = new ArrayList<String>(cdCount);
            int p = 0;
            for (int i = 0; i < cdCount; i++) {
                if (p + 46 > cd.length) return null;
                if (!(cd[p] == 0x50 && cd[p + 1] == 0x4B && cd[p + 2] == 0x01 && cd[p + 3] == 0x02)) return null;
                int flags = u2(cd, p + 8);
                int nameLen = u2(cd, p + 28);
                int extraLen = u2(cd, p + 30);
                int commLen = u2(cd, p + 32);
                if (p + 46 + nameLen > cd.length) return null;
                byte[] nb = new byte[nameLen];
                System.arraycopy(cd, p + 46, nb, 0, nameLen);
                out.add(decode(nb, (flags & 0x800) != 0));
                p += 46 + nameLen + extraLen + commLen;
            }
            if (p != cd.length) return null; // 结构对不齐，回退
            return out;
        } catch (Exception e) {
            return null;
        } finally {
            if (raf != null) {
                try {
                    raf.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String decode(byte[] nb, boolean utf8Flag) {
        if (utf8Flag) return new String(nb, StandardCharsets.UTF_8);
        // EFS 未置位：先按严格 UTF-8 试，失败按 GB18030（GBK 超集）
        if (TextLoader.strictUtf8Ok(nb)) return new String(nb, StandardCharsets.UTF_8);
        if (GB18030 != null) return new String(nb, GB18030);
        return new String(nb, StandardCharsets.UTF_8);
    }

    private static int u2(byte[] b, int p) {
        return ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF);
    }

    private static long u4(byte[] b, int p) {
        return (((b[p] & 0xFFL) << 24) | ((b[p + 1] & 0xFFL) << 16) | ((b[p + 2] & 0xFFL) << 8) | (b[p + 3] & 0xFFL));
    }

    private static Charset safeCharset(String name) {
        try {
            return Charset.forName(name);
        } catch (Exception e) {
            return null;
        }
    }
}

/**
 * ResStringPool —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Android 资源文件里的字符串池（AXML / resources.arsc 共用） */
public final class ResStringPool {
    private final List<String> strings = new ArrayList<String>();

    public static ResStringPool parse(byte[] d, int start) {
        ResStringPool p = new ResStringPool();
        if (start < 0 || start + 28 > d.length) return p;
        if (u16(d, start) != 0x0001) return p;
        int headerSize = u16(d, start + 2);
        int size = i32(d, start + 4);
        int count = i32(d, start + 8);
        int flags = i32(d, start + 16);
        int stringsStart = i32(d, start + 20);
        if (count < 0 || count > 1000000) return p;
        boolean utf8 = (flags & 0x100) != 0;
        int offsetsBase = start + headerSize;
        int dataBase = start + stringsStart;
        int end = Math.min(d.length, start + Math.max(0, size));
        if (dataBase < start || dataBase > end) return p;
        for (int i = 0; i < count; i++) {
            int off = offsetsBase + i * 4;
            if (off + 4 > end) break;
            int so = i32(d, off);
            if (so < 0 || dataBase + so >= end) {
                p.strings.add("");
                continue;
            }
            p.strings.add(parseString(d, dataBase + so, utf8, end));
        }
        return p;
    }

    private static String parseString(byte[] d, int pos, boolean utf8, int end) {
        if (pos < 0 || pos >= end) return "";
        try {
            if (utf8) {
                int c = d[pos++] & 0xFF;
                if ((c & 0x80) != 0) {
                    c = ((c & 0x7F) << 8) | (d[pos++] & 0xFF);
                }
                int b = d[pos++] & 0xFF;
                if ((b & 0x80) != 0) {
                    b = ((b & 0x7F) << 8) | (d[pos++] & 0xFF);
                }
                b = Math.min(b, end - pos);
                if (b <= 0) return "";
                return new String(d, pos, b, StandardCharsets.UTF_8);
            }
            int n = u16(d, pos);
            pos += 2;
            if ((n & 0x8000) != 0) {
                n = ((n & 0x7FFF) << 16) | u16(d, pos);
                pos += 2;
            }
            int b = Math.min(n * 2, end - pos);
            if (b <= 0) return "";
            return new String(d, pos, b, StandardCharsets.UTF_16LE);
        } catch (Exception e) {
            return "";
        }
    }

    public int size() {
        return strings.size();
    }

    public String get(int i) {
        if (i < 0 || i >= strings.size()) return null;
        return strings.get(i);
    }

    static int u16(byte[] d, int p) {
        if (p < 0 || p + 2 > d.length) return 0;
        return (d[p] & 0xFF) | ((d[p + 1] & 0xFF) << 8);
    }

    static int i32(byte[] d, int p) {
        if (p < 0 || p + 4 > d.length) return 0;
        return (d[p] & 0xFF) | ((d[p + 1] & 0xFF) << 8)
                | ((d[p + 2] & 0xFF) << 16) | ((d[p + 3] & 0xFF) << 24);
    }
}

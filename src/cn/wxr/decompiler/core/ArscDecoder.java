/**
 * ArscDecoder —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;

/** resources.arsc 摘要解析（资源表包/类型/条目数量），完整值解析留后续版本 */
public final class ArscDecoder {

    private ArscDecoder() {
    }

    public static String summarize(byte[] d) throws IOException {
        if (d == null || d.length < 12)
            throw new IOException("resources.arsc 为空或过小");
        if (ResStringPool.u16(d, 0) != 0x0002)
            throw new IOException("不是 Android 资源表（头不是 0x0002）");
        int pos = ResStringPool.u16(d, 2);
        int total = Math.min(d.length, ResStringPool.i32(d, 4));
        if (total < 12) total = d.length;
        int packageCount = ResStringPool.i32(d, 8);

        StringBuilder sb = new StringBuilder();
        sb.append("资源表：声明的包数量 ").append(packageCount).append('\n');
        ResStringPool global = null;
        int packages = 0;
        int guard = 0;
        while (pos + 8 <= total && guard++ < 1000) {
            int type = ResStringPool.u16(d, pos);
            int hs = ResStringPool.u16(d, pos + 2);
            int size = ResStringPool.i32(d, pos + 4);
            if (size < 8 || hs < 8 || hs > size || pos + size > total) break;
            if (type == 0x0001) {
                global = ResStringPool.parse(d, pos);
            } else if (type == 0x0200) {
                packages++;
                int pkgStart = pos;
                int pkgEnd = pos + size;
                int id = ResStringPool.i32(d, pkgStart + 8);
                String name = readPackageName(d, pkgStart + 12);
                int typeStrings = ResStringPool.i32(d, pkgStart + 268);
                int keyStrings = ResStringPool.i32(d, pkgStart + 276);
                ResStringPool typePool = ResStringPool.parse(d, pkgStart + typeStrings);
                ResStringPool keyPool = ResStringPool.parse(d, pkgStart + keyStrings);
                Set<String> typeNames = new LinkedHashSet<String>();
                int entryCount = 0;
                int p = pkgStart + hs;
                int g2 = 0;
                while (p + 8 <= pkgEnd && g2++ < 200000) {
                    int t2 = ResStringPool.u16(d, p);
                    int h2 = ResStringPool.u16(d, p + 2);
                    int s2 = ResStringPool.i32(d, p + 4);
                    if (s2 < 8 || h2 < 8 || h2 > s2 || p + s2 > pkgEnd) break;
                    if (t2 == 0x0201) {
                        int typeId = d[p + 8] & 0xFF;
                        int cnt = ResStringPool.i32(d, p + 12);
                        if (cnt > 0 && cnt < 1000000) entryCount += cnt;
                        String tn = typePool.get(typeId - 1);
                        if (tn != null && !tn.isEmpty()) typeNames.add(tn);
                    }
                    p += s2;
                }
                sb.append("包 ").append(name).append(String.format("（id=0x%02x）", id)).append('\n');
                sb.append("  类型 ").append(typeNames.size()).append(" 个");
                if (!typeNames.isEmpty()) {
                    sb.append("：");
                    int i = 0;
                    for (String t : typeNames) {
                        if (i++ > 0) sb.append(", ");
                        sb.append(t);
                        if (i >= 30) {
                            sb.append(" …");
                            break;
                        }
                    }
                }
                sb.append('\n');
                sb.append("  条目项 ").append(entryCount).append(" 条（含多配置）");
                if (keyPool.size() > 0) sb.append("，键名 ").append(keyPool.size()).append(" 个");
                sb.append('\n');
            }
            pos += size;
        }
        if (global != null) sb.append("全局字符串池：").append(global.size()).append(" 条\n");
        if (packages == 0) sb.append("未解析到资源包\n");
        return sb.toString();
    }

    private static String readPackageName(byte[] d, int p) {
        int end = Math.min(d.length, p + 256);
        StringBuilder b = new StringBuilder();
        for (int i = p; i + 1 < end; i += 2) {
            int c = (d[i] & 0xFF) | ((d[i + 1] & 0xFF) << 8);
            if (c == 0) break;
            b.append((char) c);
        }
        return b.length() == 0 ? "?" : b.toString();
    }

    static String utf16(byte[] d, int p, int bytes) {
        return new String(d, p, Math.min(bytes, Math.max(0, d.length - p)), StandardCharsets.UTF_16LE);
    }
}

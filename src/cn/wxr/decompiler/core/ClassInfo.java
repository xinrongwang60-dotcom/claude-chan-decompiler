/**
 * ClassInfo —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** 从 class 文件常量池解析内部类名（org/foo/Bar）与 major 版本 */
public final class ClassInfo {
    public final String internalName;
    public final int major;

    private ClassInfo(String internalName, int major) {
        this.internalName = internalName;
        this.major = major;
    }

    public String pkgPath() {
        int i = internalName.lastIndexOf('/');
        return i < 0 ? "" : internalName.substring(0, i);
    }

    public static String javaVersionOf(int major) {
        if (major <= 0) return "未知";
        if (major == 45) return "Java 1.1";
        if (major >= 46 && major <= 70) return "Java " + (major - 44);
        return "class major " + major;
    }

    public static ClassInfo parse(File f) {
        byte[] b;
        try {
            b = Files.readAllBytes(f.toPath());
        } catch (IOException e) {
            return null;
        }
        return parse(b);
    }

    public static ClassInfo parse(byte[] b) {
        if (b == null || b.length < 10) return null;
        if ((b[0] & 0xFF) != 0xCA || (b[1] & 0xFF) != 0xFE || (b[2] & 0xFF) != 0xBA || (b[3] & 0xFF) != 0xBE) return null;
        int major = u2(b, 6);
        int cpCount = u2(b, 8);
        if (cpCount < 1) return null;
        int[] entryOff = new int[cpCount];
        int pos = 10;
        for (int i = 1; i < cpCount; i++) {
            if (pos >= b.length) return null;
            entryOff[i] = pos;
            int tag = b[pos] & 0xFF;
            pos++;
            switch (tag) {
                case 1: pos += 2 + u2(b, pos); break;
                case 3: case 4: pos += 4; break;
                case 5: case 6: pos += 8; i++; break;
                case 7: case 8: case 16: case 19: case 20: pos += 2; break;
                case 9: case 10: case 11: case 12: case 17: case 18: pos += 4; break;
                case 15: pos += 3; break;
                default: return null;
            }
            if (pos > b.length) return null;
        }
        if (pos + 4 > b.length) return null;
        pos += 2; // access_flags
        int thisClass = u2(b, pos);
        if (thisClass < 1 || thisClass >= cpCount) return null;
        int cOff = entryOff[thisClass];
        if (cOff <= 0 || (b[cOff] & 0xFF) != 7) return null;
        int nameIdx = u2(b, cOff + 1);
        if (nameIdx < 1 || nameIdx >= cpCount) return null;
        int uOff = entryOff[nameIdx];
        if (uOff <= 0 || (b[uOff] & 0xFF) != 1) return null;
        int len = u2(b, uOff + 1);
        if (uOff + 3 + len > b.length) return null;
        String name = new String(b, uOff + 3, len, StandardCharsets.ISO_8859_1);
        if (name.isEmpty()) return null;
        return new ClassInfo(name, major);
    }

    private static int u2(byte[] b, int p) {
        return ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF);
    }
}

package cn.wxr.decompiler.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** class 文件轻量摘要：类名/父类/接口/方法签名/字段签名/字符串常量（版本对比用） */
public final class ClassSummary {
    public final String name;              // 内部名 a/b/C
    public final String superName;         // 可空
    public final List<String> interfaces = new ArrayList<String>();
    public final int major;
    public final Set<String> methods = new LinkedHashSet<String>();   // "name desc"
    public final Set<String> fields = new LinkedHashSet<String>();    // "name desc"
    public final Set<String> strings = new LinkedHashSet<String>();   // CONSTANT_String 值

    private ClassSummary(String name, String superName, int major) {
        this.name = name;
        this.superName = superName;
        this.major = major;
    }

    public static ClassSummary parse(byte[] b) {
        if (b == null || b.length < 10) return null;
        if ((b[0] & 0xFF) != 0xCA || (b[1] & 0xFF) != 0xFE || (b[2] & 0xFF) != 0xBA || (b[3] & 0xFF) != 0xBE)
            return null;
        try {
            int major = u2(b, 6);
            int cpCount = u2(b, 8);
            if (cpCount < 1 || cpCount > 65535) return null;
            int[] tag = new int[cpCount];
            int[] a = new int[cpCount];
            int[] bIdx = new int[cpCount];
            String[] utf8 = new String[cpCount];
            int pos = 10;
            for (int i = 1; i < cpCount; i++) {
                tag[i] = b[pos++] & 0xFF;
                switch (tag[i]) {
                    case 1:
                        int len = u2(b, pos);
                        pos += 2;
                        if (pos + len > b.length) return null;
                        utf8[i] = new String(b, pos, len, java.nio.charset.StandardCharsets.UTF_8);
                        pos += len;
                        break;
                    case 3:
                    case 4:
                        pos += 4;
                        break;
                    case 5:
                    case 6:
                        pos += 8;
                        i++;
                        break;
                    case 7:
                    case 8:
                    case 16:
                    case 19:
                    case 20:
                        a[i] = u2(b, pos);
                        pos += 2;
                        break;
                    case 9:
                    case 10:
                    case 11:
                    case 12:
                    case 17:
                    case 18:
                        a[i] = u2(b, pos);
                        bIdx[i] = u2(b, pos + 2);
                        pos += 4;
                        break;
                    case 15:
                        pos += 3;
                        break;
                    default:
                        return null;
                }
                if (pos > b.length) return null;
            }
            if (pos + 6 > b.length) return null;
            pos += 2; // access_flags
            int thisIdx = u2(b, pos);
            int superIdx = u2(b, pos + 2);
            pos += 4;
            String name = className(tag, a, utf8, thisIdx);
            if (name == null) return null;
            String superName = className(tag, a, utf8, superIdx);
            ClassSummary cs = new ClassSummary(name, superName, major);
            int ifcCount = u2(b, pos);
            pos += 2;
            for (int i = 0; i < ifcCount; i++) {
                String in = className(tag, a, utf8, u2(b, pos));
                if (in != null) cs.interfaces.add(in);
                pos += 2;
            }
            pos = fieldsOrMethods(b, pos, tag, a, utf8, cs.fields);
            pos = fieldsOrMethods(b, pos, tag, a, utf8, cs.methods);
            if (pos + 2 <= b.length) {
                int attrCount = u2(b, pos);
                pos += 2;
                for (int i = 0; i < attrCount && pos + 6 <= b.length; i++) {
                    int nameIdx = u2(b, pos);
                    long len = u4(b, pos + 2);
                    pos += 6;
                    if (len < 0 || pos + len > b.length) break;
                    if (utf8Name(nameIdx, utf8) != null && len < 16L * 1024 * 1024) {
                        // 类级属性无需解析
                    }
                    pos += (int) len;
                }
            }
            // 字符串常量：CONSTANT_String → Utf8
            for (int i = 1; i < cpCount; i++) {
                if (tag[i] == 8) {
                    String s = utf8Name(a[i], utf8);
                    if (s != null) cs.strings.add(s);
                }
            }
            return cs;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int fieldsOrMethods(byte[] b, int pos, int[] tag, int[] a, String[] utf8, Set<String> out) {
        if (pos + 2 > b.length) return b.length;
        int count = u2(b, pos);
        pos += 2;
        for (int i = 0; i < count; i++) {
            if (pos + 6 > b.length) return b.length;
            pos += 2; // access
            String n = utf8Name(u2(b, pos), utf8);
            String d = utf8Name(u2(b, pos + 2), utf8);
            pos += 4;
            if (n != null && d != null) out.add(n + " " + d);
            int attr = u2(b, pos);
            pos += 2;
            for (int k = 0; k < attr && pos + 6 <= b.length; k++) {
                long len = u4(b, pos + 2);
                pos += 6;
                if (len < 0 || pos + len > b.length) return b.length;
                pos += (int) len;
            }
        }
        return pos;
    }

    private static String className(int[] tag, int[] a, String[] utf8, int idx) {
        if (idx <= 0 || idx >= tag.length || tag[idx] != 7) return null;
        return utf8Name(a[idx], utf8);
    }

    private static String utf8Name(int idx, String[] utf8) {
        if (idx <= 0 || idx >= utf8.length) return null;
        return utf8[idx];
    }

    private static int u2(byte[] b, int p) {
        return ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF);
    }

    private static long u4(byte[] b, int p) {
        return ((long) (b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16)
                | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }
}

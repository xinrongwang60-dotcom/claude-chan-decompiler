/**
 * BytecodeRefs —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** class 字节码引用摘要：类/方法/字段引用 + 每个方法内部的 invoke 调用边 */
public final class BytecodeRefs {
    public final String name;                 // 内部名 a/b/C
    public final String superName;            // 可空
    public final List<String> interfaces = new ArrayList<String>();
    public final Set<String> classRefs = new LinkedHashSet<String>();
    public final Set<String> methodRefs = new LinkedHashSet<String>(); // owner#name desc
    public final Set<String> fieldRefs = new LinkedHashSet<String>();
    public final Set<String> methodNames = new LinkedHashSet<String>(); // name desc（本类声明）
    public final Map<String, Set<String>> methodCalls = new LinkedHashMap<String, Set<String>>();

    private BytecodeRefs(String name, String superName) {
        this.name = name;
        this.superName = superName;
    }

    public static BytecodeRefs parse(byte[] b) {
        if (b == null || b.length < 10) return null;
        if ((b[0] & 0xFF) != 0xCA || (b[1] & 0xFF) != 0xFE || (b[2] & 0xFF) != 0xBA || (b[3] & 0xFF) != 0xBE)
            return null;
        try {
            int cpCount = u2(b, 8);
            if (cpCount < 1 || cpCount > 65535) return null;
            int[] tag = new int[cpCount];
            int[] a = new int[cpCount];
            int[] bi = new int[cpCount];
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
                        bi[i] = u2(b, pos + 2);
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
            pos += 2; // access
            String thisName = className(tag, a, utf8, u2(b, pos));
            if (thisName == null) return null;
            String superName = className(tag, a, utf8, u2(b, pos + 2));
            pos += 4;
            BytecodeRefs r = new BytecodeRefs(thisName, superName);
            int ifc = u2(b, pos);
            pos += 2;
            for (int i = 0; i < ifc; i++) {
                String in = className(tag, a, utf8, u2(b, pos));
                if (in != null) {
                    r.interfaces.add(in);
                    r.classRefs.add(in);
                }
                pos += 2;
            }
            // 常量池中的类引用 / 方法引用 / 字段引用
            for (int i = 1; i < cpCount; i++) {
                if (tag[i] == 7) {
                    String cn = utf8Name(a[i], utf8);
                    if (cn != null && !cn.isEmpty() && cn.charAt(0) != '[') r.classRefs.add(cn);
                } else if (tag[i] == 9 || tag[i] == 10 || tag[i] == 11) {
                    String owner = className(tag, a, utf8, a[i]);
                    String m = member(tag, a, bi, utf8, bi[i]);
                    if (owner != null && m != null) {
                        String key = owner + "#" + m;
                        if (tag[i] == 9) r.fieldRefs.add(key);
                        else r.methodRefs.add(key);
                    }
                }
            }
            if (superName != null) r.classRefs.add(superName);
            // 字段表：跳过
            pos = skipMembers(b, pos);
            // 方法表：解析 Code 属性中的 invoke 指令
            if (pos + 2 > b.length) return null;
            int methodCount = u2(b, pos);
            pos += 2;
            for (int i = 0; i < methodCount; i++) {
                if (pos + 8 > b.length) return r;
                pos += 2; // access
                String mn = utf8Name(u2(b, pos), utf8);
                String md = utf8Name(u2(b, pos + 2), utf8);
                pos += 4;
                int attrCount = u2(b, pos);
                pos += 2;
                String mk = mn == null || md == null ? null : mn + " " + md;
                if (mk != null) r.methodNames.add(mk);
                for (int k = 0; k < attrCount; k++) {
                    if (pos + 6 > b.length) return r;
                    String an = utf8Name(u2(b, pos), utf8);
                    long alen = u4(b, pos + 2);
                    pos += 6;
                    if (alen < 0 || pos + alen > b.length) return r;
                    if ("Code".equals(an) && mk != null && alen >= 8) {
                        int codeLen = (int) u4(b, pos + 4);
                        if (codeLen > 0 && pos + 8 + codeLen <= b.length) {
                            byte[] code = Arrays.copyOfRange(b, pos + 8, pos + 8 + codeLen);
                            Set<String> calls = new LinkedHashSet<String>();
                            collectCalls(code, tag, a, bi, utf8, calls);
                            if (!calls.isEmpty()) r.methodCalls.put(mk, calls);
                        }
                    }
                    pos += (int) alen;
                }
            }
            return r;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int skipMembers(byte[] b, int pos) {
        if (pos + 2 > b.length) return b.length;
        int count = u2(b, pos);
        pos += 2;
        for (int i = 0; i < count; i++) {
            if (pos + 8 > b.length) return b.length;
            pos += 6;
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

    private static void collectCalls(byte[] code, int[] tag, int[] a, int[] bi, String[] utf8, Set<String> out) {
        int p = 0;
        int end = code.length;
        while (p < end) {
            int op = code[p] & 0xFF;
            if (op >= 0xB6 && op <= 0xB9) {
                if (p + 2 >= end) break;
                int idx = ((code[p + 1] & 0xFF) << 8) | (code[p + 2] & 0xFF);
                String m = resolveMethodRef(tag, a, bi, utf8, idx);
                if (m != null) out.add(m);
            }
            int len = opLen(code, p, end);
            if (len <= 0) break;
            p += len;
        }
    }

    private static String resolveMethodRef(int[] tag, int[] a, int[] bi, String[] utf8, int idx) {
        if (idx <= 0 || idx >= tag.length) return null;
        if (tag[idx] != 10 && tag[idx] != 11) return null;
        String owner = className(tag, a, utf8, a[idx]);
        String m = member(tag, a, bi, utf8, bi[idx]);
        return owner == null || m == null ? null : owner + "#" + m;
    }

    private static String member(int[] tag, int[] a, int[] bi, String[] utf8, int natIdx) {
        if (natIdx <= 0 || natIdx >= tag.length || tag[natIdx] != 12) return null;
        String n = utf8Name(a[natIdx], utf8);
        String d = utf8Name(bi[natIdx], utf8);
        return n == null || d == null ? null : n + " " + d;
    }

    private static String className(int[] tag, int[] a, String[] utf8, int idx) {
        if (idx <= 0 || idx >= tag.length || tag[idx] != 7) return null;
        return utf8Name(a[idx], utf8);
    }

    private static String utf8Name(int idx, String[] utf8) {
        return idx <= 0 || idx >= utf8.length ? null : utf8[idx];
    }

    private static int u2(byte[] b, int p) {
        return ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF);
    }

    private static long u4(byte[] b, int p) {
        return ((long) (b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16)
                | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }

    private static int s4(byte[] b, int p) {
        return ((b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16)
                | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }

    /** 字节码指令长度（正确处理 tableswitch / lookupswitch / wide） */
    private static int opLen(byte[] c, int p, int end) {
        int op = c[p] & 0xFF;
        switch (op) {
            case 0x10:
            case 0x12:
            case 0x15:
            case 0x16:
            case 0x17:
            case 0x18:
            case 0x19:
            case 0x36:
            case 0x37:
            case 0x38:
            case 0x39:
            case 0x3A:
            case 0xA9:
            case 0xBC:
                return 2;
            case 0x11:
            case 0x13:
            case 0x14:
            case 0x84:
                return 3;
            case 0x99: case 0x9A: case 0x9B: case 0x9C: case 0x9D: case 0x9E:
            case 0x9F: case 0xA0: case 0xA1: case 0xA2: case 0xA3: case 0xA4:
            case 0xA5: case 0xA6: case 0xA7: case 0xA8:
            case 0xB2: case 0xB3: case 0xB4: case 0xB5: case 0xB6: case 0xB7: case 0xB8:
            case 0xBB:
            case 0xBD:
            case 0xC0: case 0xC1:
            case 0xC6: case 0xC7:
                return 3;
            case 0xB9:
            case 0xBA:
            case 0xC8:
            case 0xC9:
                return 5;
            case 0xC5:
                return 4;
            case 0xAA: { // tableswitch
                int q = p + 1;
                while ((q & 3) != 0) q++;
                if (q + 12 > end) return end - p;
                int low = s4(c, q + 4);
                int high = s4(c, q + 8);
                long n = (long) high - low + 1;
                if (n < 0 || n > 10000000L) return end - p;
                return q - p + 12 + (int) n * 4;
            }
            case 0xAB: { // lookupswitch
                int q = p + 1;
                while ((q & 3) != 0) q++;
                if (q + 8 > end) return end - p;
                int n = s4(c, q + 4);
                if (n < 0 || n > 1000000) return end - p;
                return q - p + 8 + n * 8;
            }
            case 0xC4: { // wide
                if (p + 1 >= end) return end - p;
                int w = c[p + 1] & 0xFF;
                return w == 0x84 ? 6 : 4;
            }
            default:
                return 1;
        }
    }
}

/**
 * ClassSummary —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** class 文件轻量摘要：类名/父类/接口/方法签名/字段签名/字符串常量/运行时注解（版本对比与 AI 分析用） */
public final class ClassSummary {
    public final String name;              // 内部名 a/b/C
    public final String superName;         // 可空
    public final List<String> interfaces = new ArrayList<String>();
    public final int major;
    public final Set<String> methods = new LinkedHashSet<String>();   // "name desc"
    public final Set<String> fields = new LinkedHashSet<String>();    // "name desc"
    public final Set<String> strings = new LinkedHashSet<String>();   // CONSTANT_String 值
    public final Set<String> annotations = new LinkedHashSet<String>(); // 运行时注解全名（v3.0.0 AI 入口分析用）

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
            pos = fieldsOrMethods(b, pos, tag, a, utf8, cs.fields, cs.annotations);
            pos = fieldsOrMethods(b, pos, tag, a, utf8, cs.methods, cs.annotations);
            if (pos + 2 <= b.length) {
                int attrCount = u2(b, pos);
                pos += 2;
                for (int i = 0; i < attrCount && pos + 6 <= b.length; i++) {
                    int nameIdx = u2(b, pos);
                    long len = u4(b, pos + 2);
                    pos += 6;
                    if (len < 0 || pos + len > b.length) break;
                    String attrName = utf8Name(nameIdx, utf8);
                    if (attrName != null && len < 16L * 1024 * 1024) {
                        // 类级 RuntimeVisibleAnnotations：收集注解类型（AI 入口分析用）
                        if ("RuntimeVisibleAnnotations".equals(attrName)) {
                            readAnnotations(b, pos, pos + (int) len, utf8, cs.annotations);
                        }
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

    private static int fieldsOrMethods(byte[] b, int pos, int[] tag, int[] a, String[] utf8,
                                       Set<String> out, Set<String> annOut) {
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
                int anIdx = u2(b, pos);
                long len = u4(b, pos + 2);
                pos += 6;
                if (len < 0 || pos + len > b.length) return b.length;
                String attrName = utf8Name(anIdx, utf8);
                if (attrName != null && "RuntimeVisibleAnnotations".equals(attrName) && len < 4L * 1024 * 1024) {
                    readAnnotations(b, pos, pos + (int) len, utf8, annOut);
                }
                pos += (int) len;
            }
        }
        return pos;
    }

    /** 解析 RuntimeVisibleAnnotations 属性体：只取注解类型名，跳过元素值（AI 入口分析用） */
    private static void readAnnotations(byte[] b, int pos, int end, String[] utf8, Set<String> out) {
        try {
            if (pos + 2 > end) return;
            int num = u2(b, pos);
            pos += 2;
            for (int i = 0; i < num && pos + 4 <= end; i++) {
                int typeIdx = u2(b, pos);
                pos += 2;
                String d = utf8Name(typeIdx, utf8);   // 形如 Lorg/springframework/stereotype/Component;
                if (d != null && d.length() > 2 && d.charAt(0) == 'L' && d.endsWith(";")) {
                    out.add(Descriptors.javaName(d.substring(1, d.length() - 1)));
                }
                int pairs = u2(b, pos);
                pos += 2;
                pos = skipElementPairs(b, pos, end, pairs);
            }
        } catch (RuntimeException ignored) {
        }
    }

    /** 跳过注解元素值对（element_value_pairs），只推进位置 */
    private static int skipElementPairs(byte[] b, int pos, int end, int pairs) {
        for (int i = 0; i < pairs && pos + 2 <= end; i++) {
            pos += 2; // element_name_index
            pos = skipElementValue(b, pos, end);
        }
        return pos;
    }

    /** 跳过一个 element_value 结构，返回新位置 */
    private static int skipElementValue(byte[] b, int pos, int end) {
        if (pos + 1 > end) return end;
        char tag = (char) (b[pos] & 0xFF);
        pos++;
        switch (tag) {
            case 'B': case 'C': case 'D': case 'F': case 'I':
            case 'J': case 'S': case 'Z': case 's': case 'c':
                return pos + 2;
            case 'e':
                return pos + 4;
            case '@':
                if (pos + 4 > end) return end;
                pos += 2;
                int pairs = u2(b, pos);
                pos += 2;
                return skipElementPairs(b, pos, end, pairs);
            case '[':
                if (pos + 2 > end) return end;
                int n = u2(b, pos);
                pos += 2;
                for (int i = 0; i < n; i++) pos = skipElementValue(b, pos, end);
                return pos;
            default:
                return end;
        }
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

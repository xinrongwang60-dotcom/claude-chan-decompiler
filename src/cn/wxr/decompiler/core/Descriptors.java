/**
 * Descriptors —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

/** JVM 描述符转可读签名：方法 (Ljava/lang/String;I)V → (String, int) */
public final class Descriptors {
    private Descriptors() {
    }

    public static String prettyMethod(String name, String desc) {
        if (desc == null || desc.isEmpty() || desc.charAt(0) != '(') return name;
        StringBuilder sb = new StringBuilder(name).append('(');
        int i = 1;
        boolean first = true;
        while (i < desc.length() && desc.charAt(i) != ')') {
            int[] p = {i};
            String t = type(desc, p);
            i = p[0];
            if (!first) sb.append(", ");
            first = false;
            sb.append(t);
        }
        String ret = "";
        if (i < desc.length() && desc.charAt(i) == ')') {
            int[] p = {i + 1};
            if (p[0] < desc.length()) ret = type(desc, p);
        }
        sb.append(')');
        if (!"void".equals(ret) && !ret.isEmpty()) sb.append(" : ").append(ret);
        return sb.toString();
    }

    /** 读取一个字段类型，返回可读名称，同时把 pos[0] 前移 */
    public static String type(String desc, int[] pos) {
        int i = pos[0];
        int arr = 0;
        while (i < desc.length() && desc.charAt(i) == '[') {
            arr++;
            i++;
        }
        if (i >= desc.length()) {
            pos[0] = i;
            return "?";
        }
        char ch = desc.charAt(i);
        String t;
        switch (ch) {
            case 'B': t = "byte"; i++; break;
            case 'C': t = "char"; i++; break;
            case 'D': t = "double"; i++; break;
            case 'F': t = "float"; i++; break;
            case 'I': t = "int"; i++; break;
            case 'J': t = "long"; i++; break;
            case 'S': t = "short"; i++; break;
            case 'Z': t = "boolean"; i++; break;
            case 'V': t = "void"; i++; break;
            case 'L':
                int semi = desc.indexOf(';', i);
                if (semi < 0) semi = desc.length();
                String cls = desc.substring(i + 1, semi);
                int slash = cls.lastIndexOf('/');
                t = slash >= 0 ? cls.substring(slash + 1) : cls;
                i = semi + 1;
                break;
            default:
                t = String.valueOf(ch);
                i++;
        }
        pos[0] = i;
        StringBuilder b = new StringBuilder(t);
        for (int k = 0; k < arr; k++) b.append("[]");
        return b.toString();
    }

    /** a/b/C → a.b.C */
    public static String javaName(String internal) {
        return internal == null ? "" : internal.replace('/', '.');
    }
}

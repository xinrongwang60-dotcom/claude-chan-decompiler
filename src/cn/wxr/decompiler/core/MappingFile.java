/**
 * MappingFile —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ProGuard / R8 mapping.txt 解析与反混淆。
 *
 * 支持：
 *   - 类名还原（混淆全限定名 → 原始全限定名）
 *   - 字段、方法名还原
 *   - 堆栈轨迹还原（类/方法/原始行号）
 *   - 代码区标识符查询
 *
 * mapping.txt 格式：
 *   com.example.Foo -> a.a.a:
 *       int count -> a
 *       1:1:void onCreate(android.os.Bundle):31:31 -> a
 * 方法行第一对行号是混淆后的行号范围，第二对是原始行号范围。
 */
public class MappingFile {

    /** 方法映射条目 */
    public static final class MethodEntry {
        public final String obfClass;
        public final String origClass;
        public final String retType;
        public final String origName;
        public final String args;
        public final String obfName;
        public final int obfStart;
        public final int obfEnd;
        public final int origStart;
        public final int origEnd;

        MethodEntry(String obfClass, String origClass, String retType, String origName, String args,
                    String obfName, int obfStart, int obfEnd, int origStart, int origEnd) {
            this.obfClass = obfClass;
            this.origClass = origClass;
            this.retType = retType;
            this.origName = origName;
            this.args = args;
            this.obfName = obfName;
            this.obfStart = obfStart;
            this.obfEnd = obfEnd;
            this.origStart = origStart;
            this.origEnd = origEnd;
        }

        /** 混淆行号 → 原始行号；未知返回 -1 */
        public int mapLine(int obfLine) {
            if (origStart < 0) return -1;
            if (obfStart < 0 || obfEnd < obfStart) return origStart;
            int off = obfLine - obfStart;
            if (off < 0) off = 0;
            int max = origEnd >= origStart ? origEnd - origStart : 0;
            if (off > max) off = max;
            return origStart + off;
        }
    }

    /** 字段映射条目 */
    public static final class FieldEntry {
        public final String obfClass;
        public final String origClass;
        public final String type;
        public final String origName;
        public final String obfName;

        FieldEntry(String obfClass, String origClass, String type, String origName, String obfName) {
            this.obfClass = obfClass;
            this.origClass = origClass;
            this.type = type;
            this.origName = origName;
            this.obfName = obfName;
        }
    }

    /** 单个类的映射 */
    public static final class ClassMapping {
        public final String original;
        public final String obf;
        final Map<String, FieldEntry> fieldsByObf = new LinkedHashMap<String, FieldEntry>();
        final List<MethodEntry> methods = new ArrayList<MethodEntry>();

        ClassMapping(String original, String obf) {
            this.original = original;
            this.obf = obf;
        }

        public FieldEntry field(String obfField) {
            return fieldsByObf.get(obfField);
        }

        public List<MethodEntry> methods(String obfName) {
            List<MethodEntry> r = new ArrayList<MethodEntry>();
            for (MethodEntry m : methods)
                if (m.obfName.equals(obfName)) r.add(m);
            return r;
        }

        public int fieldCount() {
            return fieldsByObf.size();
        }

        public int methodCount() {
            return methods.size();
        }
    }

    private static final Pattern FRAME = Pattern.compile(
            "^(\\s*at\\s+)([\\w$.]+)\\.([\\w$<>]+)\\(([^)]*)\\)(.*)$");

    public final File file;
    public int classCount;
    public int methodCount;
    public int fieldCount;

    private final Map<String, ClassMapping> byObf = new HashMap<String, ClassMapping>();
    private final Map<String, ClassMapping> byOrig = new HashMap<String, ClassMapping>();
    private final Map<String, List<ClassMapping>> classesByObfSimple = new HashMap<String, List<ClassMapping>>();
    private final Map<String, List<MethodEntry>> methodsByObfName = new HashMap<String, List<MethodEntry>>();
    private final Map<String, List<FieldEntry>> fieldsByObfName = new HashMap<String, List<FieldEntry>>();

    private MappingFile(File file) {
        this.file = file;
    }

    public static MappingFile parse(File file) throws IOException {
        if (file == null || !file.isFile())
            throw new IOException("mapping 文件不存在: " + file);
        MappingFile mf = new MappingFile(file);
        mf.doParse();
        if (mf.classCount == 0)
            throw new IOException("未解析到任何类映射，确认文件是 ProGuard/R8 mapping.txt");
        return mf;
    }

    private void doParse() throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8));
        ClassMapping cur = null;
        try {
            String line;
            boolean first = true;
            while ((line = r.readLine()) != null) {
                if (first) {
                    first = false;
                    if (!line.isEmpty() && line.charAt(0) == '﻿')
                        line = line.substring(1);
                }
                if (line.isEmpty()) continue;
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("#")) continue;
                boolean indented = line.charAt(0) == ' ' || line.charAt(0) == '\t';
                if (!indented && t.endsWith(":") && t.contains(" -> ")) {
                    int arrow = t.lastIndexOf(" -> ");
                    String orig = t.substring(0, arrow).trim();
                    String obf = t.substring(arrow + 4, t.length() - 1).trim();
                    if (orig.isEmpty() || obf.isEmpty()) continue;
                    cur = new ClassMapping(orig, obf);
                    byObf.put(obf, cur);
                    byOrig.put(orig, cur);
                    classCount++;
                    List<ClassMapping> simple = classesByObfSimple.get(simpleName(obf));
                    if (simple == null) {
                        simple = new ArrayList<ClassMapping>();
                        classesByObfSimple.put(simpleName(obf), simple);
                    }
                    simple.add(cur);
                    continue;
                }
                if (cur == null) continue;
                int arrow = t.lastIndexOf(" -> ");
                if (arrow < 0) continue;
                String left = t.substring(0, arrow).trim();
                String obfName = t.substring(arrow + 4).trim();
                if (left.isEmpty() || obfName.isEmpty()) continue;
                parseMember(cur, left, obfName);
            }
        } finally {
            r.close();
        }
    }

    private void parseMember(ClassMapping cur, String left, String obfName) {
        int c1 = left.indexOf(':');
        int c2 = c1 < 0 ? -1 : left.indexOf(':', c1 + 1);
        if (c1 > 0 && c2 > c1 && allDigits(left, 0, c1) && allDigits(left, c1 + 1, c2)) {
            int obfStart = parseInt(left.substring(0, c1), -1);
            int obfEnd = parseInt(left.substring(c1 + 1, c2), -1);
            String sig = left.substring(c2 + 1).trim();
            addMethod(cur, sig, obfName, obfStart, obfEnd);
            return;
        }
        if (left.indexOf('(') >= 0) {
            // 没有行号的方法行：void foo() -> a
            addMethod(cur, left, obfName, -1, -1);
            return;
        }
        int sp = left.lastIndexOf(' ');
        if (sp <= 0) return;
        String type = left.substring(0, sp).trim();
        String origName = left.substring(sp + 1).trim();
        if (type.isEmpty() || origName.isEmpty()) return;
        FieldEntry fe = new FieldEntry(cur.obf, cur.original, type, origName, obfName);
        cur.fieldsByObf.put(obfName, fe);
        fieldCount++;
        List<FieldEntry> fl = fieldsByObfName.get(obfName);
        if (fl == null) {
            fl = new ArrayList<FieldEntry>();
            fieldsByObfName.put(obfName, fl);
        }
        fl.add(fe);
    }

    private void addMethod(ClassMapping cur, String sig, String obfName, int obfStart, int obfEnd) {
        int paren = sig.indexOf('(');
        if (paren <= 0) return;
        int sp = sig.lastIndexOf(' ', paren);
        if (sp <= 0) return;
        String retType = sig.substring(0, sp).trim();
        String origName = sig.substring(sp + 1, paren).trim();
        int close = sig.indexOf(')', paren);
        if (close < 0) return;
        String args = sig.substring(paren + 1, close);
        String after = sig.substring(close + 1).trim();
        int origStart = -1, origEnd = -1;
        if (after.startsWith(":")) {
            String[] ps = after.substring(1).split(":");
            if (ps.length >= 2) {
                origStart = parseInt(ps[0], -1);
                origEnd = parseInt(ps[1], -1);
            } else if (ps.length == 1) {
                origStart = parseInt(ps[0], -1);
                origEnd = origStart;
            }
        }
        if (retType.isEmpty() || origName.isEmpty()) return;
        MethodEntry me = new MethodEntry(cur.obf, cur.original, retType, origName, args,
                obfName, obfStart, obfEnd, origStart, origEnd);
        cur.methods.add(me);
        methodCount++;
        List<MethodEntry> ml = methodsByObfName.get(obfName);
        if (ml == null) {
            ml = new ArrayList<MethodEntry>();
            methodsByObfName.put(obfName, ml);
        }
        ml.add(me);
    }

    // ---------- 查询 ----------

    public ClassMapping classByObf(String obfFq) {
        if (obfFq == null) return null;
        return byObf.get(obfFq);
    }

    public ClassMapping classByOriginal(String origFq) {
        if (origFq == null) return null;
        return byOrig.get(origFq);
    }

    /** 混淆全限定类名 → 原始全限定类名；查不到返回 null */
    public String originalClass(String obfFq) {
        ClassMapping cm = classByObf(obfFq);
        if (cm != null) return cm.original;
        // 内部类在 mapping 里通常独立成条；缺失时回退到外部类
        String c = obfFq;
        while (c != null) {
            int d = c.lastIndexOf('$');
            if (d < 0) break;
            c = c.substring(0, d);
            ClassMapping outer = byObf.get(c);
            if (outer != null) return outer.original + obfFq.substring(c.length());
        }
        return null;
    }

    /** 混淆行号 → 原始行号（指定混淆类 + 方法名 + 行号）；未知返回 -1 */
    public int originalLine(String obfClass, String obfMethod, int obfLine) {
        MethodEntry me = resolveMethod(obfClass, obfMethod, obfLine);
        return me == null ? -1 : me.mapLine(obfLine);
    }

    public MethodEntry resolveMethod(String obfClass, String obfMethod, int obfLine) {
        ClassMapping cm = classByObf(obfClass);
        if (cm == null) return null;
        List<MethodEntry> cands = cm.methods(obfMethod);
        if (cands.isEmpty()) return null;
        if (obfLine >= 0) {
            for (MethodEntry m : cands)
                if (m.obfStart >= 0 && obfLine >= m.obfStart && obfLine <= m.obfEnd) return m;
        }
        return cands.get(0);
    }

    // ---------- 堆栈还原 ----------

    /** 还原整段堆栈文本，非堆栈行原样保留 */
    public String retrace(String trace) {
        if (trace == null) return "";
        String[] lines = trace.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder sb = new StringBuilder(trace.length() + 256);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) sb.append('\n');
            sb.append(retraceLine(lines[i]));
        }
        return sb.toString();
    }

    private String retraceLine(String line) {
        Matcher m = FRAME.matcher(line);
        if (m.matches()) {
            String indent = m.group(1);
            String obfCls = m.group(2);
            String obfMethod = m.group(3);
            String inner = m.group(4);
            String rest = m.group(5);
            ClassMapping cm = classByObf(obfCls);
            String origCls = cm != null ? cm.original : originalClass(obfCls);
            if (origCls == null) return line;

            int obfLine = -1;
            String filePart = inner;
            int colon = inner.lastIndexOf(':');
            if (colon > 0 && allDigits(inner, colon + 1, inner.length())) {
                obfLine = parseInt(inner.substring(colon + 1), -1);
                filePart = inner.substring(0, colon);
            }
            MethodEntry me = cm == null ? null : resolveMethod(obfCls, obfMethod, obfLine);
            String dispMethod = me != null ? me.origName : obfMethod;
            String innerOut;
            if ("Native Method".equals(inner)) {
                innerOut = inner;
            } else if (me != null) {
                int outLine = obfLine >= 0 ? me.mapLine(obfLine) : me.origStart;
                String src = sourceFileName(origCls);
                innerOut = outLine >= 0 ? src + ":" + outLine : src;
            } else if (filePart.startsWith("Unknown Source")) {
                // 方法查不到，行号不可信
                innerOut = "Unknown Source";
            } else {
                innerOut = sourceFileName(origCls);
            }
            return indent + origCls + "." + dispMethod + "(" + innerOut + ")" + rest;
        }
        String mapped = retraceExceptionLine(line);
        return mapped != null ? mapped : line;
    }

    /** Caused by / Suppressed 行里的异常类名替换 */
    private String retraceExceptionLine(String line) {
        String t = line.trim();
        String prefix;
        if (t.startsWith("Caused by: ")) prefix = "Caused by: ";
        else if (t.startsWith("Suppressed: ")) prefix = "Suppressed: ";
        else return null;
        int indent = line.indexOf(t);
        String body = t.substring(prefix.length());
        int colon = body.indexOf(':');
        String clsToken = colon > 0 ? body.substring(0, colon).trim() : body.trim();
        String orig = originalClass(clsToken);
        if (orig == null) return null;
        String newBody = colon > 0 ? orig + body.substring(colon) : orig;
        return line.substring(0, indent) + prefix + newBody;
    }

    // ---------- 查询展示 ----------

    /** 代码区选中标识符后的说明文本；obfClassContext 可为 null */
    public String describeLookup(String word, String obfClassContext) {
        if (word == null || word.trim().isEmpty()) return "未选中标识符。";
        word = word.trim();
        StringBuilder sb = new StringBuilder();
        List<Object> shown = new ArrayList<Object>();

        ClassMapping ctx = classByObf(obfClassContext);
        if (ctx != null) {
            sb.append("当前类：").append(ctx.obf).append(" → ").append(ctx.original).append('\n');
            FieldEntry fe = ctx.field(word);
            if (fe != null) {
                sb.append("字段：").append(fe.obfName).append(" → ")
                        .append(fe.type).append(' ').append(fe.origName).append('\n');
                shown.add(fe);
            }
            for (MethodEntry me : ctx.methods(word)) {
                sb.append("方法：").append(me.obfName).append(" → ")
                        .append(me.retType).append(' ').append(me.origName)
                        .append('(').append(me.args).append(')')
                        .append("  原行 ").append(lineRange(me)).append('\n');
                shown.add(me);
            }
            if (word.equals(ctx.obf) || word.equals(simpleName(ctx.obf)))
                sb.append("类：").append(ctx.obf).append(" → ").append(ctx.original).append('\n');
        } else if (obfClassContext != null && !obfClassContext.isEmpty()) {
            sb.append("当前类不在映射中：").append(obfClassContext).append('\n');
        }

        ClassMapping exact = classByObf(word);
        if (exact != null) {
            sb.append("类：").append(exact.obf).append(" → ").append(exact.original).append('\n');
        }
        List<ClassMapping> cs = classesByObfSimple.get(word);
        if (cs != null) {
            int n = 0;
            for (ClassMapping c : cs) {
                if (exact == c) continue;
                sb.append("类：").append(c.obf).append(" → ").append(c.original).append('\n');
                if (++n >= 10) break;
            }
        }

        List<MethodEntry> ms = methodsByObfName.get(word);
        if (ms != null) {
            int n = 0;
            for (MethodEntry me : ms) {
                if (shown.contains(me)) continue;
                sb.append("方法：").append(me.obfClass).append('.').append(me.obfName)
                        .append(" → ").append(me.origClass).append('#')
                        .append(me.origName).append('(').append(me.args).append(')')
                        .append("  原行 ").append(lineRange(me)).append('\n');
                if (++n >= 20) {
                    sb.append("……（方法命中较多，仅显示前 20 条）\n");
                    break;
                }
            }
        }

        List<FieldEntry> fs = fieldsByObfName.get(word);
        if (fs != null) {
            int n = 0;
            for (FieldEntry fe : fs) {
                if (shown.contains(fe)) continue;
                sb.append("字段：").append(fe.obfClass).append('.').append(fe.obfName)
                        .append(" → ").append(fe.origClass).append('#')
                        .append(fe.origName).append(" (").append(fe.type).append(")\n");
                if (++n >= 20) {
                    sb.append("……（字段命中较多，仅显示前 20 条）\n");
                    break;
                }
            }
        }

        if (sb.length() == 0)
            return "未在映射中找到「" + word + "」。\n（可能未被混淆，或名称不在 mapping 中）";
        return sb.toString();
    }

    private static String lineRange(MethodEntry me) {
        if (me.origStart < 0) return "未知";
        return me.origStart == me.origEnd ? String.valueOf(me.origStart)
                : me.origStart + "-" + me.origEnd;
    }

    // ---------- 工具 ----------

    private static String simpleName(String fq) {
        int d = fq.lastIndexOf('.');
        return d < 0 ? fq : fq.substring(d + 1);
    }

    /** com.x.Foo$1 → Foo.java */
    private static String sourceFileName(String origFq) {
        String s = simpleName(origFq);
        int d = s.indexOf('$');
        if (d > 0) s = s.substring(0, d);
        return s + ".java";
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static boolean allDigits(String s, int from, int to) {
        if (to <= from) return false;
        for (int i = from; i < to; i++)
            if (!Character.isDigit(s.charAt(i))) return false;
        return true;
    }
}

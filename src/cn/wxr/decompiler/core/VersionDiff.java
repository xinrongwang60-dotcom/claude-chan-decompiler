/**
 * VersionDiff —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 两个 jar/apk/class/目录 的类、方法/字段签名、字符串常量对比，生成中文文本报告 */
public final class VersionDiff {
    private static final int MAX_CLASS_FILE = 32 * 1024 * 1024;
    private static final int MAX_LIST = 3000;

    public static final class ClassChange {
        public final String name;
        public final List<String> addedMethods = new ArrayList<String>();
        public final List<String> removedMethods = new ArrayList<String>();
        public final List<String> addedFields = new ArrayList<String>();
        public final List<String> removedFields = new ArrayList<String>();
        public final List<String> addedStrings = new ArrayList<String>();
        public final List<String> removedStrings = new ArrayList<String>();

        ClassChange(String name) {
            this.name = name;
        }

        public boolean structural() {
            return !addedMethods.isEmpty() || !removedMethods.isEmpty()
                    || !addedFields.isEmpty() || !removedFields.isEmpty();
        }

        public boolean any() {
            return structural() || !addedStrings.isEmpty() || !removedStrings.isEmpty();
        }
    }

    public static final class Result {
        public final File a;
        public final File b;
        public final Map<String, ClassSummary> aClasses;
        public final Map<String, ClassSummary> bClasses;
        public final List<String> addedClasses = new ArrayList<String>();
        public final List<String> removedClasses = new ArrayList<String>();
        public final List<ClassChange> changes = new ArrayList<ClassChange>();
        public final List<String> warnings = new ArrayList<String>();

        Result(File a, File b, Map<String, ClassSummary> ac, Map<String, ClassSummary> bc) {
            this.a = a;
            this.b = b;
            this.aClasses = ac;
            this.bClasses = bc;
        }

        public int addedMethodCount() {
            int n = 0;
            for (ClassChange c : changes) n += c.addedMethods.size();
            return n;
        }

        public int removedMethodCount() {
            int n = 0;
            for (ClassChange c : changes) n += c.removedMethods.size();
            return n;
        }

        public int addedFieldCount() {
            int n = 0;
            for (ClassChange c : changes) n += c.addedFields.size();
            return n;
        }

        public int removedFieldCount() {
            int n = 0;
            for (ClassChange c : changes) n += c.removedFields.size();
            return n;
        }

        public int addedStringCount() {
            int n = 0;
            for (ClassChange c : changes) n += c.addedStrings.size();
            return n;
        }

        public int removedStringCount() {
            int n = 0;
            for (ClassChange c : changes) n += c.removedStrings.size();
            return n;
        }

        public boolean identical() {
            return addedClasses.isEmpty() && removedClasses.isEmpty() && changes.isEmpty();
        }

        public String summary() {
            return "新增类 " + addedClasses.size() + " / 删除类 " + removedClasses.size()
                    + " / 方法 +" + addedMethodCount() + " -" + removedMethodCount()
                    + " / 字段 +" + addedFieldCount() + " -" + removedFieldCount()
                    + " / 字符串 +" + addedStringCount() + " -" + removedStringCount();
        }

        public String report() {
            return report(true);
        }

        public String report(boolean includeStrings) {
            StringBuilder sb = new StringBuilder();
            sb.append("Claude 大小姐反编译工坊 — 版本对比报告\n");
            sb.append("A: ").append(a.getAbsolutePath()).append("（").append(aClasses.size()).append(" 个类）\n");
            sb.append("B: ").append(b.getAbsolutePath()).append("（").append(bClasses.size()).append(" 个类）\n");
            sb.append("时间: ").append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                    .format(new java.util.Date())).append("\n\n");
            sb.append("== 概览 ==\n").append(summary()).append('\n');
            if (identical()) sb.append("两个版本内容一致（类、方法、字段、字符串均无差异）。\n");
            if (!warnings.isEmpty()) {
                sb.append("\n== 警告 ==\n");
                for (int i = 0; i < warnings.size() && i < 30; i++)
                    sb.append("· ").append(warnings.get(i)).append('\n');
            }
            sb.append("\n== 新增类 (").append(addedClasses.size()).append(") ==\n");
            appendLimited(sb, addedClasses, "+ ");
            sb.append("\n== 删除类 (").append(removedClasses.size()).append(") ==\n");
            appendLimited(sb, removedClasses, "- ");
            sb.append("\n== 变化的类 (").append(changes.size()).append(") ==\n");
            int shown = 0;
            int stringLines = 0;
            for (ClassChange c : changes) {
                if (shown >= 800) {
                    sb.append("… 其余 ").append(changes.size() - shown).append(" 个变化类省略\n");
                    break;
                }
                shown++;
                sb.append("* ").append(Descriptors.javaName(c.name)).append('\n');
                if (!c.addedMethods.isEmpty() || !c.removedMethods.isEmpty()) {
                    sb.append("  方法:\n");
                    for (String m : c.addedMethods) sb.append("    + ").append(prettyMember(m)).append('\n');
                    for (String m : c.removedMethods) sb.append("    - ").append(prettyMember(m)).append('\n');
                }
                if (!c.addedFields.isEmpty() || !c.removedFields.isEmpty()) {
                    sb.append("  字段:\n");
                    for (String f : c.addedFields) sb.append("    + ").append(prettyMember(f)).append('\n');
                    for (String f : c.removedFields) sb.append("    - ").append(prettyMember(f)).append('\n');
                }
                if (includeStrings && (!c.addedStrings.isEmpty() || !c.removedStrings.isEmpty())) {
                    sb.append("  字符串:\n");
                    int n = 0;
                    for (String s : c.addedStrings) {
                        if (n++ >= 40 || stringLines >= 3000) break;
                        stringLines++;
                        sb.append("    + \"").append(escape(s)).append("\"\n");
                    }
                    if (c.addedStrings.size() > 40 && stringLines < 3000)
                        sb.append("    … 新增字符串共 ").append(c.addedStrings.size()).append(" 条\n");
                    n = 0;
                    for (String s : c.removedStrings) {
                        if (n++ >= 40 || stringLines >= 3000) break;
                        stringLines++;
                        sb.append("    - \"").append(escape(s)).append("\"\n");
                    }
                    if (c.removedStrings.size() > 40 && stringLines < 3000)
                        sb.append("    … 删除字符串共 ").append(c.removedStrings.size()).append(" 条\n");
                }
            }
            if (stringLines >= 3000) sb.append("（字符串差异超过 3000 条，其余省略）\n");
            return sb.toString();
        }
    }

    private VersionDiff() {
    }

    public static Result compare(File a, File b) throws IOException {
        List<String> warnA = new ArrayList<String>();
        List<String> warnB = new ArrayList<String>();
        Map<String, ClassSummary> ac = load(a, warnA);
        Map<String, ClassSummary> bc = load(b, warnB);
        Result r = new Result(a, b, ac, bc);
        r.warnings.addAll(warnA);
        r.warnings.addAll(warnB);
        Set<String> names = new LinkedHashSet<String>();
        names.addAll(ac.keySet());
        names.addAll(bc.keySet());
        for (String n : names) {
            ClassSummary ca = ac.get(n);
            ClassSummary cb = bc.get(n);
            if (ca == null) {
                r.addedClasses.add(n);
                continue;
            }
            if (cb == null) {
                r.removedClasses.add(n);
                continue;
            }
            ClassChange ch = new ClassChange(n);
            diffSet(ca.methods, cb.methods, ch.addedMethods, ch.removedMethods);
            diffSet(ca.fields, cb.fields, ch.addedFields, ch.removedFields);
            diffSet(ca.strings, cb.strings, ch.addedStrings, ch.removedStrings);
            if (ch.any()) r.changes.add(ch);
        }
        Collections.sort(r.addedClasses);
        Collections.sort(r.removedClasses);
        Collections.sort(r.changes, new java.util.Comparator<ClassChange>() {
            public int compare(ClassChange x, ClassChange y) {
                return x.name.compareTo(y.name);
            }
        });
        return r;
    }

    private static void diffSet(Set<String> a, Set<String> b, List<String> added, List<String> removed) {
        for (String s : b) if (!a.contains(s)) added.add(s);
        for (String s : a) if (!b.contains(s)) removed.add(s);
        Collections.sort(added);
        Collections.sort(removed);
    }

    /** 读取 jar/war/ear/zip/apk/dex/class/目录 的类摘要 */
    public static Map<String, ClassSummary> load(File f, List<String> warnings) throws IOException {
        if (f == null || !f.exists()) throw new IOException("文件不存在: " + f);
        String lower = f.getName().toLowerCase(java.util.Locale.ROOT);
        Map<String, ClassSummary> out = new TreeMap<String, ClassSummary>();
        if (f.isDirectory()) {
            loadDir(f, out, warnings, 0);
            return out;
        }
        if (lower.endsWith(".class")) {
            addClass(f, null, out, warnings);
            return out;
        }
        if (lower.endsWith(".jar") || lower.endsWith(".war") || lower.endsWith(".ear")
                || lower.endsWith(".zip") || lower.endsWith(".aar")) {
            loadZip(f, out, warnings);
            return out;
        }
        if (DexTool.isDexLike(lower)) {
            File tmp = File.createTempFile("dcn-diff-", ".jar");
            try {
                DexTool.dexToJar(f, tmp);
                loadZip(tmp, out, warnings);
            } finally {
                tmp.delete();
            }
            return out;
        }
        throw new IOException("不支持的对比输入: " + f.getName()
                + "（支持 jar/war/ear/zip/aar/apk/dex/class/目录）");
    }

    private static void loadDir(File dir, Map<String, ClassSummary> out, List<String> warnings, int depth) {
        if (depth > 12 || out.size() >= 120000) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File c : fs) {
            if (c.isDirectory()) loadDir(c, out, warnings, depth + 1);
            else if (c.getName().endsWith(".class")) addClass(c, null, out, warnings);
        }
    }

    private static void loadZip(File zipFile, Map<String, ClassSummary> out, List<String> warnings) {
        try {
            ZipFile zip = new ZipFile(zipFile);
            try {
                List<String> names = ZipNames.parse(zipFile);
                int idx = 0;
                Enumeration<? extends ZipEntry> en = zip.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    String name = names != null && idx < names.size() ? names.get(idx) : e.getName();
                    idx++;
                    if (e.isDirectory() || name == null) continue;
                    if (!name.endsWith(".class")) continue;
                    if (name.startsWith("META-INF/versions/") || name.endsWith("module-info.class")
                            || name.endsWith("package-info.class")) continue;
                    long size = e.getSize();
                    if (size > MAX_CLASS_FILE) {
                        warnings.add("跳过过大 class: " + name + "（" + size + " 字节）");
                        continue;
                    }
                    InputStream in = zip.getInputStream(e);
                    try {
                        byte[] b = readAll(in, MAX_CLASS_FILE);
                        ClassSummary cs = ClassSummary.parse(b);
                        if (cs == null) {
                            if (warnings.size() < 30) warnings.add("无法解析 class: " + name);
                            continue;
                        }
                        if (!out.containsKey(cs.name)) out.put(cs.name, cs);
                    } finally {
                        in.close();
                    }
                }
            } finally {
                zip.close();
            }
        } catch (IOException e) {
            warnings.add("读取压缩包失败: " + zipFile.getName() + " — " + e.getMessage());
        }
    }

    private static void addClass(File f, String entryName, Map<String, ClassSummary> out, List<String> warnings) {
        try {
            byte[] b = TextLoader.head(f, MAX_CLASS_FILE); // 使用项目现有有界读取
            if (b.length == 0 && f.length() > 0) {
                // head() 对大文件只读前段；class 文件正常不会超过上限
                warnings.add("class 文件过大或不可读: " + f.getName());
                return;
            }
            ClassSummary cs = ClassSummary.parse(b);
            if (cs == null) {
                if (warnings.size() < 30) warnings.add("无法解析 class: " + (entryName == null ? f.getName() : entryName));
                return;
            }
            if (!out.containsKey(cs.name)) out.put(cs.name, cs);
        } catch (Exception e) {
            warnings.add("读取失败: " + f.getName() + " — " + e.getMessage());
        }
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        long total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) throw new IOException("class 超过 " + max + " 字节");
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private static void appendLimited(StringBuilder sb, List<String> list, String prefix) {
        int n = 0;
        for (String s : list) {
            if (n++ >= MAX_LIST) {
                sb.append("… 其余 ").append(list.size() - MAX_LIST).append(" 条省略\n");
                break;
            }
            sb.append(prefix).append(Descriptors.javaName(s)).append('\n');
        }
    }

    private static String prettyMember(String sig) {
        int sp = sig.indexOf(' ');
        if (sp < 0) return sig;
        String name = sig.substring(0, sp);
        String desc = sig.substring(sp + 1);
        if (desc.startsWith("(")) return Descriptors.prettyMethod(name, desc);
        int[] p = {0};
        return Descriptors.type(desc, p) + " " + name;
    }

    private static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && i < 160; i++) {
            char c = s.charAt(i);
            if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c == '\t') b.append("\\t");
            else if (c < 0x20) b.append('.');
            else b.append(c);
        }
        if (s.length() > 160) b.append('…');
        return b.toString();
    }
}

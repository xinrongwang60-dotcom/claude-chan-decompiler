/**
 * DependencyAnalyzer —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** 基于 class 字节码的包依赖、类依赖、方法调用链分析（无需反编译） */
public final class DependencyAnalyzer {
    public static final class Edge {
        public final String from;
        public final String to;
        public final int refs;
        public final int classes;

        Edge(String from, String to, int refs, int classes) {
            this.from = from;
            this.to = to;
            this.refs = refs;
            this.classes = classes;
        }
    }

    public final Map<String, BytecodeRefs> classes = new TreeMap<String, BytecodeRefs>();
    private final Map<String, Map<String, Integer>> pkgOut = new TreeMap<String, Map<String, Integer>>();
    private final Map<String, Set<String>> pkgEdgeSources = new LinkedHashMap<String, Set<String>>();
    private final Map<String, Set<String>> classOut = new TreeMap<String, Set<String>>();
    private final Map<String, Set<String>> classIn = new TreeMap<String, Set<String>>();
    private final Map<String, Integer> externalPkgs = new TreeMap<String, Integer>();
    private List<Edge> pkgEdges;
    private List<Edge> classEdges;
    private List<String> entries;

    private DependencyAnalyzer() {
    }

    public static DependencyAnalyzer scan(File dir) throws IOException {
        if (dir == null || !dir.isDirectory()) throw new IOException("目录不存在: " + dir);
        DependencyAnalyzer da = new DependencyAnalyzer();
        da.scanDir(dir, 0);
        if (da.classes.isEmpty()) throw new IOException("没有找到可分析的 class 文件: " + dir);
        da.build();
        return da;
    }

    public static DependencyAnalyzer scanProject(Project p) throws IOException {
        return scan(p.unpackedDir);
    }

    private void scanDir(File dir, int depth) {
        if (depth > 14 || classes.size() > 200000) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) {
                scanDir(f, depth + 1);
                continue;
            }
            if (!f.getName().endsWith(".class")) continue;
            byte[] b = TextLoader.head(f, 64L * 1024 * 1024);
            BytecodeRefs r = BytecodeRefs.parse(b);
            if (r != null && !classes.containsKey(r.name)) classes.put(r.name, r);
        }
    }

    private void build() {
        for (BytecodeRefs r : classes.values()) {
            String fromPkg = pkgOf(r.name);
            Set<String> seenExt = new LinkedHashSet<String>();
            for (String target : r.classRefs) {
                if (target == null || target.isEmpty() || target.charAt(0) == '[') continue;
                if (target.equals(r.name)) continue;
                if (classes.containsKey(target)) {
                    addTo(classOut, r.name, target);
                    addTo(classIn, target, r.name);
                    String toPkg = pkgOf(target);
                    if (!toPkg.equals(fromPkg)) {
                        Map<String, Integer> m = pkgOut.get(fromPkg);
                        if (m == null) {
                            m = new TreeMap<String, Integer>();
                            pkgOut.put(fromPkg, m);
                        }
                        Integer n = m.get(toPkg);
                        m.put(toPkg, n == null ? 1 : n + 1);
                        String ek = fromPkg + "\u0000" + toPkg;
                        Set<String> src = pkgEdgeSources.get(ek);
                        if (src == null) {
                            src = new LinkedHashSet<String>();
                            pkgEdgeSources.put(ek, src);
                        }
                        src.add(r.name);
                    }
                } else {
                    String ep = pkgOf(target);
                    if (!ep.isEmpty() && seenExt.add(ep)) {
                        Integer n = externalPkgs.get(ep);
                        externalPkgs.put(ep, n == null ? 1 : n + 1);
                    }
                }
            }
        }
        pkgEdges = new ArrayList<Edge>();
        for (Map.Entry<String, Map<String, Integer>> e : pkgOut.entrySet()) {
            for (Map.Entry<String, Integer> t : e.getValue().entrySet()) {
                Set<String> src = pkgEdgeSources.get(e.getKey() + "\u0000" + t.getKey());
                pkgEdges.add(new Edge(e.getKey(), t.getKey(), t.getValue(),
                        src == null ? 0 : src.size()));
            }
        }
        Collections.sort(pkgEdges, new Comparator<Edge>() {
            public int compare(Edge a, Edge b) {
                if (a.refs != b.refs) return b.refs - a.refs;
                int c = a.from.compareTo(b.from);
                return c != 0 ? c : a.to.compareTo(b.to);
            }
        });
        classEdges = new ArrayList<Edge>();
        for (Map.Entry<String, Set<String>> e : classOut.entrySet()) {
            for (String t : e.getValue())
                classEdges.add(new Edge(e.getKey(), t, 1, 1));
        }
        Collections.sort(classEdges, new Comparator<Edge>() {
            public int compare(Edge a, Edge b) {
                int c = a.from.compareTo(b.from);
                return c != 0 ? c : a.to.compareTo(b.to);
            }
        });
        entries = computeEntries();
    }

    private static void addTo(Map<String, Set<String>> m, String k, String v) {
        Set<String> s = m.get(k);
        if (s == null) {
            s = new TreeSet<String>();
            m.put(k, s);
        }
        s.add(v);
    }

    private List<String> computeEntries() {
        List<String> main = new ArrayList<String>();
        List<String> life = new ArrayList<String>();
        Set<String> lifeNames = new LinkedHashSet<String>(java.util.Arrays.asList(
                "onCreate", "onStart", "onResume", "onPause", "onStop", "onDestroy",
                "onClick", "onReceive", "onBind", "doGet", "doPost", "service", "handleMessage"));
        for (BytecodeRefs r : classes.values()) {
            for (String mk : r.methodNames) {
                int sp = mk.indexOf(' ');
                if (sp <= 0) continue;
                String mn = mk.substring(0, sp);
                String md = mk.substring(sp + 1);
                if (mn.startsWith("<")) continue;
                if ("main".equals(mn) && "([Ljava/lang/String;)V".equals(md))
                    main.add(r.name + "#" + mk);
                else if (lifeNames.contains(mn) && md.startsWith("("))
                    life.add(r.name + "#" + mk);
            }
        }
        Collections.sort(main);
        Collections.sort(life);
        List<String> out = new ArrayList<String>();
        out.addAll(main);
        for (String s : life) {
            if (out.size() >= 400) break;
            out.add(s);
        }
        return out;
    }

    public List<String> entryPoints() {
        return entries;
    }

    public List<Edge> packageEdges() {
        return pkgEdges;
    }

    public List<Edge> classEdges() {
        return classEdges;
    }

    public Set<String> packages() {
        Set<String> s = new TreeSet<String>();
        for (String c : classes.keySet()) s.add(pkgOf(c));
        return s;
    }

    public List<String> classesInPackage(String pkg) {
        List<String> out = new ArrayList<String>();
        for (String c : classes.keySet())
            if (pkgOf(c).equals(pkg)) out.add(c);
        return out;
    }

    public String packageDepsText(String pkg) {
        StringBuilder sb = new StringBuilder();
        sb.append("包: ").append(pkg.isEmpty() ? "(默认包)" : Descriptors.javaName(pkg))
                .append("（").append(classesInPackage(pkg).size()).append(" 个类）\n\n");
        sb.append("依赖的其他包:\n");
        List<Edge> out = new ArrayList<Edge>();
        for (Edge e : pkgEdges) if (e.from.equals(pkg)) out.add(e);
        if (out.isEmpty()) sb.append("  （无）\n");
        for (Edge e : out)
            sb.append("  → ").append(Descriptors.javaName(e.to)).append("   引用 ").append(e.refs)
                    .append(" 次 / 源类 ").append(e.classes).append(" 个\n");
        sb.append("\n被以下包依赖:\n");
        boolean any = false;
        for (Edge e : pkgEdges) {
            if (e.to.equals(pkg)) {
                sb.append("  ← ").append(Descriptors.javaName(e.from)).append("   引用 ").append(e.refs)
                        .append(" 次 / 源类 ").append(e.classes).append(" 个\n");
                any = true;
            }
        }
        if (!any) sb.append("  （无）\n");
        return sb.toString();
    }

    public String classDepText(String cls) {
        BytecodeRefs r = classes.get(cls);
        if (r == null) return "未找到类: " + Descriptors.javaName(cls);
        StringBuilder sb = new StringBuilder();
        sb.append(Descriptors.javaName(cls)).append('\n');
        if (r.superName != null && !"java/lang/Object".equals(r.superName))
            sb.append("父类: ").append(Descriptors.javaName(r.superName)).append('\n');
        if (!r.interfaces.isEmpty()) {
            sb.append("接口: ");
            for (int i = 0; i < r.interfaces.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(Descriptors.javaName(r.interfaces.get(i)));
            }
            sb.append('\n');
        }
        sb.append("\n依赖的类（").append(r.classRefs.size()).append("）:\n");
        List<String> refs = new ArrayList<String>(r.classRefs);
        Collections.sort(refs);
        int n = 0;
        for (String t : refs) {
            if (t.charAt(0) == '[') continue;
            if (n++ >= 500) {
                sb.append("  … 其余省略\n");
                break;
            }
            sb.append(classes.containsKey(t) ? "  → " : "  · ").append(Descriptors.javaName(t))
                    .append(classes.containsKey(t) ? "" : "（外部）").append('\n');
        }
        Set<String> in = classIn.get(cls);
        sb.append("\n被引用的位置（").append(in == null ? 0 : in.size()).append("）:\n");
        if (in == null || in.isEmpty()) sb.append("  （无）\n");
        else {
            int k = 0;
            for (String s : in) {
                if (k++ >= 300) {
                    sb.append("  … 其余省略\n");
                    break;
                }
                sb.append("  ← ").append(Descriptors.javaName(s)).append('\n');
            }
        }
        List<String> callers = callersOfMethods(cls);
        if (!callers.isEmpty()) {
            sb.append("\n被调用的方法（类内统计）:\n");
            for (String c : callers) {
                if (sb.length() > 24000) {
                    sb.append("  … 省略\n");
                    break;
                }
                sb.append("  ").append(displayMethodKey(c)).append('\n');
            }
        }
        return sb.toString();
    }

    private List<String> callersOfMethods(String cls) {
        List<String> out = new ArrayList<String>();
        String prefix = cls + "#";
        for (BytecodeRefs r : classes.values()) {
            for (Map.Entry<String, Set<String>> e : r.methodCalls.entrySet()) {
                for (String callee : e.getValue()) {
                    if (callee.startsWith(prefix)) {
                        out.add(r.name + "#" + e.getKey());
                        break;
                    }
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    public List<String> callersOf(String methodKey) {
        List<String> out = new ArrayList<String>();
        for (BytecodeRefs r : classes.values()) {
            for (Map.Entry<String, Set<String>> e : r.methodCalls.entrySet()) {
                if (e.getValue().contains(methodKey))
                    out.add(r.name + "#" + e.getKey());
            }
        }
        Collections.sort(out);
        return out;
    }

    /** 入口方法调用链（仅归档内方法；外部库调用省略） */
    public String callTree(String entryKey, int maxDepth) {
        int hash = entryKey.indexOf('#');
        if (hash <= 0) return "方法格式应为 类#方法 描述符";
        String owner = entryKey.substring(0, hash);
        BytecodeRefs r = classes.get(owner);
        if (r == null) return "未找到类: " + Descriptors.javaName(owner);
        if (!r.methodNames.contains(entryKey.substring(hash + 1)))
            return "未找到方法: " + displayMethodKey(entryKey);
        StringBuilder sb = new StringBuilder();
        sb.append("调用链（仅显示归档内方法，外部库调用省略）\n\n");
        Set<String> path = new LinkedHashSet<String>();
        path.add(entryKey);
        int[] nodes = {0};
        walk(entryKey, Math.max(1, Math.min(maxDepth, 20)), "", path, sb, nodes);
        if (nodes[0] > 3000) sb.append("\n（节点超过 3000，已截断）\n");
        return sb.toString();
    }

    private void walk(String key, int depth, String indent, Set<String> path, StringBuilder sb, int[] nodes) {
        if (nodes[0]++ > 3000) return;
        int hash = key.indexOf('#');
        if (hash <= 0) return;
        String owner = key.substring(0, hash);
        String mk = key.substring(hash + 1);
        BytecodeRefs r = classes.get(owner);
        Set<String> calls = r == null ? null : r.methodCalls.get(mk);
        sb.append(indent).append(displayMethodKey(key)).append('\n');
        if (calls == null || calls.isEmpty()) {
            sb.append(indent).append("  （无内部调用）\n");
            return;
        }
        boolean anyInternal = false;
        for (String callee : calls) {
            int h = callee.indexOf('#');
            if (h <= 0) continue;
            String co = callee.substring(0, h);
            if (!classes.containsKey(co)) continue; // 外部库
            anyInternal = true;
            String child = callee;
            if (path.contains(child)) {
                sb.append(indent).append("  ").append(displayMethodKey(child)).append("  （循环）\n");
                continue;
            }
            if (depth <= 1) {
                sb.append(indent).append("  ").append(displayMethodKey(child)).append("  （深度限制）\n");
                continue;
            }
            path.add(child);
            walk(child, depth - 1, indent + "  ", path, sb, nodes);
            path.remove(child);
            if (nodes[0] > 3000) return;
        }
        if (!anyInternal)
            sb.append(indent).append("  （仅外部库调用）\n");
    }

    public String report() {
        StringBuilder sb = new StringBuilder();
        sb.append("Claude 大小姐反编译工坊 — 依赖分析\n");
        sb.append("类: ").append(classes.size()).append("    包: ").append(packages().size())
                .append("    内部包依赖边: ").append(pkgEdges.size()).append('\n');
        sb.append("\n入口候选（").append(entries.size()).append("）:\n");
        if (entries.isEmpty()) sb.append("  （未发现 main/Android 生命周期等方法）\n");
        for (int i = 0; i < entries.size() && i < 60; i++)
            sb.append("  ").append(i + 1).append(". ").append(displayMethodKey(entries.get(i))).append('\n');
        if (entries.size() > 60) sb.append("  … 其余 ").append(entries.size() - 60).append(" 个省略\n");
        sb.append("\n内部包依赖（前 300）:\n");
        if (pkgEdges.isEmpty()) sb.append("  （无）\n");
        for (int i = 0; i < pkgEdges.size() && i < 300; i++) {
            Edge e = pkgEdges.get(i);
            sb.append("  ").append(Descriptors.javaName(e.from)).append(" -> ").append(Descriptors.javaName(e.to))
                    .append("  （引用 ").append(e.refs).append("，源类 ").append(e.classes).append("）\n");
        }
        if (pkgEdges.size() > 300) sb.append("  … 其余 ").append(pkgEdges.size() - 300).append(" 条省略\n");
        sb.append("\n外部依赖包（前 30，按引用类数）:\n");
        List<Map.Entry<String, Integer>> ext = new ArrayList<Map.Entry<String, Integer>>(externalPkgs.entrySet());
        Collections.sort(ext, new Comparator<Map.Entry<String, Integer>>() {
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                if (!a.getValue().equals(b.getValue())) return b.getValue() - a.getValue();
                return a.getKey().compareTo(b.getKey());
            }
        });
        for (int i = 0; i < ext.size() && i < 30; i++)
            sb.append("  ").append(Descriptors.javaName(ext.get(i).getKey())).append("  （")
                    .append(ext.get(i).getValue()).append(" 个类引用）\n");
        return sb.toString();
    }

    public String dotPackage() {
        StringBuilder sb = new StringBuilder();
        sb.append("digraph packages {\n  rankdir=LR;\n");
        sb.append("  node [shape=box, style=rounded, fontname=\"Microsoft YaHei\"];\n");
        Set<String> pkgs = new TreeSet<String>();
        for (Edge e : pkgEdges) {
            pkgs.add(e.from);
            pkgs.add(e.to);
        }
        for (String p : pkgs)
            sb.append("  \"").append(dotEsc(p.isEmpty() ? "(默认包)" : Descriptors.javaName(p))).append("\";\n");
        for (Edge e : pkgEdges)
            sb.append("  \"").append(dotEsc(e.from.isEmpty() ? "(默认包)" : Descriptors.javaName(e.from))).append("\" -> \"")
                    .append(dotEsc(e.to.isEmpty() ? "(默认包)" : Descriptors.javaName(e.to))).append("\" [label=\"")
                    .append(e.refs).append("\"];\n");
        sb.append("}\n");
        return sb.toString();
    }

    public String dotClass() {
        StringBuilder sb = new StringBuilder();
        sb.append("digraph classes {\n  rankdir=LR;\n");
        sb.append("  node [shape=box, fontsize=10, fontname=\"Microsoft YaHei\"];\n");
        int n = 0;
        for (Edge e : classEdges) {
            if (n++ >= 4000) break;
            sb.append("  \"").append(dotEsc(Descriptors.javaName(e.from))).append("\" -> \"")
                    .append(dotEsc(Descriptors.javaName(e.to))).append("\";\n");
        }
        sb.append("}\n");
        return sb.toString();
    }

    public static String pkgOf(String internal) {
        int i = internal.lastIndexOf('/');
        return i < 0 ? "" : internal.substring(0, i);
    }

    public static String displayMethodKey(String key) {
        int hash = key.indexOf('#');
        if (hash <= 0) return key;
        String owner = key.substring(0, hash);
        String mk = key.substring(hash + 1);
        int sp = mk.indexOf(' ');
        if (sp <= 0) return Descriptors.javaName(owner) + "." + mk;
        return Descriptors.javaName(owner) + "." + Descriptors.prettyMethod(mk.substring(0, sp), mk.substring(sp + 1));
    }

    private static String dotEsc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

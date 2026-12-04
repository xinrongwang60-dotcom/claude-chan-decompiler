/**
 * NavIndex —— 方法调用跳转与类继承导航索引
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基于 class 字节码的导航索引（v3.7.0 wxr）：
 * 复用 {@link DependencyAnalyzer} / {@link BytecodeRefs}，为「方法调用跳转」
 * 「类继承导航」提供查询能力。常驻于 MainFrame，按 Project 实例创建，惰性扫描、一次构建。
 * 不依赖反编译是否完成——字节码解析即可给出调用/继承关系，行号再从 java 文本补。
 */
public final class NavIndex {
    /** 一条导航结果 */
    public static final class Target {
        /** class / method / caller / callee / super / iface / subclass / impl */
        public final String kind;
        /** 类内部名 a/b/C */
        public final String internal;
        /** 方法签名 "name desc"，类级为 null */
        public final String sig;
        /** 显示文本 */
        public final String display;

        Target(String kind, String internal, String sig, String display) {
            this.kind = kind;
            this.internal = internal;
            this.sig = sig;
            this.display = display;
        }

        /** 目标对应的反编译 java 相对路径（内部类映射到外部类） */
        public String javaRel() {
            String classRel = Project.outerRel(internal + ".class");
            return classRel.substring(0, classRel.length() - 6) + ".java";
        }
    }

    private final Project project;
    private volatile DependencyAnalyzer analyzer;
    private volatile boolean built;
    private volatile String error;

    public NavIndex(Project project) {
        this.project = project;
    }

    /** 项目切换后调用，强制下次重建 */
    public synchronized void invalidate() {
        built = false;
        analyzer = null;
        error = null;
    }

    public synchronized String error() {
        return error;
    }

    /** 惰性获取底层分析器；扫描失败返回 null 并写入 error */
    public synchronized DependencyAnalyzer analyzer() {
        if (!built) {
            built = true;
            try {
                analyzer = DependencyAnalyzer.scanProject(project);
                error = null;
            } catch (IOException e) {
                analyzer = null;
                error = e.getMessage() == null ? "无法扫描 class" : e.getMessage();
            }
        }
        return analyzer;
    }

    public synchronized boolean ready() {
        return analyzer() != null;
    }

    /** java 相对路径 → 类内部名（内部类归到外部类） */
    public static String internalOfJavaRel(String javaRel) {
        if (javaRel == null || !javaRel.endsWith(".java")) return null;
        String s = javaRel.substring(0, javaRel.length() - 5);
        int dollar = s.indexOf('$');
        if (dollar > 0) s = s.substring(0, dollar);
        return s.replace('\\', '/');
    }

    /** 找所有声明了指定方法名的方法（同包/同类优先） */
    public List<Target> findMethods(String name, String preferInternal) {
        List<Target> out = new ArrayList<Target>();
        DependencyAnalyzer da = analyzer();
        if (da == null || name == null || name.isEmpty()) return out;
        for (Map.Entry<String, BytecodeRefs> e : da.classes.entrySet()) {
            BytecodeRefs r = e.getValue();
            for (String mk : r.methodNames) {
                int sp = mk.indexOf(' ');
                if (sp <= 0) continue;
                if (!name.equals(mk.substring(0, sp))) continue;
                out.add(new Target("method", r.name, mk,
                        DependencyAnalyzer.displayMethodKey(r.name + "#" + mk)));
            }
        }
        sortByPrefer(out, preferInternal);
        return out;
    }

    /** 找所有简单类名匹配的类 */
    public List<Target> findClasses(String name, String preferInternal) {
        List<Target> out = new ArrayList<Target>();
        DependencyAnalyzer da = analyzer();
        if (da == null || name == null || name.isEmpty()) return out;
        for (String internal : da.classes.keySet()) {
            String simple = simpleName(internal);
            if (!name.equals(simple) && !name.equals(internal)) continue;
            out.add(new Target("class", internal, null, Descriptors.javaName(internal)));
        }
        sortByPrefer(out, preferInternal);
        return out;
    }

    /** 某方法的调用者（谁调用了它） */
    public List<Target> callersOf(String internal, String sig) {
        List<Target> out = new ArrayList<Target>();
        DependencyAnalyzer da = analyzer();
        if (da == null || internal == null || sig == null) return out;
        for (String key : da.callersOf(internal + "#" + sig)) {
            int hash = key.indexOf('#');
            if (hash <= 0) continue;
            String owner = key.substring(0, hash);
            String rest = key.substring(hash + 1);
            out.add(new Target("caller", owner, rest, DependencyAnalyzer.displayMethodKey(key)));
        }
        return out;
    }

    /** 某方法调用了谁（仅归档内方法，外部库调用省略） */
    public List<Target> calleesOf(String internal, String sig) {
        List<Target> out = new ArrayList<Target>();
        DependencyAnalyzer da = analyzer();
        if (da == null || internal == null || sig == null) return out;
        BytecodeRefs r = da.classes.get(internal);
        if (r == null) return out;
        Set<String> calls = r.methodCalls.get(sig);
        if (calls == null) return out;
        for (String callee : calls) {
            int hash = callee.indexOf('#');
            if (hash <= 0) continue;
            String owner = callee.substring(0, hash);
            if (!da.classes.containsKey(owner)) continue;
            String rest = callee.substring(hash + 1);
            out.add(new Target("callee", owner, rest, DependencyAnalyzer.displayMethodKey(callee)));
        }
        return out;
    }

    /** 继承层级：父类链 + 接口 + 子类 + 实现类（全部为归档内类） */
    public List<Target> hierarchy(String internal) {
        List<Target> out = new ArrayList<Target>();
        DependencyAnalyzer da = analyzer();
        if (da == null || internal == null) return out;
        BytecodeRefs me = da.classes.get(internal);
        if (me == null) return out;
        LinkedHashSet<String> seen = new LinkedHashSet<String>();

        // 父类链
        String sup = me.superName;
        int guard = 0;
        while (sup != null && !"java/lang/Object".equals(sup) && guard++ < 32 && seen.add(sup)) {
            out.add(new Target("super", sup, null, Descriptors.javaName(sup)));
            BytecodeRefs sr = da.classes.get(sup);
            sup = sr == null ? null : sr.superName;
        }
        // 直接实现/继承的接口
        for (String iface : me.interfaces) {
            if ("java/lang/Object".equals(iface)) continue;
            out.add(new Target("iface", iface, null, Descriptors.javaName(iface)));
        }
        // 子类 / 实现类
        for (Map.Entry<String, BytecodeRefs> e : da.classes.entrySet()) {
            BytecodeRefs r = e.getValue();
            if (r.name.equals(internal)) continue;
            if (internal.equals(r.superName)) {
                out.add(new Target("subclass", r.name, null, Descriptors.javaName(r.name)));
            } else if (r.interfaces.contains(internal)) {
                out.add(new Target("impl", r.name, null, Descriptors.javaName(r.name)));
            }
        }
        return out;
    }

    /** 某个 javaRel 是否属于当前工程（已在索引内） */
    public boolean hasClass(String internal) {
        DependencyAnalyzer da = analyzer();
        return da != null && internal != null && da.classes.containsKey(internal);
    }

    /**
     * 从反编译 java 文本定位方法声明行（1 起；0=未找到）。
     * 只认「形如声明」的行，排除 `obj.foo(`、`return foo(` 等调用行。
     */
    public static int methodLine(File javaFile, String methodName) {
        if (javaFile == null || !javaFile.isFile() || methodName == null) return 0;
        String text = TextLoader.readText(javaFile, 16L * 1024 * 1024);
        if (text == null) return 0;
        String[] lines = text.split("\n");
        String needle = methodName + "(";
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            int p = t.indexOf(needle);
            if (p < 0) continue;
            String before = t.substring(0, p).trim();
            // 调用行特征：方法名前带 . / new / return / = 赋值 / 已出现代码块 { }
            if (before.endsWith(".") || before.endsWith("new")) continue;
            if (before.startsWith("return ") || before.contains("return ")) continue;
            if (before.contains("{") || before.contains("}") || before.contains("=")) continue;
            if (before.startsWith("if ") || before.startsWith("for ") || before.startsWith("while ")) continue;
            // 命中即声明行（含单行方法体 bar() { ... } 以 } 结尾的情况）
            return i + 1;
        }
        return 0;
    }

    private static String simpleName(String internal) {
        int i = internal.lastIndexOf('/');
        String s = i < 0 ? internal : internal.substring(i + 1);
        int d = s.indexOf('$');
        return d > 0 ? s.substring(0, d) : s;
    }

    private static void sortByPrefer(List<Target> out, final String prefer) {
        if (prefer == null || prefer.isEmpty()) return;
        final String pkg = DependencyAnalyzer.pkgOf(prefer);
        Collections.sort(out, new Comparator<Target>() {
            public int compare(Target a, Target b) {
                boolean pa = a.internal.equals(prefer);
                boolean pb = b.internal.equals(prefer);
                if (pa != pb) return pa ? -1 : 1;
                boolean sa = DependencyAnalyzer.pkgOf(a.internal).equals(pkg);
                boolean sb = DependencyAnalyzer.pkgOf(b.internal).equals(pkg);
                if (sa != sb) return sa ? -1 : 1;
                return a.display.compareToIgnoreCase(b.display);
            }
        });
    }
}

package cn.wxr.decompiler.core;

import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.EngineLog;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** 无界面命令行：反编译批处理 / 版本对比 / 依赖分析 / Gradle 导出（可进 CI） */
public final class Cli {
    private Cli() {
    }

    public static boolean handles(String[] args) {
        for (String a : args) {
            if ("--decompile".equals(a) || "--diff".equals(a) || "--deps".equals(a)
                    || "--gradle".equals(a) || "--list".equals(a) || "--search".equals(a)
                    || "--source".equals(a)
                    || "--help".equals(a) || "-h".equals(a)
                    || "--version".equals(a)) return true;
        }
        return false;
    }

    public static int run(String[] args) {
        String cmd = null;
        String out = null;
        String engineName = null;
        String entry = "";
        String filter = null;
        int depth = 4;
        int limit = 200;
        int typeFilter = 0;
        boolean regex = false;
        boolean ignoreCase = true;
        List<String> pos = new ArrayList<String>();
        try {
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                if ("--decompile".equals(a) || "--diff".equals(a) || "--deps".equals(a)
                        || "--gradle".equals(a) || "--list".equals(a) || "--search".equals(a)
                        || "--source".equals(a)) {
                    cmd = a;
                } else if ("-o".equals(a) || "--out".equals(a)) {
                    out = need(args, ++i, a);
                } else if ("--engine".equals(a)) {
                    engineName = need(args, ++i, a);
                } else if ("--entry".equals(a)) {
                    entry = need(args, ++i, a);
                } else if ("--depth".equals(a)) {
                    depth = Integer.parseInt(need(args, ++i, a));
                } else if ("--filter".equals(a)) {
                    filter = need(args, ++i, a);
                } else if ("--limit".equals(a)) {
                    limit = Integer.parseInt(need(args, ++i, a));
                } else if ("--type".equals(a)) {
                    typeFilter = Integer.parseInt(need(args, ++i, a));
                } else if ("--regex".equals(a)) {
                    regex = true;
                } else if ("--case".equals(a)) {
                    ignoreCase = false;
                } else if ("--help".equals(a) || "-h".equals(a)) {
                    usage();
                    return 0;
                } else if ("--version".equals(a)) {
                    System.out.println(Config.APP_NAME + " v" + Config.VERSION);
                    return 0;
                } else {
                    pos.add(a);
                }
            }
            if (cmd == null) {
                usage();
                return 1;
            }
            if ("--decompile".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                File input = new File(pos.get(0));
                File outDir = out == null ? new File(input.getAbsolutePath() + "-src") : new File(out);
                return decompile(input, outDir, engineName);
            }
            if ("--diff".equals(cmd)) {
                if (pos.size() < 2) return fail("--diff 需要两个输入文件");
                return diff(new File(pos.get(0)), new File(pos.get(1)), out);
            }
            if ("--deps".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                return deps(new File(pos.get(0)), out, entry, depth);
            }
            if ("--gradle".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                File input = new File(pos.get(0));
                File outDir = out == null ? new File(input.getAbsolutePath() + "-gradle") : new File(out);
                return gradle(input, outDir, engineName);
            }
            if ("--list".equals(cmd)) {
                if (pos.size() < 1) return fail("缺少输入文件");
                File input = new File(pos.get(0));
                String f = filter != null ? filter : (pos.size() >= 2 ? pos.get(1) : null);
                return list(input, f, limit, out);
            }
            if ("--search".equals(cmd)) {
                if (pos.size() < 2) return fail("--search 需要 <输入文件> <关键字>");
                return search(new File(pos.get(0)), pos.get(1), regex, ignoreCase, typeFilter, limit, out);
            }
            if ("--source".equals(cmd)) {
                if (pos.size() < 2) return fail("--source 需要 <输入文件> <类名/路径>");
                return source(new File(pos.get(0)), pos.get(1), engineName, limit, out);
            }
        } catch (NumberFormatException e) {
            return fail("--depth/--limit/--type 必须是数字");
        }
        usage();
        return 1;
    }

    private static String need(String[] args, int i, String opt) {
        if (i >= args.length) throw new IllegalArgumentException("参数 " + opt + " 缺少值");
        return args[i];
    }

    private static int fail(String msg) {
        System.err.println("FAIL: " + msg);
        usage();
        return 2;
    }

    public static int decompile(File input, File outDir, String engineName) {
        if (!input.exists()) return fail("输入不存在: " + input.getAbsolutePath());
        Engine engine = pick(engineName);
        if (!engine.available()) return fail(engine.unavailableReason());
        try {
            System.out.println("反编译: " + input.getAbsolutePath());
            System.out.println("引擎: " + engine.name());
            Project p = Project.open(input, engine);
            if (p.singleFile || p.classCount() == 0)
                return fail("输入中没有 class（支持 class/jar/war/zip/apk/dex/目录）");
            p.ensureFullDecompiled(log());
            int n = IoUtil.copyJavaFiltered(p.decompiledDir, outDir, "");
            System.out.println("DECOMPILE_OK files=" + n + " classes=" + p.classCount()
                    + " engine=" + engine.name() + " -> " + outDir.getAbsolutePath());
            return 0;
        } catch (Exception e) {
            System.err.println("DECOMPILE_FAIL " + e.getMessage());
            return 2;
        }
    }

    public static int diff(File a, File b, String outPath) {
        try {
            System.out.println("对比 A: " + a.getAbsolutePath());
            System.out.println("对比 B: " + b.getAbsolutePath());
            VersionDiff.Result r = VersionDiff.compare(a, b);
            String report = r.report();
            if (outPath != null) {
                write(new File(outPath), report);
                System.out.println("DIFF_OK " + r.summary() + " -> " + outPath);
            } else {
                System.out.print(report);
                System.out.println("\nDIFF_OK " + r.summary());
            }
            return 0;
        } catch (Exception e) {
            System.err.println("DIFF_FAIL " + e.getMessage());
            return 2;
        }
    }

    public static int deps(File input, String outPath, String entry, int depth) {
        if (!input.exists()) return fail("输入不存在: " + input.getAbsolutePath());
        try {
            Project p = Project.open(input, null);
            DependencyAnalyzer da = DependencyAnalyzer.scanProject(p);
            String text;
            if (entry != null && !entry.isEmpty()) text = da.callTree(entry, depth);
            else text = da.report();
            if (outPath != null) {
                write(new File(outPath), text);
                System.out.println("DEPS_OK classes=" + da.classes.size()
                        + " packages=" + da.packages().size() + " -> " + outPath);
            } else {
                System.out.print(text);
                System.out.println("\nDEPS_OK classes=" + da.classes.size()
                        + " packages=" + da.packages().size());
            }
            return 0;
        } catch (Exception e) {
            System.err.println("DEPS_FAIL " + e.getMessage());
            return 2;
        }
    }

    public static int gradle(File input, File outDir, String engineName) {
        if (!input.exists()) return fail("输入不存在: " + input.getAbsolutePath());
        Engine engine = pick(engineName);
        if (!engine.available()) return fail(engine.unavailableReason());
        try {
            Project p = Project.open(input, engine);
            GradleExporter.Result r = GradleExporter.export(p, outDir, log());
            System.out.println("GRADLE_OK type=" + (r.android ? "android" : "java")
                    + " java=" + r.javaFiles + " res=" + r.resFiles
                    + " deps=" + r.deps.size() + " -> " + r.root.getAbsolutePath());
            return 0;
        } catch (Exception e) {
            System.err.println("GRADLE_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 列出包内条目：--list <输入> [--filter 子串] [--limit n] [-o 文件] */
    public static int list(File input, String filter, int limit, String outPath) {
        if (!input.exists() && !input.isDirectory())
            return fail("输入不存在: " + input.getAbsolutePath());
        try {
            Project p = Project.open(input, null);
            List<String> all = p.relFiles();
            List<String> shown = new ArrayList<String>();
            String f = filter == null ? "" : filter.toLowerCase();
            int ftype = 0;
            for (String rel : all) {
                String low = rel.toLowerCase();
                if (low.endsWith(".class")) ftype++;
                if (!f.isEmpty() && !low.contains(f)) continue;
                shown.add(rel);
            }
            int total = shown.size();
            boolean truncated = total > limit;
            StringBuilder sb = new StringBuilder();
            sb.append("LIST_OK input=").append(input.getName())
              .append(" entries=").append(total)
              .append(" classes=").append(ftype);
            if (p.singleFile) sb.append(" mode=plain-file");
            if (truncated) sb.append(" (已截断，显示前 ").append(limit).append(" 条，可加大 --limit)");
            sb.append('\n');
            int n = Math.min(total, limit);
            for (int i = 0; i < n; i++)
                sb.append(shown.get(i)).append('\n');
            emit(sb.toString(), outPath, "LIST_FAIL");
            return 0;
        } catch (Exception e) {
            System.err.println("LIST_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 全文搜索反编译源码：--search <输入> <关键字> [--regex] [--case] [--type 0-5] [--limit n] [-o 文件] */
    public static int search(File input, String keyword, boolean regex, boolean ignoreCase,
                             int typeFilter, int limit, String outPath) {
        if (!input.exists() && !input.isDirectory())
            return fail("输入不存在: " + input.getAbsolutePath());
        Engine engine = pick(null);
        if (!engine.available()) return fail(engine.unavailableReason());
        try {
            Project p = Project.open(input, engine);
            List<SearchHit> hits = p.search(keyword, ignoreCase, regex, typeFilter, log(), null);
            int total = hits.size();
            int n = Math.min(total, Math.max(1, limit));
            StringBuilder sb = new StringBuilder();
            sb.append("SEARCH_OK keyword=").append(keyword)
              .append(" hits=").append(total);
            if (total > n) sb.append(" (已截断，显示前 ").append(n).append(" 条，可加大 --limit)");
            sb.append('\n');
            for (int i = 0; i < n; i++) {
                SearchHit h = hits.get(i);
                sb.append(h.javaRel).append(':').append(h.line);
                if (h.tag != null && !h.tag.isEmpty()) sb.append(" [").append(h.tag).append(']');
                sb.append(": ").append(h.text).append('\n');
            }
            emit(sb.toString(), outPath, "SEARCH_FAIL");
            return 0;
        } catch (Exception e) {
            System.err.println("SEARCH_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 输出单个类反编译源码：--source <输入> <类> [--engine x] [--limit 行数] [-o 文件] */
    public static int source(File input, String cls, String engineName, int maxLines, String outPath) {
        if (!input.exists() && !input.isDirectory())
            return fail("输入不存在: " + input.getAbsolutePath());
        Engine engine = pick(engineName);
        if (!engine.available()) return fail(engine.unavailableReason());
        try {
            Project p = Project.open(input, engine);
            if (p.singleFile)
                return printPlainFile(input, maxLines, outPath);
            String rel = resolveClass(p, cls);
            if (rel == null)
                return fail("找不到类: " + cls + "（可用 --search 或 --filter 先确认）");
            StringBuilder msg = new StringBuilder();
            File java = p.ensureDecompiled(rel, msg);
            if (java == null) return fail(msg.toString());
            return printFile(java, maxLines, outPath,
                    "SOURCE_OK class=" + rel.substring(0, rel.length() - 6).replace('/', '.')
                            + " engine=" + engine.name());
        } catch (Exception e) {
            System.err.println("SOURCE_FAIL " + e.getMessage());
            return 2;
        }
    }

    /** 类名解析：支持 com/foo/Bar.class、com.foo.Bar、Bar（简单名兜底），含内部类归并 */
    private static String resolveClass(Project p, String cls) {
        String c = cls.trim().replace('.', '/').replace('\\', '/');
        if (!c.endsWith(".class")) c = c + ".class";
        for (String rel : p.classRels())
            if (rel.equalsIgnoreCase(c)) return rel;
        for (String rel : p.classRels())
            if (rel.toLowerCase().endsWith("/" + c.toLowerCase())) return rel;
        // 简单名兜底（精确），再前缀匹配
        String simple = c.substring(c.lastIndexOf('/') + 1);
        List<String> exact = new ArrayList<String>();
        List<String> prefix = new ArrayList<String>();
        for (String rel : p.classRels()) {
            String s = rel.substring(rel.lastIndexOf('/') + 1);
            if (s.equalsIgnoreCase(simple)) exact.add(rel);
            else if (s.toLowerCase().startsWith(simple.toLowerCase() + "$")) prefix.add(rel);
        }
        if (exact.size() == 1) return exact.get(0);
        if (exact.isEmpty() && prefix.size() == 1) return prefix.get(0);
        if (exact.size() > 1) {
            System.err.println("FAIL: 存在 " + exact.size() + " 个同名类，请用完整包路径:");
            for (String r : exact) System.err.println("  " + r);
        }
        return null;
    }

    private static int printPlainFile(File f, int maxLines, String outPath) throws Exception {
        return printFile(f, maxLines, outPath, "SOURCE_OK plain=" + f.getName());
    }

    private static int printFile(File f, int maxLines, String outPath, String header)
            throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append(header).append(" file=").append(f.getAbsolutePath()).append('\n');
        InputStream in = new FileInputStream(f);
        java.util.Scanner sc = new java.util.Scanner(in, "UTF-8");
        int shown = 0;
        try {
            while (sc.hasNextLine()) {
                if (shown >= maxLines) {
                    sb.append("… (输出已截断到 ").append(maxLines).append(" 行，可加大 --limit)\n");
                    break;
                }
                sb.append(sc.nextLine()).append('\n');
                shown++;
            }
        } finally {
            sc.close();
        }
        emit(sb.toString(), outPath, "SOURCE_FAIL");
        return 0;
    }

    /** 输出到文件（-o）或 stdout；stdout 侧超长时给出 -o 提示 */
    private static void emit(String text, String outPath, String failTag) {
        if (outPath != null) {
            try {
                write(new File(outPath), text);
                System.out.println(failTag.replace("FAIL", "OK") + " -> " + outPath);
            } catch (Exception e) {
                System.err.println(failTag + " 写文件失败: " + e.getMessage());
            }
        } else {
            System.out.print(text);
        }
    }

    private static Engine pick(String name) {
        if ("cfr".equalsIgnoreCase(name)) return new CfrEngine();
        if ("jadx".equalsIgnoreCase(name)) return new JadxEngine();
        if ("fernflower".equalsIgnoreCase(name)) return new FernflowerEngine();
        Engine f = new FernflowerEngine();
        if (f.available()) return f;
        Engine c = new CfrEngine();
        if (c.available()) return c;
        Engine j = new JadxEngine();
        if (j.available()) return j;
        return f;
    }

    private static EngineLog log() {
        return new EngineLog() {
            public void info(String m) {
                if (m != null && !m.isEmpty()) System.out.println("  [engine] " + m);
            }
        };
    }

    private static void write(File f, String text) throws Exception {
        File parent = f.getAbsoluteFile().getParentFile();
        if (parent != null) parent.mkdirs();
        Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
        try {
            w.write(text);
        } finally {
            w.close();
        }
    }

    public static void usage() {
        System.out.println(Config.APP_NAME + " v" + Config.VERSION + " 命令行");
        System.out.println("用法:");
        System.out.println("  --decompile <输入> -o <输出目录> [--engine fernflower|cfr|jadx]");
        System.out.println("      整包反编译（jar/war/ear/zip/apk/dex/class/目录），按包结构输出 .java");
        System.out.println("  --diff <A> <B> [-o 报告.txt]");
        System.out.println("      对比两个 jar/apk/class/目录：新增/删除类、方法/字段签名、字符串差异");
        System.out.println("  --deps <输入> [-o 报告.txt] [--entry <类#方法 描述符>] [--depth 4]");
        System.out.println("      依赖分析：包依赖、类引用、入口方法调用链");
        System.out.println("  --gradle <输入> -o <输出目录> [--engine fernflower|cfr|jadx]");
        System.out.println("      导出 Gradle 工程骨架（普通 Java / Android，自动推断常见依赖）");
        System.out.println("  --list <输入> [--filter 子串] [--limit n] [-o 文件]");
        System.out.println("      列出包内条目（文件树），可按子串过滤——AI 探路用");
        System.out.println("  --search <输入> <关键字> [--regex] [--case] [--type 0全部|1类|2方法|3字段|4字符串|5注释] [--limit n] [-o 文件]");
        System.out.println("      反编译源码全文搜索（首次搜索会先全量反编译）");
        System.out.println("  --source <输入> <类名/路径> [--engine fernflower|cfr|jadx] [--limit 行数] [-o 文件]");
        System.out.println("      单类反编译直接输出源码（支持 com.foo.Bar / com/foo/Bar.class / 简单名）");
        System.out.println("  --version / --help");
    }
}

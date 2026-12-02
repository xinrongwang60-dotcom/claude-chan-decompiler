package cn.wxr.decompiler.core;

import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.EngineLog;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;

import java.io.File;
import java.io.FileOutputStream;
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
                    || "--gradle".equals(a) || "--help".equals(a) || "-h".equals(a)
                    || "--version".equals(a)) return true;
        }
        return false;
    }

    public static int run(String[] args) {
        String cmd = null;
        String out = null;
        String engineName = null;
        String entry = "";
        int depth = 4;
        List<String> pos = new ArrayList<String>();
        try {
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                if ("--decompile".equals(a) || "--diff".equals(a) || "--deps".equals(a)
                        || "--gradle".equals(a)) {
                    cmd = a;
                } else if ("-o".equals(a) || "--out".equals(a)) {
                    out = need(args, ++i, a);
                } else if ("--engine".equals(a)) {
                    engineName = need(args, ++i, a);
                } else if ("--entry".equals(a)) {
                    entry = need(args, ++i, a);
                } else if ("--depth".equals(a)) {
                    depth = Integer.parseInt(need(args, ++i, a));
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
        } catch (NumberFormatException e) {
            return fail("--depth 必须是数字");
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
        System.out.println("  --version / --help");
    }
}

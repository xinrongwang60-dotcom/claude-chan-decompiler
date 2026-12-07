/**
 * QualityBench —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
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
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * 三引擎质量对拍：同一输入分别用 Fernflower / CFR / jadx 反编译，
 * 再用 javac 编译回来，统计可编译率（错误数）、文件数、耗时——给引擎选型提供依据。
 */
public final class QualityBench {
    private QualityBench() {
    }

    public static final class EngineStat {
        public final String engine;
        public int javaFiles;
        public int errorCount;
        public long decompileMs;
        public long compileMs;
        public boolean decompileOk;
        public boolean compileOk;
        public final List<String> sampleErrors = new ArrayList<String>();
        public String note = "";

        EngineStat(String engine) {
            this.engine = engine;
        }
    }

    public static final class Report {
        public final List<EngineStat> stats = new ArrayList<EngineStat>();
        public final File input;

        Report(File input) {
            this.input = input;
        }

        /** 是否有任何引擎真的产出了 .java —— v3.9.0 用于判定“对拍是否真的跑起来了” */
        public boolean anyProduced() {
            for (EngineStat s : stats) {
                if (s.javaFiles > 0) return true;
            }
            return false;
        }

        /** 是否有任何引擎可用（全不可用 = 环境问题，不是对拍结论） */
        public boolean anyAvailable() {
            for (EngineStat s : stats) {
                if (s.note.isEmpty() || !s.note.contains("未找到")) return true;
            }
            return false;
        }

        public String report() {
            StringBuilder sb = new StringBuilder();
            sb.append("引擎质量对拍: ").append(input.getName()).append('\n');
            sb.append(String.format("%-12s %8s %8s %10s %10s %6s%n",
                    "引擎", "java数", "错误数", "反编译ms", "回编译ms", "编译"));
            for (EngineStat s : stats) {
                sb.append(String.format("%-12s %8d %8d %10d %10d %6s%n",
                        s.engine, s.javaFiles, s.errorCount, s.decompileMs, s.compileMs,
                        s.compileOk ? "通过" : (s.decompileOk ? "失败" : "-")));
                if (!s.note.isEmpty()) sb.append("  注: ").append(s.note).append('\n');
                for (String e : s.sampleErrors)
                    sb.append("    ").append(e).append('\n');
            }
            sb.append('\n');
            sb.append("说明：反编译产物引用原包中缺失的类/方法也会报错，错误数请在引擎之间相对比较；");
            sb.append("编译“通过”= javac 零错误退出。\n");
            return sb.toString();
        }
    }

    public static Report run(File input, EngineLog log) throws Exception {
        Report rep = new Report(input);
        List<Engine> engines = new ArrayList<Engine>();
        engines.add(new FernflowerEngine());
        engines.add(new CfrEngine());
        engines.add(new JadxEngine());
        File root = new File(System.getProperty("java.io.tmpdir"),
                "claudechan-bench-" + Long.toHexString(System.currentTimeMillis()));
        if (!root.mkdirs()) throw new Exception("无法创建基准目录 " + root);
        try {
            for (Engine e : engines) {
                EngineStat s = new EngineStat(e.name());
                rep.stats.add(s);
                if (!e.available()) {
                    s.note = e.unavailableReason();
                    continue;
                }
                try {
                    // v3.9.0 wxr：临时目录名改用 ASCII slug，不能用 e.name()。
                    // e.name() 是展示名（如「CFR 0.152（备用）」），带空格与全角括号，
                    // 既不适合当路径，又会让下游 javac 的 argfile 解析踩字符集坑。
                    String slug = slug(e.name());
                    File srcDir = new File(root, slug + "-src");
                    File clsDir = new File(root, slug + "-classes");
                    if (!clsDir.mkdirs()) throw new Exception("无法创建编译输出目录");
                    long t0 = System.currentTimeMillis();
                    Project p = Project.open(input, e);
                    p.ensureFullDecompiled(log);
                    IoUtil.copyJavaFiltered(p.decompiledDir, srcDir, "");
                    s.javaFiles = countJava(srcDir);
                    s.decompileOk = s.javaFiles > 0;
                    s.decompileMs = System.currentTimeMillis() - t0;
                    if (s.javaFiles == 0) {
                        s.note = "反编译未产出 .java";
                        continue;
                    }
                    // javac 编译回 classpath（解包目录 + 嵌套 jar），产物上限 2000 文件
                    long t1 = System.currentTimeMillis();
                    String cp = Recompiler.buildClasspath(p);
                    int[] err = new int[1];
                    s.compileOk = javacCompile(srcDir, clsDir, cp, 2000, s.sampleErrors, err);
                    s.errorCount = err[0];
                    s.compileMs = System.currentTimeMillis() - t1;
                } catch (Exception ex) {
                    s.note = "失败: " + ex.getMessage();
                }
            }
        } finally {
            IoUtil.deleteDir(root);
        }
        return rep;
    }

    /** 取 f 相对 base 的路径（统一正斜杠；javac 两种斜杠都认） */
    private static String relativize(File base, File f) {
        String b = base.getAbsolutePath().replace('\\', '/');
        String p = f.getAbsolutePath().replace('\\', '/');
        if (!b.endsWith("/")) b = b + "/";
        if (p.startsWith(b)) return p.substring(b.length());
        return p;
    }

    /** 引擎展示名 → 安全的 ASCII 目录名（fernflower / cfr / jadx，未知则 engineN） */
    private static String slug(String displayName) {
        String n = displayName == null ? "" : displayName.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("fernflower")) return "fernflower";
        if (n.contains("cfr")) return "cfr";
        if (n.contains("jadx")) return "jadx";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n.length() && sb.length() < 16; i++) {
            char ch = n.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) sb.append(ch);
        }
        return sb.length() == 0 ? "engine" : sb.toString();
    }

    private static int countJava(File dir) {        List<File> out = new ArrayList<File>();
        collectJava(dir, out, 0);
        return out.size();
    }

    private static void collectJava(File dir, List<File> out, int depth) {
        if (dir == null || depth > 12) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collectJava(f, out, depth + 1);
            else if (f.getName().endsWith(".java") && out.size() < 100000) out.add(f);
        }
    }

    /** javac 全量编译；返回是否零错误退出；错误行写入 sampleErrors（≤20 条），总数写入 err[0] */
    static boolean javacCompile(File srcDir, File outDir, String cp, int capFiles,
                                List<String> sampleErrors, int[] errCount) throws Exception {
        File javac = Recompiler.findJavac();
        if (javac == null) {
            sampleErrors.add("未找到 javac，无法回编译（设 CLAUDECHAN_JAVAC 或选含 javac 的 JDK）");
            errCount[0] = -1;
            return false;
        }
        List<File> javas = new ArrayList<File>();
        collectJava(srcDir, javas, 0);
        if (javas.size() > capFiles) javas = javas.subList(0, capFiles);
        File work = srcDir.getParentFile();
        File argfile = new File(work, "bench-sources.txt");
        Writer w = new OutputStreamWriter(new FileOutputStream(argfile), IoUtil.childProcessCharset());
        try {
            // v3.9.0 wxr：argfile 里写「相对 srcDir 的路径」，不写绝对路径。
            //
            // 踩过的坑：javac 子进程解析 @argfile 用的是它自己的默认字符集（Windows 上是 GBK），
            // 而本进程通常被 -Dfile.encoding=UTF-8 启动，Charset.defaultCharset() = UTF-8，
            // 于是含中文/全角字符的绝对路径在 argfile 里被写成 UTF-8、被读成 GBK → 乱码
            // → javac 报「找不到文件」或「发生输入/输出错误」，回编译率被误判成 0。
            // 改成相对路径后 argfile 内容只剩 ASCII 类名，与字符集彻底解耦；
            // 子进程的工作目录下面会设成 srcDir，相对路径才解得开。
            for (File f : javas) {
                String rel = relativize(srcDir, f);
                w.write("\"" + rel + "\"" + System.lineSeparator());
            }
        } finally {
            w.close();
        }
        List<String> cmd = new ArrayList<String>();
        cmd.add(javac.getAbsolutePath());
        cmd.add("-encoding");
        cmd.add("UTF-8");
        cmd.add("-nowarn");
        cmd.add("-g");
        // wxr 2026-12-04: 与热修补同款——统一瞄准 Java 8，可编译率统计更贴近原 jar 字节码
        Recompiler.addTarget8Args(cmd, javac);
        if (cp.length() > 0) {
            cmd.add("-cp");
            cmd.add(cp);
        }
        cmd.add("-d");
        cmd.add(outDir.getAbsolutePath());
        cmd.add("@" + argfile.getAbsolutePath());
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        // v3.9.0 wxr：工作目录设成 srcDir，argfile 里的相对路径才解得开
        pb.directory(srcDir);
        Process proc = pb.start();
        StringBuilder out = new StringBuilder();
        // v3.9.0 wxr：按子进程真实字符集读 javac 输出，否则中文错误行全是乱码、
        // 一条都匹配不到，"错误数"永远显示 0。详见 IoUtil.childProcessCharset。
        java.io.Reader r = new java.io.InputStreamReader(proc.getInputStream(), IoUtil.childProcessCharset());
        try {
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) out.append(buf, 0, n);
        } finally {
            r.close();
        }
        proc.waitFor();
        int errors = 0;
        for (String line : out.toString().split("\r?\n")) {
            if (line.contains("error:") || (line.contains("错误") && !line.contains("个错误"))) {
                errors++;
                if (sampleErrors.size() < 20)
                    sampleErrors.add(line.length() > 160 ? line.substring(0, 160) + "…" : line);
            }
        }
        // v3.9.0 wxr：-Dcc.bench.debug=1 时把完整命令与 javac 原始输出落盘。
        // 起因：回编译只报「发生输入/输出错误。」一行，看不出是参数问题还是环境问题，
        // 排查时没有原始输出等于摸黑。生产路径默认不写任何东西。
        if ((errors > 0 || proc.exitValue() != 0) && System.getProperty("cc.bench.debug") != null) {
            try {
                File dbg = new File(System.getProperty("java.io.tmpdir"), "claudechan-bench-debug.txt");
                Writer dw = new OutputStreamWriter(new FileOutputStream(dbg), Charset.forName("UTF-8"));
                dw.write("CMD: " + cmd + "\n\n");
                dw.write("EXIT: " + proc.exitValue() + "\n\n");
                dw.write(out.toString());
                dw.close();
                sampleErrors.add("调试输出已写入: " + dbg.getAbsolutePath());
            } catch (Exception ignored) {
            }
        }
        errCount[0] = errors;
        return proc.exitValue() == 0 && errors == 0;
    }
}

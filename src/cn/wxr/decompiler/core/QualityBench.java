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
                    File srcDir = new File(root, e.name() + "-src");
                    File clsDir = new File(root, e.name() + "-classes");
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

    private static int countJava(File dir) {
        List<File> out = new ArrayList<File>();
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
        Writer w = new OutputStreamWriter(new FileOutputStream(argfile), Charset.defaultCharset());
        try {
            // argfile 中反斜杠是转义符，一律用正斜杠路径
            for (File f : javas)
                w.write("\"" + f.getAbsolutePath().replace('\\', '/') + "\"" + System.lineSeparator());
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
        pb.directory(work);
        Process proc = pb.start();
        StringBuilder out = new StringBuilder();
        java.io.Reader r = new java.io.InputStreamReader(proc.getInputStream(), Charset.defaultCharset());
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
        errCount[0] = errors;
        return proc.exitValue() == 0 && errors == 0;
    }
}

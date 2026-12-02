package cn.wxr.decompiler.engine;

import cn.wxr.decompiler.core.Config;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Fernflower（IDEA 内核）：需 Java 21+ 运行时（JBR） */
public class FernflowerEngine implements Engine {
    private volatile Process process;

    public String name() {
        return "Fernflower（IDEA 内核）";
    }

    private String reason() {
        Config c = Config.get();
        if (c.fernflowerJar == null || !c.fernflowerJar.isFile())
            return "未找到 Fernflower 内核 java-decompiler.jar，请在【引擎-引擎设置】中指定";
        if (c.engineJava == null || !c.engineJava.isFile())
            return "未找到引擎运行所需的 Java，请在【引擎-引擎设置】中指定";
        int major = c.engineJavaMajor();
        if (major >= 0 && major < 21)
            return "Fernflower 内核需要 Java 21+ 运行时（推荐 JBR），当前 Java 为 " + major;
        return null;
    }

    public boolean available() {
        return reason() == null;
    }

    public String unavailableReason() {
        String r = reason();
        return r == null ? "" : r;
    }

    public void decompileDir(File inDir, File outDir, EngineLog log) throws Exception {
        run(Collections.singletonList(inDir), outDir, log);
    }

    public List<File> decompileFiles(List<File> classFiles, File outDir, EngineLog log) throws Exception {
        run(classFiles, outDir, log);
        return listJava(outDir);
    }

    private void run(List<File> sources, File outDir, EngineLog log) throws Exception {
        if (!outDir.isDirectory() && !outDir.mkdirs())
            throw new IOException("无法创建输出目录: " + outDir);
        Config c = Config.get();
        List<String> cmd = new ArrayList<String>();
        cmd.add(c.engineJava.getAbsolutePath());
        cmd.add("-Dfile.encoding=UTF-8");
        cmd.add("-cp");
        cmd.add(c.fernflowerJar.getAbsolutePath());
        cmd.add("org.jetbrains.java.decompiler.main.decompiler.ConsoleDecompiler");
        cmd.add("-dgs=1");
        long budget = 28000;
        List<File> batch = new ArrayList<File>();
        for (File src : sources) {
            batch.add(src);
            budget -= src.getAbsolutePath().length() + 3;
            if (budget <= 0) {
                exec(cmd, batch, outDir, log);
                batch = new ArrayList<File>();
                budget = 28000;
            }
        }
        if (!batch.isEmpty()) exec(cmd, batch, outDir, log);
    }

    private void exec(List<String> prefix, List<File> sources, File outDir, EngineLog log) throws Exception {
        List<String> cmd = new ArrayList<String>(prefix);
        for (File f : sources) cmd.add(f.getAbsolutePath());
        cmd.add(outDir.getAbsolutePath());
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        process = pb.start();
        StringBuilder tail = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("ERROR") || line.startsWith("WARN") || line.startsWith("INFO")
                        || line.startsWith("Exception") || line.startsWith("\tat ")) {
                    if (log != null) log.info(line);
                    tail.append(line).append('\n');
                }
            }
        } finally {
            r.close();
        }
        int code = process.waitFor();
        process = null;
        if (code != 0) {
            String t = tail.toString();
            if (t.length() > 800) t = t.substring(t.length() - 800);
            throw new Exception("Fernflower 进程退出码 " + code + "\n" + t);
        }
    }

    public void destroy() {
        Process p = process;
        if (p != null) p.destroy();
    }

    static List<File> listJava(File dir) throws IOException {
        final List<File> out = new ArrayList<File>();
        if (dir == null || !dir.isDirectory()) return out;
        collectJava(dir, out);
        return out;
    }

    private static void collectJava(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collectJava(f, out);
            else if (f.getName().endsWith(".java")) out.add(f);
        }
    }
}

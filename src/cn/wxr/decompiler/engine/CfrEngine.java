package cn.wxr.decompiler.engine;

import cn.wxr.decompiler.core.Config;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** CFR 0.152 备用引擎：老 class 更稳，JDK8 即可运行；不支持目录输入，按文件分批并行 */
public class CfrEngine implements Engine {
    private final List<Process> running = new ArrayList<Process>();

    public String name() {
        return "CFR 0.152（备用）";
    }

    private String reason() {
        Config c = Config.get();
        if (c.cfrJar == null || !c.cfrJar.isFile())
            return "未找到 CFR 内核 cfr-bcv.jar（应放在程序 lib 目录或【引擎设置】中指定）";
        if (c.engineJava == null || !c.engineJava.isFile())
            return "未找到引擎运行所需的 Java，请在【引擎-引擎设置】中指定";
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
        List<File> classes = new ArrayList<File>();
        collect(inDir, classes);
        if (classes.isEmpty()) return;
        runBatch(classes, outDir, log);
    }

    private static void collect(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collect(f, out);
            else if (f.getName().endsWith(".class")) out.add(f);
        }
    }

    public List<File> decompileFiles(List<File> classFiles, File outDir, EngineLog log) throws Exception {
        runBatch(classFiles, outDir, log);
        return FernflowerEngine.listJava(outDir);
    }

    private void runBatch(List<File> files, File outDir, EngineLog log) throws Exception {
        if (!outDir.isDirectory() && !outDir.mkdirs())
            throw new IOException("无法创建输出目录: " + outDir);
        Config c = Config.get();
        final List<String> prefix = Arrays.asList(
                c.engineJava.getAbsolutePath(),
                "-Dfile.encoding=UTF-8",
                "-cp", c.cfrJar.getAbsolutePath(),
                "org.benf.cfr.reader.Main",
                "--outputdir", outDir.getAbsolutePath());
        // 多批时多进程并行（N = CPU 核数-1，上限 8）
        List<List<File>> batches = BatchParallel.splitByArgLength(files);
        BatchParallel.run(batches, new BatchParallel.Job() {
            public void run(List<File> b) throws Exception {
                exec(prefix, b, log);
            }
        }, log);
    }

    private void exec(List<String> prefix, List<File> files, EngineLog log) throws Exception {
        List<String> cmd = new ArrayList<String>(prefix);
        for (File f : files) cmd.add(f.getAbsolutePath());
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        synchronized (running) { running.add(p); }
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
        try {
            String line;
            int n = 0;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("Processing") || line.startsWith("Unable") || line.startsWith("Exception")
                        || log != null && n++ < 30) {
                    if (log != null) log.info(line);
                }
            }
        } finally {
            r.close();
        }
        p.waitFor();
        synchronized (running) { running.remove(p); }
        // CFR 单类失败退出码可能非 0，产物已写出即视为部分成功
    }

    public void destroy() {
        synchronized (running) {
            for (Process p : running) {
                try { p.destroy(); } catch (Throwable ignored) {}
            }
        }
    }
}

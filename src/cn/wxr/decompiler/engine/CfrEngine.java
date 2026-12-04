/**
 * CfrEngine —— CFR 反编译引擎封装
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.engine;

import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.EngineOptions;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * CFR 0.152 备用引擎 · v2.9.3 起多进程并行
 * 功能：老 class 更稳，JDK8 即可运行；不支持目录输入，按文件分批并行，
 *       多批时由 BatchParallel 调度多个 CFR 子进程同时反编译。
 * 作者：wxr
 * 日期：2026-12-03
 */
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

    /** 组装 CFR 命令行前缀，切批后交给 BatchParallel 并行执行（N = CPU 核数-1，上限 8） */
    private void runBatch(List<File> files, File outDir, EngineLog log) throws Exception {
        if (!outDir.isDirectory() && !outDir.mkdirs())
            throw new IOException("无法创建输出目录: " + outDir);
        Config c = Config.get();
        final List<String> prefix = new ArrayList<String>(Arrays.asList(
                c.engineJava.getAbsolutePath(),
                "-Dfile.encoding=UTF-8",
                "-cp", c.cfrJar.getAbsolutePath(),
                "org.benf.cfr.reader.Main",
                "--outputdir", outDir.getAbsolutePath()));
        // v3.5.0：CFR 附加参数（默认空串；可填 --comments false 等）
        prefix.addAll(EngineOptions.cfr(c));
        // 多批时多进程并行（N = CPU 核数-1，上限 8）
        List<List<File>> batches = BatchParallel.splitByArgLength(files);
        BatchParallel.run(batches, new BatchParallel.Job() {
            public void run(List<File> b) throws Exception {
                exec(prefix, b, log);
            }
        }, log);
    }

    /** 启动一个 CFR 子进程反编译一批 class；进程登记进 running 便于统一取消 */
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

    /** 取消正在运行的反编译：销毁全部工作进程（v2.9.3 并行后从单进程改为进程列表） */
    public void destroy() {
        synchronized (running) {
            for (Process p : running) {
                try { p.destroy(); } catch (Throwable ignored) {}
            }
        }
    }
}

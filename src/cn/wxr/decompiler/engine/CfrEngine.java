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
        // 多批时多进程并行（N = CPU 核数-1，上限 8）
        List<List<File>> batches = BatchParallel.splitByArgLength(files);
        // v3.9.0 wxr：与 Fernflower 同源问题——子进程不带 -Xmx 时默认堆 = 物理内存/4，
        // 并行数一多就把机器吃穿（JVM 原生 OOM）。这里同样按 workers 均分堆上限。
        int workers = EngineOptions.workers(c, batches.size());
        if (workers < 1) workers = 1;
        final List<String> prefix = new ArrayList<String>(Arrays.asList(
                c.engineJava.getAbsolutePath(),
                "-Dfile.encoding=UTF-8",
                "-Xmx" + EngineOptions.childHeapMb(c, workers) + "m",
                "-cp", c.cfrJar.getAbsolutePath(),
                "org.benf.cfr.reader.Main",
                "--outputdir", outDir.getAbsolutePath()));
        // v3.5.0：CFR 附加参数（默认空串；可填 --comments false 等）
        prefix.addAll(EngineOptions.cfr(c));
        final int before = FernflowerEngine.listJava(outDir).size();
        try {
            BatchParallel.run(batches, new BatchParallel.Job() {
                public void run(List<File> b) throws Exception {
                    exec(prefix, b, log);
                }
            }, log);
        } catch (Exception ex) {
            // v3.9.0 wxr：与 Fernflower 同一套分流策略。
            // CFR 旧逻辑完全不看退出码，子进程被 OOM 打死也照常返回，
            // 实测产出从 732 个 .java 静默掉到 183 个、外层还打印 DECOMPILE_OK。
            if (EngineFailure.isCrash(ex)) {
                if (EngineFailure.isOom(ex) && batches.size() > 1) {
                    if (log != null) log.info("警告: 疑似内存不足，降级为单进程顺序重试…");
                    try {
                        for (List<File> b : batches) exec(prefix, b, log);
                        return;
                    } catch (Exception ex2) {
                        throw new Exception("反编译子进程内存不足，降级单进程仍失败（机器可用内存过低）: "
                                + EngineFailure.firstLine(ex2));
                    }
                }
                throw ex;
            }
            int produced = FernflowerEngine.listJava(outDir).size() - before;
            if (produced > 0) {
                if (log != null) {
                    log.info("警告: 部分批次失败，但已产出 " + produced + " 个文件，继续使用"
                            + "（首个错误: " + EngineFailure.firstLine(ex) + "）");
                }
                return;
            }
            throw ex;
        }
    }

    /** 启动一个 CFR 子进程反编译一批 class；进程登记进 running 便于统一取消 */
    private void exec(List<String> prefix, List<File> files, EngineLog log) throws Exception {
        List<String> cmd = new ArrayList<String>(prefix);
        for (File f : files) cmd.add(f.getAbsolutePath());
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        synchronized (running) { running.add(p); }
        StringBuilder tail = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
        try {
            String line;
            int n = 0;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("Processing") || line.startsWith("Unable") || line.startsWith("Exception")
                        || log != null && n++ < 30) {
                    if (log != null) log.info(line);
                }
                // 保留尾部若干行，退出码非 0 时用来判定是不是被 OOM 打死的
                tail.append(line).append('\n');
                if (tail.length() > 4000) tail.delete(0, tail.length() - 4000);
            }
        } finally {
            r.close();
        }
        int code = p.waitFor();
        synchronized (running) { running.remove(p); }
        // v3.9.0 wxr：退出码非 0 必须上报。
        // CFR 对「个别类反编译不了」是在进程内 catch 后继续、正常返回 0；
        // 真正非 0 意味着进程异常终止（典型就是原生 OOM），此时产物残缺，
        // 旧逻辑把这种情况当成功，等于静默丢文件。
        if (code != 0) {
            throw new Exception("CFR 进程退出码 " + code + "\n" + tail);
        }
    }

    /** 取消正在运行的反编译：销毁全部工作进程（v2.9.3 并行后从单进程改为进程列表） */
    public void destroy() {
        synchronized (running) {
            for (Process p : running) {
                try { p.destroy(); } catch (Throwable ignored) { /* 进程可能已自行退出 */ }
            }
        }
    }
}

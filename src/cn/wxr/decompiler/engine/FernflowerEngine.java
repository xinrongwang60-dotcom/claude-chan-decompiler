/**
 * FernflowerEngine —— Fernflower 反编译引擎封装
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
import java.util.List;

/**
 * Fernflower 引擎（IDEA 内核）· v2.9.3 起多进程并行
 * 功能：需 Java 21+ 运行时（推荐 JBR）；只接收 .class 清单按命令行长度切批，
 *       多批时由 BatchParallel 调度多个 Fernflower 子进程并行反编译。
 * 作者：wxr
 * 日期：2026-12-03
 */
public class FernflowerEngine implements Engine {
    private final List<Process> running = new ArrayList<Process>();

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

    /**
     * 整目录反编译入口。
     * 不能把整个目录直接丢给 Fernflower：fat jar 的嵌套 jar（Spring Boot BOOT-INF/lib
     * 等数百个依赖包）会被它一并全量反编译，跑几十分钟。v2.9.3 起永远只传 .class
     * 文件清单，run() 按命令行长度分批 + 多进程并行；已删除"条目过多退回目录模式"
     * 的回退路径（那正是大包性能悬崖）。
     */
    public void decompileDir(File inDir, File outDir, EngineLog log) throws Exception {
        List<File> classes = new ArrayList<File>();
        collectClassFiles(inDir, classes, 0);
        if (classes.isEmpty()) throw new IOException("目录中没有 class 文件: " + inDir);
        run(classes, outDir, log);
    }

    private static void collectClassFiles(File dir, List<File> out, int depth) {
        if (depth > 20) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collectClassFiles(f, out, depth + 1);
            else if (f.getName().endsWith(".class")) out.add(f);
        }
    }

    public List<File> decompileFiles(List<File> classFiles, File outDir, EngineLog log) throws Exception {
        run(classFiles, outDir, log);
        return listJava(outDir);
    }

    /** 组装 Fernflower 命令行前缀，切批后交给 BatchParallel 并行执行（N = CPU 核数-1，上限 8） */
    private void run(List<File> sources, File outDir, EngineLog log) throws Exception {
        if (!outDir.isDirectory() && !outDir.mkdirs())
            throw new IOException("无法创建输出目录: " + outDir);
        Config c = Config.get();
        // 按命令行长度切批，多批时多进程并行（N = CPU 核数-1，上限 8）
        List<List<File>> batches = BatchParallel.splitByArgLength(sources);
        // v3.9.0 wxr：并行进程数先算出来，用于均分每个子进程的堆上限（内存感知）
        int workers = EngineOptions.workers(c, batches.size());
        if (workers < 1) workers = 1;

        List<String> cmd = new ArrayList<String>();
        cmd.add(c.engineJava.getAbsolutePath());
        cmd.add("-Dfile.encoding=UTF-8");
        // v3.9.0 wxr：必须给子进程显式堆上限。不带 -Xmx 时默认最大堆 = 物理内存/4，
        // 8 个并行进程会把物理内存吃穿 → JVM 原生 OOM 崩溃（hs_err），
        // 对外表现是「反编译/搜索随机失败、退出码 1」。详见 EngineOptions.childHeapMb。
        cmd.add("-Xmx" + EngineOptions.childHeapMb(c, workers) + "m");
        cmd.add("-cp");
        cmd.add(c.fernflowerJar.getAbsolutePath());
        cmd.add("org.jetbrains.java.decompiler.main.decompiler.ConsoleDecompiler");
        // v3.5.0：参数从配置读取（default 预设仍是 -dgs=1，与旧版一致）
        cmd.addAll(EngineOptions.fernflower(c));

        final int before = listJava(outDir).size();
        try {
            BatchParallel.run(batches, new BatchParallel.Job() {
                public void run(List<File> b) throws Exception {
                    exec(cmd, b, outDir, log);
                }
            }, log);
        } catch (Exception ex) {
            // v3.9.0 wxr：单批失败不再一票否决整包。
            // Fernflower 遇到个别畸形 class 会返回非 0，但同一批其余类早已写出——
            // 旧逻辑直接抛异常，导致「一个坏类毁掉整次反编译 / 整次全文搜索」。
            // 现在按「进程是不是被打死了」分流：
            //   · 崩溃/OOM → 产物一定残缺，降级单进程重试，仍失败就报错，绝不静默通过
            //   · 其余（个别类不行）→ 有产物就记警告继续
            if (EngineFailure.isCrash(ex)) {
                if (EngineFailure.isOom(ex) && batches.size() > 1) {
                    if (log != null) log.info("警告: 疑似内存不足，降级为单进程顺序重试…");
                    try {
                        for (List<File> b : batches) exec(cmd, b, outDir, log);
                        return;
                    } catch (Exception ex2) {
                        throw new Exception("反编译子进程内存不足，降级单进程仍失败（机器可用内存过低）: "
                                + EngineFailure.firstLine(ex2));
                    }
                }
                throw ex;
            }
            int produced = listJava(outDir).size() - before;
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

    /** 启动一个 Fernflower 子进程反编译一批 class；进程登记进 running 便于统一取消 */
    private void exec(List<String> prefix, List<File> sources, File outDir, EngineLog log) throws Exception {
        List<String> cmd = new ArrayList<String>(prefix);
        for (File f : sources) cmd.add(f.getAbsolutePath());
        cmd.add(outDir.getAbsolutePath());
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        synchronized (running) { running.add(p); }
        StringBuilder tail = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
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
        int code = p.waitFor();
        synchronized (running) { running.remove(p); }
        if (code != 0) {
            String t = tail.toString();
            if (t.length() > 800) t = t.substring(t.length() - 800);
            throw new Exception("Fernflower 进程退出码 " + code + "\n" + t);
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

/**
 * BatchParallel —— 多引擎批量并行调度
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.engine;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 引擎批次并行执行器（v2.9.3 新增）
 * 功能：把按命令行长度切好的反编译批次交给多个引擎子进程同时跑，
 *       超大 jar / 大包全量反编译接近核数倍提速；任一批失败自动收摊并抛首个异常。
 * 作者：wxr
 * 日期：2026-12-03
 */
final class BatchParallel {
    /** 单批执行任务：由各引擎实现（Fernflower/CFR 各自的 exec 逻辑） */
    interface Job { void run(List<File> batch) throws Exception; }

    private BatchParallel() {}

    /**
     * 按命令行长度把文件切批（Windows 约 32K 上限，留余量 28000）。
     * @param sources 待反编译的 class 文件清单
     * @return 批次列表，每批可直接作为一次进程调用的参数
     */
    static List<List<File>> splitByArgLength(List<File> sources) {
        List<List<File>> batches = new ArrayList<List<File>>();
        long budget = 28000;
        List<File> batch = new ArrayList<File>();
        for (File src : sources) {
            batch.add(src);
            budget -= src.getAbsolutePath().length() + 3;
            if (budget <= 0) {
                batches.add(batch);
                batch = new ArrayList<File>();
                budget = 28000;
            }
        }
        if (!batch.isEmpty()) batches.add(batch);
        return batches;
    }

    /**
     * 并行跑所有批次；单批直接顺序执行（省一次线程池开销）。
     * worker 数 = CPU 核数 - 1，上限 8；任一批失败后其余批次尽快收摊，最终抛首个异常。
     * @param batches 已切好的批次
     * @param job     单批执行动作（引擎自己的 exec）
     * @param log     日志回调，可为 null
     */
    static void run(List<List<File>> batches, Job job, EngineLog log) throws Exception {
        if (batches.isEmpty()) return;
        if (batches.size() == 1) {
            job.run(batches.get(0));
            return;
        }
        // v3.9.0 wxr：并行数改为内存感知（EngineOptions.workers）——
        // 除 CPU 核数外还看当前可用内存，避免进程数过多把物理内存吃穿导致 JVM 原生 OOM。
        int workers = cn.wxr.decompiler.core.EngineOptions.workers(
                cn.wxr.decompiler.core.Config.get(), batches.size()); // v3.5.0 可调
        if (workers > batches.size()) workers = batches.size();
        if (log != null) log.info("并行反编译: " + batches.size() + " 批 / " + workers + " 进程");
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        final AtomicReference<Exception> failure = new AtomicReference<Exception>();
        final Job fJob = job;
        List<Future<?>> futures = new ArrayList<Future<?>>();
        try {
            for (final List<File> b : batches) {
                futures.add(pool.submit(new Runnable() {
                    public void run() {
                        if (failure.get() != null) return; // 已有失败，尽快收摊
                        try {
                            fJob.run(b);
                        } catch (Exception ex) {
                            failure.compareAndSet(null, ex);
                        }
                    }
                }));
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (ExecutionException ee) {
                    if (failure.get() == null) failure.compareAndSet(null, new Exception(ee.getCause()));
                }
            }
        } finally {
            pool.shutdownNow();
        }
        Exception ex = failure.get();
        if (ex != null) throw ex;
    }
}

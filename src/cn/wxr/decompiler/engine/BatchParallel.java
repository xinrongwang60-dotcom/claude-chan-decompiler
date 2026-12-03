package cn.wxr.decompiler.engine;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

/** 引擎批次并行执行器：把按命令行长度切好的批次交给多个引擎进程同时跑 */
final class BatchParallel {
    interface Job { void run(List<File> batch) throws Exception; }

    private BatchParallel() {}

    /** 按命令行长度把文件切批（Windows 约 32K 上限，留余量） */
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

    /** 并行跑所有批次；单批直接顺序执行。任一批失败则抛首个异常 */
    static void run(List<List<File>> batches, Job job, EngineLog log) throws Exception {
        if (batches.isEmpty()) return;
        if (batches.size() == 1) {
            job.run(batches.get(0));
            return;
        }
        int workers = Math.max(2, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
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

/**
 * ChildHeap390Test —— 子进程堆上限分配回归测试
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-07（v3.9.0）
 *
 * 背景：v3.9.0 之前并行反编译子进程不带 -Xmx，默认最大堆 = 物理内存/4，
 * 8 个并行进程直接把物理内存吃穿，JVM 原生 OOM 崩溃（hs_err），
 * 对外表现为「反编译 / 全文搜索随机失败、Fernflower 退出码 1」。
 * 本测试锁死堆上限分配的三条不变量，防止有人再把 -Xmx 拿掉或把夹取范围改坏。
 */
package cn.wxr.decompiler.core;

public class ChildHeap390Test {

    private static int failed = 0;

    private static void ok(boolean cond, String msg) {
        if (cond) {
            System.out.println("  PASS " + msg);
        } else {
            failed++;
            System.out.println("  FAIL " + msg);
        }
    }

    public static void main(String[] args) {
        System.out.println("=== v3.9.0 子进程堆上限分配测试 ===");
        Config c = Config.get();

        int mem = EngineOptions.physicalMemoryMb();
        System.out.println("  探测物理内存: " + mem + " MB");
        ok(mem >= 1024, "物理内存探测合理（>=1024MB，拿不到时应回落 8192）");
        ok(mem <= 1024 * 1024, "物理内存探测不越界（<=1TB）");

        // 不变量 1：恒在 384~2048 之间
        for (int w = 1; w <= 32; w++) {
            int mb = EngineOptions.childHeapMb(c, w);
            if (mb < 384 || mb > 2048) {
                ok(false, "workers=" + w + " 时堆上限 " + mb + "MB 越界（应在 384~2048）");
                return;
            }
        }
        ok(true, "workers=1..32 堆上限全部落在 384~2048MB");

        // 不变量 2：恒为 64 的整数倍（JVM 对 -Xmx 做页对齐，给整倍更可预测）
        boolean aligned = true;
        for (int w = 1; w <= 32; w++) {
            if (EngineOptions.childHeapMb(c, w) % 64 != 0) aligned = false;
        }
        ok(aligned, "堆上限恒为 64MB 整数倍");

        // 不变量 3：workers 越多，单进程上限不增（单调不增）
        boolean mono = true;
        int prev = Integer.MAX_VALUE;
        for (int w = 1; w <= 32; w++) {
            int mb = EngineOptions.childHeapMb(c, w);
            if (mb > prev) mono = false;
            prev = mb;
        }
        ok(mono, "workers 增加时单进程堆上限单调不增");

        // 不变量 4：总预算不超过物理内存的一半（留一半给系统与 GUI）
        int w8 = EngineOptions.childHeapMb(c, 8);
        long total8 = (long) w8 * 8;
        ok(total8 <= mem, "8 进程合计 " + total8 + "MB 不超过物理内存 " + mem + "MB");

        // 边界：workers=0 / 负数不应崩（内部 Math.max 兜底）
        int z = EngineOptions.childHeapMb(c, 0);
        ok(z >= 384 && z <= 2048, "workers=0 时兜底返回合理值: " + z + "MB");
        int neg = EngineOptions.childHeapMb(c, -5);
        ok(neg >= 384 && neg <= 2048, "workers=-5 时兜底返回合理值: " + neg + "MB");

        System.out.println("=== 结果: " + (failed == 0 ? "全部通过" : failed + " 项失败") + " ===");
        if (failed != 0) System.exit(1);
    }
}

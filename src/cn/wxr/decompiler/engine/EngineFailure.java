/**
 * EngineFailure —— 引擎子进程失败判定工具
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-07（v3.9.0）
 */
package cn.wxr.decompiler.engine;

/**
 * v3.9.0 wxr 2026-12-07：把「子进程为什么失败」这件事统一判定。
 *
 * 背景（实测踩到的坑）：
 * - Fernflower 只要有一个类反编译失败就返回非 0 退出码，旧逻辑直接抛异常，
 *   一个坏类毁掉整次反编译 / 整次全文搜索（cfr-bcv.jar 上必现）。
 * - CFR 更糟：旧逻辑**完全不看退出码**，子进程被 OOM 打死也不报，
 *   产出从 732 个 .java 静默掉到 183 个，外层还打印 DECOMPILE_OK。
 *
 * 所以需要一个共同的判定：哪些失败是「个别类不行，产物基本完整」（可以放行），
 * 哪些是「进程被打死了，产物残缺」（必须报错，绝不能静默通过）。
 */
final class EngineFailure {

    private EngineFailure() {
    }

    /** 取异常消息首行（日志里只需要一句能看懂的） */
    static String firstLine(Throwable ex) {
        if (ex == null) return "";
        String m = ex.getMessage();
        if (m == null) return ex.getClass().getSimpleName();
        int i = m.indexOf('\n');
        return i < 0 ? m : m.substring(0, i);
    }

    /**
     * 是否「进程被打死」类失败：JVM 原生 OOM、hs_err、或典型的崩溃退出码。
     * 这类失败产物一定残缺，不能当部分成功放行。
     */
    static boolean isCrash(Throwable ex) {
        String m = ex == null ? null : ex.getMessage();
        if (m == null) return false;
        String s = m.toLowerCase();
        return s.contains("insufficient memory") || s.contains("out of memory")
                || s.contains("hs_err") || s.contains("native memory allocation")
                || s.contains("java heap space") || s.contains("sigsegv")
                || s.contains("exit code 134") || s.contains("exit code 139")
                || s.contains("退出码 134") || s.contains("退出码 139");
    }

    /** 仅内存不足（用于决定是否降级为单进程重试） */
    static boolean isOom(Throwable ex) {
        String m = ex == null ? null : ex.getMessage();
        if (m == null) return false;
        String s = m.toLowerCase();
        return s.contains("insufficient memory") || s.contains("out of memory")
                || s.contains("hs_err") || s.contains("native memory allocation")
                || s.contains("java heap space");
    }
}

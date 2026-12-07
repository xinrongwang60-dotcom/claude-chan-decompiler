/**
 * EngineOptions —— 反编译引擎参数预设与指纹
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.util.ArrayList;
import java.util.List;

/**
 * v3.5.0 引擎参数与预设（wxr 2026-12-04）
 *
 * 参数名来自 Fernflower 内核 java-decompiler.jar 中
 * org.jetbrains.java.decompiler.main.extern.IFernflowerPreferences 的常量池实测提取
 * （dgs/rbr/rsy/din/das/hdc/den/lit/bto/asc/udv/ump/fdi/iib/vac/ren/nns/log/mpm），
 * 不是凭空猜测。
 *
 * 设计原则：
 * - 只做调用层参数化，不改 Fernflower 算法源码（源码需 JDK21 编译、用户机不现实、兼容风险高）；
 * - default 预设与 v3.4.3 行为完全一致（仅 -dgs=1），老用户零感知、零风险；
 * - 其余预设显式传全部关键参数，行为可预测；custom 用原始串完全接管；
 * - 参数指纹纳入 Project 缓存 key，改参数自动清缓存重新反编译。
 */
public final class EngineOptions {
    public static final String PRESET_DEFAULT = "default";
    public static final String PRESET_FAST = "fast";
    public static final String PRESET_FIDELITY = "fidelity";
    public static final String PRESET_OBFUSCATED = "obfuscated";
    public static final String PRESET_CUSTOM = "custom";
    public static final String[] PRESETS = {
            PRESET_DEFAULT, PRESET_FAST, PRESET_FIDELITY, PRESET_OBFUSCATED, PRESET_CUSTOM};

    private EngineOptions() {
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String b(boolean on) {
        return on ? "1" : "0";
    }

    /** 自定义串解析：只接受 -xxx=yyy 形态，最多 40 个，防呆防误粘贴 */
    public static List<String> parseCustom(String raw) {
        List<String> out = new ArrayList<String>();
        if (isBlank(raw)) return out;
        String[] parts = raw.trim().split("\\s+");
        for (String s : parts) {
            if (out.size() >= 40) break;
            if (s.length() > 2 && s.charAt(0) == '-' && s.indexOf('=') > 1) out.add(s);
        }
        return out;
    }

    /**
     * Fernflower 参数列表（每个元素形如 -dgs=1），不含 java/cp/主类/输入输出路径。
     * default 且无自定义串时只返回 -dgs=1，与旧版逐字节一致。
     */
    public static List<String> fernflower(Config c) {
        List<String> out = new ArrayList<String>();
        String preset = isBlank(c.ffPreset) ? PRESET_DEFAULT : c.ffPreset.trim().toLowerCase();
        if (PRESET_CUSTOM.equals(preset)) {
            out.addAll(parseCustom(c.ffCustom));
            if (out.isEmpty()) out.add("-dgs=1"); // 自定义串为空时兜底，避免引擎无参数
            return out;
        }
        if (PRESET_DEFAULT.equals(preset) && isBlank(c.ffCustom)) {
            out.add("-dgs=1"); // v3.4.3 原样，老用户零风险
            return out;
        }
        // fast / fidelity / obfuscated：显式传全部关键开关
        out.add("-dgs=" + b(c.ffDgs));          // 泛型签名
        out.add("-din=" + b(c.ffDin));          // 内部类
        out.add("-das=" + b(c.ffDas));          // 断言
        out.add("-den=" + b(c.ffDen));          // 枚举
        out.add("-hdc=" + b(c.ffHdc));          // 隐藏默认构造器
        out.add("-rbr=" + b(c.ffRbr));          // 移除桥方法
        out.add("-rsy=" + b(c.ffRsy));          // 移除合成方法
        out.add("-lit=" + b(c.ffLit));          // 字面量原样
        out.add("-bto=" + b(c.ffBto));          // true 输出为 1
        out.add("-asc=" + b(c.ffAsc));          // ASCII 字符串转义
        out.add("-udv=" + b(c.ffUdv));          // 使用调试变量名
        out.add("-ump=" + b(c.ffUmp));          // 使用方法参数名
        out.add("-fdi=" + b(c.ffFdi));          // finally 反内联
        out.add("-iib=" + b(c.ffIib));          // 忽略无效字节码
        out.add("-vac=" + b(c.ffVac));          // 验证匿名类
        out.add("-ren=" + b(c.ffRen));          // 重命名实体
        out.add("-nns=" + b(c.ffNns));          // 合成名不设置
        if (!isBlank(c.ffCustom)) out.addAll(parseCustom(c.ffCustom));
        return out;
    }

    /** CFR 附加参数（默认空串；用户可填 --comments false 等，最多 40 项） */
    public static List<String> cfr(Config c) {
        return parseCustom(c.cfrOptions);
    }

    /** 并行进程数：0=自动（CPU-1，上限 8），>0 用户指定，范围 1~32 */
    public static int threads(Config c) {
        if (c.engineThreads > 0) return Math.min(32, c.engineThreads);
        return Math.max(2, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
    }

    /** jadx 线程数：沿用 engineThreads，自动时 4~16 */
    public static int jadxThreads(Config c) {
        if (c.engineThreads > 0) return Math.min(32, c.engineThreads);
        return Math.max(4, Math.min(Runtime.getRuntime().availableProcessors(), 16));
    }

    /**
     * 子进程堆上限（MB）—— wxr 2026-12-07 / v3.9.0 / 2807660832@qq.com
     *
     * 起因（实测复现）：并行 N 个 Fernflower 子进程且不带 -Xmx 时，每个子进程默认最大堆
     * = 物理内存/4。本机 32GB / 24 核 → 8 进程 × 7.9GB ≈ 63GB 虚拟预留，物理内存不够，
     * 半数子进程直接 JVM 原生 OOM 崩溃（hs_err: "insufficient memory ... G1 virtual space"），
     * 对外表现是「反编译 / 全文搜索随机失败，Fernflower 进程退出码 1」——同一个 jar
     * 有时成功有时失败，极难复现。
     *
     * 修法：按物理内存的一半做预算、在 workers 之间均分，再夹到 384~2048MB。
     * 32GB/8 进程 → 每进程 2048MB（合计 16GB）；8GB/8 进程 → 每进程 512MB。
     *
     * @param c       配置（保留参数位，便于以后做用户可调）
     * @param workers 实际并行进程数
     * @return 建议的 -Xmx 值（MB），恒为 64 的整数倍
     */
    public static int childHeapMb(Config c, int workers) {
        int total = physicalMemoryMb();
        long budget = (long) (total * 0.5);
        // 有可用内存数据时再收一道：只用「当前可用」的 80%，避免和其它程序抢内存
        int free = freeMemoryMb();
        if (free > 0) {
            long byFree = (long) (free * 0.8);
            if (byFree < budget) budget = byFree;
        }
        int per = (int) (budget / Math.max(1, workers));
        if (per < 384) per = 384;
        if (per > 2048) per = 2048;
        return (per / 64) * 64;
    }

    /**
     * 实际并行进程数 —— wxr 2026-12-07 / v3.9.0 / 2807660832@qq.com
     *
     * 在用户配置的基础上再按「当前可用内存」收一道：每个子进程至少按 512MB 估，
     * 可用内存只给 75% 额度。32GB 机器空载时仍是 8 进程；只剩 3GB 可用时降到 4 进程，
     * 避免并行把机器打爆导致部分子进程原生 OOM 崩溃。
     *
     * @param c       配置
     * @param batches 实际批次数（并行数不会超过它）
     * @return 建议并行进程数，恒 >= 1
     */
    public static int workers(Config c, int batches) {
        int w = threads(c);
        if (batches > 0 && w > batches) w = batches;
        int free = freeMemoryMb();
        if (free > 0) {
            // v3.9.0 wxr：每个引擎子进程按 1GB 的「物理内存占用」估（堆 + 元空间 + 代码缓存 +
            // JIT 本机内存），可用内存只给 60% 额度。实测教训：本机只剩 2.2GB 可用时，
            // 按 512MB/进程估出 3 个并行进程，CFR 子进程仍然原生 OOM 崩溃
            // （hs_err: malloc failed to allocate 52096 bytes），产出从 732 个 .java 掉到 183 个。
            int byMem = (int) Math.max(1, (free * 0.6) / 1024);
            if (byMem < w) w = byMem;
        }
        return Math.max(1, w);
    }

    /**
     * 当前可用物理内存（MB），拿不到返回 -1。
     * JDK 8 是 getFreePhysicalMemorySize()，JDK 21+ 是 getFreeMemorySize()，故反射两个都试。
     */
    public static int freeMemoryMb() {
        Long v = osLong("getFreeMemorySize");
        if (v == null) v = osLong("getFreePhysicalMemorySize");
        if (v == null || v <= 0) return -1;
        long mb = v / (1024L * 1024L);
        return mb <= 0 ? -1 : (int) Math.min(mb, Integer.MAX_VALUE);
    }

    /**
     * 物理内存（MB）—— wxr 2026-12-07 / v3.9.0 / 2807660832@qq.com
     *
     * 走反射而不直接链接 com.sun.management.OperatingSystemMXBean：
     * JDK 8 上是 getTotalPhysicalMemorySize()，JDK 21+ 改名为 getTotalMemorySize()，
     * 直接编译期链接会在另一边 NoSuchMethodError。两个名字都试，拿不到就按 8GB 保守估。
     */
    public static int physicalMemoryMb() {
        Long v = osLong("getTotalMemorySize");
        if (v == null) v = osLong("getTotalPhysicalMemorySize");
        if (v == null || v <= 0) return 8192;
        long mb = v / (1024L * 1024L);
        if (mb <= 0) return 8192;
        return (int) Math.min(mb, Integer.MAX_VALUE);
    }

    private static Long osLong(String method) {
        try {
            Class<?> iface = Class.forName("com.sun.management.OperatingSystemMXBean");
            Object os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (!iface.isInstance(os)) return null;
            Object r = iface.getMethod(method).invoke(os);
            return r instanceof Long ? (Long) r : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 参数指纹：纳入 Project 缓存 key；参数变化即失效旧反编译产物 */
    public static String fingerprint(Config c) {
        StringBuilder sb = new StringBuilder();
        sb.append("p=").append(isBlank(c.ffPreset) ? PRESET_DEFAULT : c.ffPreset).append(';');
        for (String s : fernflower(c)) sb.append(s).append(';');
        for (String s : cfr(c)) sb.append(s).append(';');
        sb.append("t=").append(c.engineThreads).append(';');
        sb.append("pre=").append(c.prefetchEnabled).append('/').append(c.prefetchSize);
        return Integer.toHexString(sb.toString().hashCode());
    }

    /** 应用预设到 Config（只改参数字段，不负责 save） */
    public static void applyPreset(Config c, String preset) {
        if (isBlank(preset)) preset = PRESET_DEFAULT;
        preset = preset.trim().toLowerCase();
        c.ffPreset = preset;
        if (PRESET_DEFAULT.equals(preset)) {
            // 引擎默认值，与 v3.4.3 一致
            c.ffDgs = true; c.ffDin = true; c.ffDas = false; c.ffDen = true;
            c.ffHdc = false; c.ffRbr = false; c.ffRsy = false; c.ffLit = false;
            c.ffBto = false; c.ffAsc = false; c.ffUdv = true; c.ffUmp = true;
            c.ffFdi = true; c.ffIib = false; c.ffVac = false; c.ffRen = false;
            c.ffNns = false;
        } else if (PRESET_FAST.equals(preset)) {
            // 极速：关掉昂贵的结构还原与变量名恢复
            c.ffDgs = false; c.ffDin = true; c.ffDas = false; c.ffDen = true;
            c.ffHdc = true; c.ffRbr = true; c.ffRsy = true; c.ffLit = true;
            c.ffBto = true; c.ffAsc = true; c.ffUdv = false; c.ffUmp = false;
            c.ffFdi = false; c.ffIib = true; c.ffVac = false; c.ffRen = false;
            c.ffNns = true;
        } else if (PRESET_FIDELITY.equals(preset)) {
            // 保真：尽量还原源码结构
            c.ffDgs = true; c.ffDin = true; c.ffDas = true; c.ffDen = true;
            c.ffHdc = false; c.ffRbr = false; c.ffRsy = false; c.ffLit = false;
            c.ffBto = false; c.ffAsc = false; c.ffUdv = true; c.ffUmp = true;
            c.ffFdi = true; c.ffIib = false; c.ffVac = true; c.ffRen = false;
            c.ffNns = false;
        } else if (PRESET_OBFUSCATED.equals(preset)) {
            // 混淆友好：容错 + 重命名 + 字面量原样
            c.ffDgs = true; c.ffDin = true; c.ffDas = false; c.ffDen = true;
            c.ffHdc = false; c.ffRbr = false; c.ffRsy = false; c.ffLit = true;
            c.ffBto = false; c.ffAsc = true; c.ffUdv = false; c.ffUmp = false;
            c.ffFdi = true; c.ffIib = true; c.ffVac = false; c.ffRen = true;
            c.ffNns = true;
        }
        // custom 预设不改各开关，完全由 ffCustom 接管
    }

    /** 预设的中文说明（GUI tooltip 用，不进 i18n 也只在这一个地方） */
    public static String presetHint(String preset) {
        if (PRESET_FAST.equals(preset)) return "极速：关掉结构还原与变量名恢复，大包出码最快";
        if (PRESET_FIDELITY.equals(preset)) return "保真：尽量还原源码结构、变量名与断言，出码更像原始源码";
        if (PRESET_OBFUSCATED.equals(preset)) return "混淆友好：容错 + 重命名 + 字面量原样，适合加固/混淆包";
        if (PRESET_CUSTOM.equals(preset)) return "自定义：完全使用下方高级参数串（高级用户）";
        return "默认：与旧版完全一致（仅 -dgs=1），最稳妥";
    }
}

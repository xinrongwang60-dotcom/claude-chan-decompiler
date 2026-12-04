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

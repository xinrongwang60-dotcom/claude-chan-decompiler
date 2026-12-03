package cn.wxr.decompiler.core;

import cn.wxr.decompiler.core.EngineOptions;

import java.util.List;

/**
 * v3.5.0 引擎参数测试（wxr 2026-12-04）
 * 1. default 预设与 v3.4.3 完全一致（仅 -dgs=1）
 * 2. 各预设参数真实生效、custom 串解析正确
 * 3. 参数指纹随参数变化（缓存失效基础）
 * 4. 线程数/预取边界
 */
public class EngineOptionsTest {
    static int fail = 0, total = 0;

    static void check(String name, boolean ok, Object detail) {
        total++;
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  -> " + detail));
        if (!ok) fail++;
    }

    static boolean has(List<String> args, String want) {
        for (String a : args) if (a.equals(want)) return true;
        return false;
    }

    public static void main(String[] a) {
        Config c = Config.get();

        // ---- 1. default 预设与旧版一致 ----
        EngineOptions.applyPreset(c, EngineOptions.PRESET_DEFAULT);
        List<String> args = EngineOptions.fernflower(c);
        check("default 只有 -dgs=1", args.size() == 1 && has(args, "-dgs=1"), args);
        String fpDefault = EngineOptions.fingerprint(c);

        // ---- 2. fast 预设关掉昂贵分析 ----
        EngineOptions.applyPreset(c, EngineOptions.PRESET_FAST);
        args = EngineOptions.fernflower(c);
        check("fast 关泛型签名(-dgs=0)", has(args, "-dgs=0"), args);
        check("fast 关变量名(-udv=0)", has(args, "-udv=0"), args);
        check("fast 开移除桥方法(-rbr=1)", has(args, "-rbr=1"), args);
        check("fast 参数数>10", args.size() > 10, args.size());
        String fpFast = EngineOptions.fingerprint(c);
        check("指纹随预设变化", !fpDefault.equals(fpFast), fpDefault + " vs " + fpFast);

        // ---- 3. fidelity / obfuscated ----
        EngineOptions.applyPreset(c, EngineOptions.PRESET_FIDELITY);
        args = EngineOptions.fernflower(c);
        check("保真开断言(-das=1)", has(args, "-das=1"), args);
        check("保真开 finally 反内联(-fdi=1)", has(args, "-fdi=1"), args);
        EngineOptions.applyPreset(c, EngineOptions.PRESET_OBFUSCATED);
        args = EngineOptions.fernflower(c);
        check("混淆友好开重命名(-ren=1)", has(args, "-ren=1"), args);
        check("混淆友好开容错(-iib=1)", has(args, "-iib=1"), args);

        // ---- 4. custom 串解析 ----
        List<String> custom = EngineOptions.parseCustom("-dgs=1  -rbr=0   --junk  -x=1");
        check("custom 过滤非法项", custom.size() == 3 && has(custom, "-dgs=1")
                && has(custom, "-rbr=0") && has(custom, "-x=1"), custom);
        c.ffPreset = EngineOptions.PRESET_CUSTOM;
        c.ffCustom = "-dgs=1 -rbr=0";
        args = EngineOptions.fernflower(c);
        check("custom 预设直接用自定义串", args.size() == 2 && has(args, "-rbr=0"), args);
        c.ffCustom = "";
        args = EngineOptions.fernflower(c);
        check("custom 空串兜底 -dgs=1", args.size() == 1 && has(args, "-dgs=1"), args);

        // ---- 5. 线程数边界 ----
        c.engineThreads = 0;
        int t = EngineOptions.threads(c);
        check("自动线程 >=2", t >= 2, t);
        c.engineThreads = 99;
        check("线程上限 32", EngineOptions.threads(c) == 32, EngineOptions.threads(c));
        c.engineThreads = 8;
        check("jadx 线程用配置值", EngineOptions.jadxThreads(c) == 8, EngineOptions.jadxThreads(c));
        c.engineThreads = 0;

        // ---- 6. 预设稳定性：重复 apply 幂等 ----
        EngineOptions.applyPreset(c, EngineOptions.PRESET_DEFAULT);
        String fp1 = EngineOptions.fingerprint(c);
        EngineOptions.applyPreset(c, EngineOptions.PRESET_DEFAULT);
        String fp2 = EngineOptions.fingerprint(c);
        check("预设幂等", fp1.equals(fp2), fp1 + " vs " + fp2);

        System.out.println("RESULT total=" + total + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }
}

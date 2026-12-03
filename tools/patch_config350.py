# -*- coding: utf-8 -*-
"""wxr 2026-12-04 v3.5.0：给 Config 加引擎参数字段与持久化（一次性脚本，避免多次 Edit 假成功）"""
import io
p = r"D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\core\Config.java"
s = io.open(p, encoding="utf-8").read()

def rep(old, new):
    global s
    if old not in s:
        raise SystemExit("NOT FOUND: " + old[:80])
    s = s.replace(old, new, 1)

# 1. 版本
rep('public static final String VERSION = "3.4.3";',
    'public static final String VERSION = "3.5.0";')

# 2. 字段：放在 editorFontSize 之后
anchor = '    /** v3.4.1 代码区字号（设置中心可调，范围 11~30） */\n    public volatile int editorFontSize = 15;\n'
fields = anchor + '''
    // ---------- v3.5.0 引擎参数（wxr 2026-12-04）----------
    /** 引擎参数预设：default/fast/fidelity/obfuscated/custom */
    public volatile String ffPreset = "default";
    /** Fernflower 各开关（参数名见 EngineOptions；默认与 v3.4.3 行为一致） */
    public volatile boolean ffDgs = true, ffDin = true, ffDas = false, ffDen = true;
    public volatile boolean ffHdc = false, ffRbr = false, ffRsy = false, ffLit = false;
    public volatile boolean ffBto = false, ffAsc = false, ffUdv = true, ffUmp = true;
    public volatile boolean ffFdi = true, ffIib = false, ffVac = false, ffRen = false;
    public volatile boolean ffNns = false;
    /** 高级自定义参数串（形如 "-dgs=1 -rbr=0"，空格分隔） */
    public volatile String ffCustom = "";
    /** CFR 附加参数串（形如 "--comments false"） */
    public volatile String cfrOptions = "";
    /** 并行进程数：0=自动（CPU-1 上限 8），>0 用户指定 */
    public volatile int engineThreads = 0;
    /** 点类时同批预取的数量（一次 JVM 起、多类产出；0=关闭预取） */
    public volatile int prefetchSize = 40;
    /** 是否启用单类批量预取（减少 JVM 冷启动次数） */
    public volatile boolean prefetchEnabled = true;
'''
rep(anchor, fields)

# 3. load：在 editorFontSize 读之后
anchor2 = '''        editorFontSize = intProp(p, "editorFontSize", 15);
        if (editorFontSize < 11 || editorFontSize > 30) editorFontSize = 15;
'''
load = anchor2 + '''        // v3.5.0 引擎参数
        ffPreset = p.getProperty("ffPreset", "default").trim().toLowerCase();
        if (!"default".equals(ffPreset) && !"fast".equals(ffPreset)
                && !"fidelity".equals(ffPreset) && !"obfuscated".equals(ffPreset)
                && !"custom".equals(ffPreset)) ffPreset = "default";
        ffDgs = boolProp(p, "ffDgs", true);
        ffDin = boolProp(p, "ffDin", true);
        ffDas = boolProp(p, "ffDas", false);
        ffDen = boolProp(p, "ffDen", true);
        ffHdc = boolProp(p, "ffHdc", false);
        ffRbr = boolProp(p, "ffRbr", false);
        ffRsy = boolProp(p, "ffRsy", false);
        ffLit = boolProp(p, "ffLit", false);
        ffBto = boolProp(p, "ffBto", false);
        ffAsc = boolProp(p, "ffAsc", false);
        ffUdv = boolProp(p, "ffUdv", true);
        ffUmp = boolProp(p, "ffUmp", true);
        ffFdi = boolProp(p, "ffFdi", true);
        ffIib = boolProp(p, "ffIib", false);
        ffVac = boolProp(p, "ffVac", false);
        ffRen = boolProp(p, "ffRen", false);
        ffNns = boolProp(p, "ffNns", false);
        ffCustom = p.getProperty("ffCustom", "").trim();
        cfrOptions = p.getProperty("cfrOptions", "").trim();
        engineThreads = intProp(p, "engineThreads", 0);
        if (engineThreads < 0 || engineThreads > 32) engineThreads = 0;
        prefetchSize = intProp(p, "prefetchSize", 40);
        if (prefetchSize < 0 || prefetchSize > 500) prefetchSize = 40;
        prefetchEnabled = boolProp(p, "prefetchEnabled", true);
'''
rep(anchor2, load)

# 4. boolProp 辅助：放在 intProp 之后
anchor3 = '''    private static int intProp(Properties p, String key, int def) {
        try {
            return Integer.parseInt(p.getProperty(key, String.valueOf(def)).trim());
        } catch (Exception e) {
            return def;
        }
    }
'''
helper = anchor3 + '''
    /** 布尔属性读取：缺省回落默认值 */
    private static boolean boolProp(Properties p, String key, boolean def) {
        String v = p.getProperty(key);
        return v == null || v.trim().isEmpty() ? def : Boolean.parseBoolean(v.trim());
    }
'''
rep(anchor3, helper)

# 5. save：在 editorFontSize 存之后
anchor4 = '        p.setProperty("editorFontSize", String.valueOf(editorFontSize));\n'
save = anchor4 + '''        p.setProperty("ffPreset", ffPreset == null ? "default" : ffPreset);
        p.setProperty("ffDgs", String.valueOf(ffDgs));
        p.setProperty("ffDin", String.valueOf(ffDin));
        p.setProperty("ffDas", String.valueOf(ffDas));
        p.setProperty("ffDen", String.valueOf(ffDen));
        p.setProperty("ffHdc", String.valueOf(ffHdc));
        p.setProperty("ffRbr", String.valueOf(ffRbr));
        p.setProperty("ffRsy", String.valueOf(ffRsy));
        p.setProperty("ffLit", String.valueOf(ffLit));
        p.setProperty("ffBto", String.valueOf(ffBto));
        p.setProperty("ffAsc", String.valueOf(ffAsc));
        p.setProperty("ffUdv", String.valueOf(ffUdv));
        p.setProperty("ffUmp", String.valueOf(ffUmp));
        p.setProperty("ffFdi", String.valueOf(ffFdi));
        p.setProperty("ffIib", String.valueOf(ffIib));
        p.setProperty("ffVac", String.valueOf(ffVac));
        p.setProperty("ffRen", String.valueOf(ffRen));
        p.setProperty("ffNns", String.valueOf(ffNns));
        p.setProperty("ffCustom", ffCustom == null ? "" : ffCustom);
        p.setProperty("cfrOptions", cfrOptions == null ? "" : cfrOptions);
        p.setProperty("engineThreads", String.valueOf(engineThreads));
        p.setProperty("prefetchSize", String.valueOf(prefetchSize));
        p.setProperty("prefetchEnabled", prefetchEnabled ? "true" : "false");
'''
rep(anchor4, save)

io.open(p, "w", encoding="utf-8", newline="\n").write(s)
print("Config.java patched OK, len=", len(s))

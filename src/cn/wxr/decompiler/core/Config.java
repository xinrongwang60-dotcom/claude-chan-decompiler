/**
 * Config —— 全局配置与版本常量
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.9.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** 全局配置：路径探测 + config.properties 持久化 */
public final class Config {
    public static final String APP_NAME = "Claude 大小姐反编译工坊";
    public static final String VERSION = "3.19.1";
    /**
     * wxr 2026-12-05：构建标识（肉眼可辨的新旧版标记）。
     * 标题栏与「关于」弹窗直接显示，避免用户分不清桌面 exe 是不是最新。
     * 每次重打包桌面 exe 时更新。
     */
    public static final String BUILD_TAG = "20261210.07";

    /**
     * v3.4.1 支持的界面语言全集（与 MainFrame 语言菜单 / SettingsDialog 语言下拉一致）。
     * wxr 2026-12-04 fix：必须声明在 INSTANCE 之前——构造器里 isSupportedLang 会读它，
     * 声明在后会因静态初始化顺序 NPE（测试抓出）。
     */
    public static final String[] LANGS = {
            "zh", "zh-TW", "en", "ja", "ko", "fr", "de", "es", "pt", "it", "ru", "vi"};

    private static final Config INSTANCE = new Config();

    public File appDir;
    public File workRoot;
    public File engineJava;
    public File fernflowerJar;
    public File cfrJar;
    public File dex2jarJar;
    public File jadxJar;
    public volatile boolean codeDark;
    public volatile String theme;
    /** v2.9 主题迁移标记：true 后不再强制切换默认主题 */
    public volatile boolean uiPreset29;
    /** v2.9.4 外部编辑器（Notepad++ 等）路径，自动探测失败后用户手选保存 */
    public File externalEditor;
    /** v2.9.5 文件历史备份开关（默认开） */
    public volatile boolean historyEnabled = true;
    /** v2.9.5 每文件保留的"保存前"版本数（原版额外永久保留） */
    public volatile int historyKeep = 10;
    /** v2.9.5 历史目录全局总预算 MB，超了按最久未动整组淘汰 */
    public volatile int historyBudgetMB = 500;
    /** v2.9.5 历史组过期天数（距最近活动）；v3.2.0 起 0 = 永不过期（默认） */
    public volatile int historyExpireDays = 0;
    /** v3.2.0 同一文件连续保存的备份节流秒数（窗口内只记最后一次；0 = 不节流） */
    public volatile int historyThrottleSec = 30;
    /** v3.0.0 界面语言：zh/en/ja/ko（切换后重启生效） */
    public volatile String uiLanguage = "zh";
    /** v3.1.0 文件查找上次扫描目录 */
    public volatile String lastScanDir = "";
    /** v3.1.0 AI 对话框：OpenAI 兼容端点（/chat/completions 前缀） */
    public volatile String aiBaseUrl = "https://api.deepseek.com/v1";
    /** v3.1.0 AI 对话框：API Key（内存中明文，config.properties 里 v3.2.0 起混淆存储） */
    public volatile String aiApiKey = "";
    /** v3.1.0 AI 对话框：模型名（如 deepseek-chat，可空由服务端默认） */
    public volatile String aiModel = "";
    /** v3.1.0 AI 对话框权限：tool=仅本工具只读分析；full=含反编译/导出/打补丁等写操作 */
    public volatile String aiScope = "tool";
    /** v3.2.0 AI 对话上下文压缩阈值（字符数），超过自动把早期对话压缩成摘要 */
    public volatile int aiCtxLimit = 350000;
    /** v3.2.0 上次活动的 AI 会话 id（重开对话框自动恢复） */
    public volatile String aiLastChat = "";
    /** v3.4.0 AI 助手 API 协议：openai=OpenAI 兼容 chat/completions（DeepSeek/Kimi/Gemini/Groq/Ollama 等）；anthropic=Claude 官方 /v1/messages */
    public volatile String aiProto = "openai";
    /** v3.4.0 AI 助手停靠面板在主窗口右侧是否可见（重启后恢复） */
    public volatile boolean aiDockVisible = false;
    /** v3.8.0 wxr：启动时自动展开 AI 助手面板（默认 false → AI 助手默认关闭） */
    public volatile boolean aiDockAutoOpen = false;
    /** v3.4.3 AI 停靠面板宽度（拖动分隔条可调，重启后恢复） */
    public volatile int aiDockWidth = 440;
    /** v3.4.3 AI 输入区高度（对话区/输入区分隔条可调，重启后恢复） */
    public volatile int aiInputHeight = 130;
    /** v3.4.1 代码区字号（设置中心可调，范围 11~30） */
    public volatile int editorFontSize = 15;
    // v3.6.0 wxr 2026-12-04：全局界面字号（10~22）与缩放百分比（80~150），覆盖菜单/树/标签/表格/对话框
    public volatile int uiFontSize = 13;
    public volatile int uiScale = 100;
    // v3.7.0 wxr 2026-12-04：应用内更新检查（低风险版，只检查/只提示，不替换任何文件）
    /** 启动时是否自动检查更新（默认开，可在设置中心关闭） */
    public volatile boolean updateCheckEnabled = true;
    /** 上次检查时间（毫秒时间戳，0=从未检查） */
    public volatile long lastUpdateCheck = 0L;
    /** 用户选择「跳过此版本」的版本号（该版本不再自动提示） */
    public volatile String skippedVersion = "";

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

    private File propFile;
    private Integer engineMajorCache;

    public static Config get() { return INSTANCE; }

    private Config() {
        appDir = detectAppDir();
        workRoot = new File(System.getProperty("java.io.tmpdir"), "decompilercn");
        propFile = new File(appDir, "config.properties");
        Properties p = new Properties();
        if (propFile.isFile()) {
            try {
                Reader r = new InputStreamReader(new FileInputStream(propFile), StandardCharsets.UTF_8);
                try { p.load(r); } finally { r.close(); }
            } catch (IOException ignored) {
            }
        }
        engineJava = pick(p.getProperty("engineJava"));
        fernflowerJar = pick(p.getProperty("fernflowerJar"));
        cfrJar = pick(p.getProperty("cfrJar"));
        dex2jarJar = pick(p.getProperty("dex2jarJar"));
        jadxJar = pick(p.getProperty("jadxJar"));
        if (fernflowerJar == null)
            fernflowerJar = globFirst("D:\\wxr-workspace\\IntelliJ IDEA*\\plugins\\java-decompiler\\lib\\java-decompiler.jar");
        if (engineJava == null) engineJava = detectEngineJava();
        if (cfrJar == null) cfrJar = findInLib("cfr-bcv.jar");
        if (dex2jarJar == null) dex2jarJar = findInLib("dex2jar-bcv.jar");
        if (jadxJar == null) {
            File f = new File(new File(appDir, "lib"), "jadx-all.jar");
            if (f.isFile()) jadxJar = f;
            if (jadxJar == null) jadxJar = globFirst("D:\\wxr-tools\\jadx\\lib\\jadx-*-all.jar");
            if (jadxJar == null) {
                String home = System.getenv("JADX_HOME");
                if (home != null && !home.trim().isEmpty())
                    jadxJar = globFirst(home.trim() + "\\lib\\jadx-*-all.jar");
            }
        }
        codeDark = p.getProperty("codeDark", "false").equalsIgnoreCase("true");
        uiPreset29 = "true".equals(p.getProperty("uiPreset29"));
        externalEditor = pick(p.getProperty("externalEditor"));
        historyEnabled = !"false".equalsIgnoreCase(p.getProperty("historyEnabled"));
        historyKeep = intProp(p, "historyKeep", 10);
        historyBudgetMB = intProp(p, "historyBudgetMB", 500);
        historyExpireDays = intProp(p, "historyExpireDays", 0); // v3.2.0 默认 0=永不过期
        historyThrottleSec = intProp(p, "historyThrottleSec", 30);
        String lang = p.getProperty("uiLanguage");
        uiLanguage = (lang == null || lang.trim().isEmpty()) ? "zh" : lang.trim();
        // wxr 2026-12-04 v3.4.1 修复：旧白名单只有 4 语言，fr/de/es 等 8 语言重启会被
        // 重置回中文（"改完下次点开就没"）。改用 LANGS 全集校验（忽略大小写）并规范写法。
        String langNorm = normalizeLang(uiLanguage);
        uiLanguage = langNorm == null ? "zh" : langNorm;
        String scan = p.getProperty("lastScanDir");
        lastScanDir = scan == null ? "" : scan.trim();
        String base = p.getProperty("aiBaseUrl");
        aiBaseUrl = (base == null || base.trim().isEmpty()) ? "https://api.deepseek.com/v1" : base.trim();
        String key = p.getProperty("aiApiKey");
        aiApiKey = key == null ? "" : deobfKey(key.trim());
        String model = p.getProperty("aiModel");
        aiModel = model == null ? "" : model.trim();
        String scope = p.getProperty("aiScope");
        aiScope = "full".equalsIgnoreCase(scope == null ? "" : scope.trim()) ? "full" : "tool";
        aiCtxLimit = intProp(p, "aiCtxLimit", 350000);
        String lc = p.getProperty("aiLastChat");
        aiLastChat = lc == null ? "" : lc.trim();
        String proto = p.getProperty("aiProto");
        aiProto = "anthropic".equalsIgnoreCase(proto == null ? "" : proto.trim()) ? "anthropic" : "openai";
        aiDockVisible = "true".equalsIgnoreCase(p.getProperty("aiDockVisible"));
        aiDockAutoOpen = "true".equalsIgnoreCase(p.getProperty("aiDockAutoOpen"));
        aiDockWidth = intProp(p, "aiDockWidth", 440);
        if (aiDockWidth < 280) aiDockWidth = 280;
        aiInputHeight = intProp(p, "aiInputHeight", 130);
        if (aiInputHeight < 64) aiInputHeight = 64;
        editorFontSize = intProp(p, "editorFontSize", 15);
        uiFontSize = intProp(p, "uiFontSize", 13);
        if (uiFontSize < 10 || uiFontSize > 22) uiFontSize = 13;
        uiScale = intProp(p, "uiScale", 100);
        if (uiScale < 80 || uiScale > 150) uiScale = 100;
        if (editorFontSize < 11 || editorFontSize > 30) editorFontSize = 15;
        // v3.5.0 引擎参数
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
        // v3.7.0 wxr：更新检查配置
        updateCheckEnabled = boolProp(p, "updateCheckEnabled", true);
        lastUpdateCheck = longProp(p, "lastUpdateCheck", 0L);
        String sv = p.getProperty("skippedVersion");
        skippedVersion = sv == null ? "" : sv.trim();
        theme = p.getProperty("theme");
        if (theme == null || theme.trim().isEmpty()) {
            // wxr 2026-12-06：软件默认主题改为浅色（白色），用户可在顶栏随时切换。
            theme = "light";
        } else if (!uiPreset29) {
            // v2.9 一次性迁移：旧主题统一切到新默认「极光」，此后尊重用户自己的选择
            theme = "aurora";
            uiPreset29 = true;
            try { save(); } catch (IOException ignored) { /* 配置落盘失败不阻断主流程 */ }
        }
    }

    private static File pick(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        return new File(s.trim());
    }

    /**
     * 语言规范化：命中白名单就返回标准写法（zh-tw → zh-TW），否则返回 null。
     * wxr 2026-12-04 v3.4.1：忽略大小写；API 写入与本地读取共用，避免两处白名单漂移。
     */
    public static String normalizeLang(String l) {
        if (l == null) return null;
        String s = l.trim();
        for (String x : LANGS) if (x.equalsIgnoreCase(s)) return x;
        return null;
    }

    /** 语言代码是否在支持全集内（zh-TW 也认 zh-tw）。 */
    public static boolean isSupportedLang(String l) {
        return normalizeLang(l) != null;
    }

    /** 主题规范化：只认 light/dark/aurora，统一小写返回；非法值返回 null。 */
    public static String normalizeTheme(String t) {
        if (t == null) return null;
        String s = t.trim().toLowerCase(Locale.ROOT);
        return s.equals("light") || s.equals("dark") || s.equals("aurora") ? s : null;
    }

    /** 主题白名单：API 写入与本地配置读取共用，防脏值落到 config.properties */
    public static boolean isSupportedTheme(String t) {
        return normalizeTheme(t) != null;
    }

    /** 整数属性读取：缺省/非法回落默认值（历史备份设置用） */
    private static int intProp(Properties p, String key, int def) {
        try {
            return Integer.parseInt(p.getProperty(key, String.valueOf(def)).trim());
        } catch (Exception e) {
            return def;
        }
    }

    /** 长整数属性读取：缺省/非法回落默认值（更新检查时间戳用） */
    private static long longProp(Properties p, String key, long def) {
        try {
            return Long.parseLong(p.getProperty(key, String.valueOf(def)).trim());
        } catch (Exception e) {
            return def;
        }
    }

    /** 布尔属性读取：缺省回落默认值 */
    private static boolean boolProp(Properties p, String key, boolean def) {
        String v = p.getProperty(key);
        return v == null || v.trim().isEmpty() ? def : Boolean.parseBoolean(v.trim());
    }

    public synchronized void save() throws IOException {
        Properties p = new Properties();
        if (engineJava != null) p.setProperty("engineJava", engineJava.getAbsolutePath());
        if (fernflowerJar != null) p.setProperty("fernflowerJar", fernflowerJar.getAbsolutePath());
        if (cfrJar != null) p.setProperty("cfrJar", cfrJar.getAbsolutePath());
        if (dex2jarJar != null) p.setProperty("dex2jarJar", dex2jarJar.getAbsolutePath());
        if (jadxJar != null) p.setProperty("jadxJar", jadxJar.getAbsolutePath());
        if (externalEditor != null) p.setProperty("externalEditor", externalEditor.getAbsolutePath());
        p.setProperty("historyEnabled", String.valueOf(historyEnabled));
        p.setProperty("historyKeep", String.valueOf(historyKeep));
        p.setProperty("historyBudgetMB", String.valueOf(historyBudgetMB));
        p.setProperty("historyExpireDays", String.valueOf(historyExpireDays));
        p.setProperty("historyThrottleSec", String.valueOf(historyThrottleSec));
        // wxr 2026-12-04 v3.4.1：语言存盘统一规范写法（zh-tw → zh-TW），与加载侧一致
        String langOut = uiLanguage == null ? "zh" : uiLanguage;
        for (String s : LANGS) {
            if (s.equalsIgnoreCase(langOut)) { langOut = s; break; }
        }
        p.setProperty("uiLanguage", langOut);
        p.setProperty("lastScanDir", lastScanDir == null ? "" : lastScanDir);
        p.setProperty("aiBaseUrl", aiBaseUrl == null ? "" : aiBaseUrl);
        p.setProperty("aiApiKey", obfKey(aiApiKey == null ? "" : aiApiKey));
        p.setProperty("aiModel", aiModel == null ? "" : aiModel);
        p.setProperty("aiScope", "full".equals(aiScope) ? "full" : "tool");
        p.setProperty("aiCtxLimit", String.valueOf(aiCtxLimit));
        p.setProperty("aiLastChat", aiLastChat == null ? "" : aiLastChat);
        p.setProperty("aiProto", "anthropic".equals(aiProto) ? "anthropic" : "openai");
        p.setProperty("aiDockVisible", aiDockVisible ? "true" : "false");
        p.setProperty("aiDockAutoOpen", aiDockAutoOpen ? "true" : "false");
        p.setProperty("aiDockWidth", String.valueOf(aiDockWidth));
        p.setProperty("aiInputHeight", String.valueOf(aiInputHeight));
        p.setProperty("editorFontSize", String.valueOf(editorFontSize));
        p.setProperty("uiFontSize", String.valueOf(uiFontSize));
        p.setProperty("uiScale", String.valueOf(uiScale));
        p.setProperty("updateCheckEnabled", String.valueOf(updateCheckEnabled));
        p.setProperty("lastUpdateCheck", String.valueOf(lastUpdateCheck));
        p.setProperty("skippedVersion", skippedVersion == null ? "" : skippedVersion);
        p.setProperty("ffPreset", ffPreset == null ? "default" : ffPreset);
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
        p.setProperty("codeDark", codeDark ? "true" : "false");
        p.setProperty("theme", theme == null ? "light" : theme);
        p.setProperty("uiPreset29", uiPreset29 ? "true" : "false");
        engineMajorCache = null; // 路径可能已改，清掉版本缓存
        Writer w = new OutputStreamWriter(new FileOutputStream(propFile), StandardCharsets.UTF_8);
        try { p.store(w, "Claude 大小姐反编译工坊 配置（路径可手工修改）"); } finally { w.close(); }
    }

    /** 引擎运行时 java 的大版本；失败返回 -1 */
    public synchronized int engineJavaMajor() {
        if (engineMajorCache != null) return engineMajorCache.intValue();
        int v = majorOf(engineJava);
        engineMajorCache = Integer.valueOf(v);
        return v;
    }

    // ---------- v3.2.0 API Key 本地混淆（XOR + Base64，防一眼明文；非加密） ----------

    private static final char[] OBF_MARK = {'e', 'n', 'c', '1', ':'};
    private static final byte[] OBF_XOR = "ClaudeChan-v3.2".getBytes(StandardCharsets.UTF_8);

    /** 存盘：非空 Key 混淆为 enc1:...；已混淆或为空原样返回 */
    static String obfKey(String plain) {
        if (plain == null || plain.isEmpty() || isObf(plain)) return plain == null ? "" : plain;
        byte[] raw = plain.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < raw.length; i++) raw[i] ^= OBF_XOR[i % OBF_XOR.length];
        return new String(OBF_MARK) + java.util.Base64.getEncoder().encodeToString(raw);
    }

    /** 读盘：enc1: 前缀则还原明文；旧版明文 Key 兼容原样返回 */
    static String deobfKey(String stored) {
        if (stored == null || stored.isEmpty() || !isObf(stored)) return stored == null ? "" : stored;
        try {
            byte[] raw = java.util.Base64.getDecoder().decode(stored.substring(5));
            for (int i = 0; i < raw.length; i++) raw[i] ^= OBF_XOR[i % OBF_XOR.length];
            return new String(raw, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return ""; // 损坏不回明文，宁可让用户重填
        }
    }

    private static boolean isObf(String s) {
        if (s.length() < 5) return false;
        for (int i = 0; i < 5; i++) if (s.charAt(i) != OBF_MARK[i]) return false;
        return true;
    }

    /** 执行 java -version 解析大版本（1.8 → 8） */
    public static int majorOf(File javaExe) {
        if (javaExe == null || !javaExe.isFile()) return -1;
        try {
            ProcessBuilder pb = new ProcessBuilder(javaExe.getAbsolutePath(), "-version");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            StringBuilder sb = new StringBuilder();
            Reader r = new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8);
            try {
                char[] buf = new char[512];
                int n;
                while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            } finally { r.close(); }
            p.waitFor(10, TimeUnit.SECONDS);
            String out = sb.toString();
            int i = out.indexOf("version \"");
            if (i < 0) return -1;
            i += 9;
            int j = i;
            while (j < out.length() && Character.isDigit(out.charAt(j))) j++;
            if (j <= i) return -1;
            int first = Integer.parseInt(out.substring(i, j));
            if (first == 1) { // 1.8.0 风格
                if (j + 1 < out.length() && out.charAt(j) == '.' && Character.isDigit(out.charAt(j + 1))) {
                    int m = j + 1;
                    while (m < out.length() && Character.isDigit(out.charAt(m))) m++;
                    return Integer.parseInt(out.substring(j + 1, m));
                }
                return first;
            }
            return first;
        } catch (Exception e) {
            return -1;
        }
    }

    private static File detectEngineJava() {
        File f = globFirst("D:\\wxr-workspace\\IntelliJ IDEA*\\jbr\\bin\\java.exe");
        if (f == null) f = globFirst("D:\\jdk17\\*\\bin\\java.exe");
        if (f == null) f = globFirst("D:\\jdk8\\*\\bin\\java.exe");
        // wxr 2026-12-04 v3.8.0 修复（跨平台）：原来这里只找 "java.home/bin/java.exe"。
        // Linux / macOS 上没有 .exe 后缀（只有 java），所以在 CI（ubuntu-latest）上
        // engineJava 必然是 null → CFR / Fernflower 全部判定「不可用」
        // → 桥接层打开工程直接 500「未找到 Fernflower 内核」。
        // 这是 v3.8.0 首次 CI 失败的真正根因，不是路径分隔符问题。
        f = findJavaInHome(System.getProperty("java.home"));
        if (f == null) f = findJavaInHome(System.getenv("JAVA_HOME"));
        return f;
    }

    /**
     * 在一个 JDK/JRE 根目录下找 java 可执行文件。
     * Windows 是 bin/java.exe，Linux/macOS 是 bin/java，两种都试。
     * 顺带处理 JRE 布局（&lt;home&gt;/jre/bin/java）。
     */
    private static File findJavaInHome(String home) {
        if (home == null || home.trim().isEmpty()) return null;
        File[] cands = {
                new File(new File(home.trim(), "bin"), "java.exe"),
                new File(new File(home.trim(), "bin"), "java"),
                new File(new File(new File(home.trim(), "jre"), "bin"), "java.exe"),
                new File(new File(new File(home.trim(), "jre"), "bin"), "java"),
        };
        for (File c : cands) {
            try {
                if (c.isFile()) return c.getCanonicalFile();
            } catch (IOException ignored) {
                if (c.isFile()) return c.getAbsoluteFile();
            }
        }
        return null;
    }

    /**
     * v3.8.0 wxr：在 lib 目录里找引擎 jar。
     *
     * 两个坑一起修：
     * 1) 不能用 "lib\\xxx.jar" 这种 Windows 反斜杠写法。
     *    反斜杠在 Linux/macOS 上不是路径分隔符，File 会把它当普通字符，
     *    拼出 "…/lib\cfr-bcv.jar" 这种永远不存在的路径 → 引擎全部不可用。
     *    症状：CI（ubuntu-latest）上搜索接口 500「未找到 Fernflower 内核」，
     *    而本机（Windows + 装了 IntelliJ）完全正常——典型的环境依赖型 bug。
     * 2) 不能只找 appDir/lib 一种位置。appDir 由 classpath 推断：
     *    - 发布版：jar 在 dist/ 下 → appDir = dist → dist/lib/xxx.jar ✓
     *    - 源码运行（CI 测试、开发）：classpath 是 build/ → appDir = build
     *      → build/lib/xxx.jar 不存在，但项目根的 lib/xxx.jar 才是引擎本体。
     *    所以这里按候选列表逐个找，找到就返回。
     */
    private File findInLib(String jarName) {
        File[] libDirs = new File[] {
                new File(appDir, "lib"),
                // wxr 2026-12-04：File 只有 (File,String) 两参构造，
                // 不能写 new File(appDir, "..", "lib") —— 那是 3 个参数，编译不过。
                new File(new File(appDir, ".."), "lib"),
                new File(new File(new File(appDir, ".."), ".."), "lib"),
                new File(System.getProperty("user.dir", "."), "lib"),
        };
        for (File d : libDirs) {
            File f = new File(d, jarName);
            try {
                if (f.isFile()) return f.getCanonicalFile();
            } catch (IOException ignored) {
                if (f.isFile()) return f.getAbsoluteFile();
            }
        }
        return null;
    }

    private static File detectAppDir() {
        String home = System.getProperty("decompilercn.home");
        if (home != null && !home.isEmpty()) return new File(home);
        try {
            File src = new File(Config.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (src.isFile()) return src.getParentFile();
            return src;
        } catch (Exception e) {
            return new File(System.getProperty("user.dir"));
        }
    }

    /** 简单通配符路径匹配：段内支持 *，返回第一个存在的文件 */
    static File globFirst(String pattern) {
        String[] seg = pattern.split("\\\\");
        List<File> level = new ArrayList<File>();
        File root0 = new File(seg[0]);
        if (seg[0].matches("^[A-Za-z]:$")) root0 = new File(seg[0] + "\\"); // "D:" → 盘根
        level.add(root0);
        for (int i = 1; i < seg.length; i++) {
            String s = seg[i];
            boolean wild = s.indexOf('*') >= 0;
            List<File> next = new ArrayList<File>();
            for (File base : level) {
                if (wild) {
                    File[] ch = base.listFiles();
                    if (ch != null)
                        for (File c : ch)
                            if (matches(c.getName(), s)) next.add(c);
                } else {
                    File c = new File(base, s);
                    if (c.exists()) next.add(c);
                }
            }
            if (next.isEmpty()) return null;
            level = next;
        }
        for (File f : level)
            if (f.isFile()) return f;
        return null;
    }

    private static boolean matches(String name, String pat) {
        // 保留尾部空段再拼正则，支持 前缀*/ *后缀 / 中*间
        String[] parts = pat.split("\\*", -1);
        StringBuilder b = new StringBuilder("^");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) b.append(".*");
            b.append(java.util.regex.Pattern.quote(parts[i]));
        }
        b.append('$');
        return name.matches(b.toString());
    }
}

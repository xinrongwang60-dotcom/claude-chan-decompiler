package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.Properties;

/**
 * 多语言支持（v3.0.0）：GUI 文案统一从这里取。
 *
 * 资源文件：
 *   res/i18n/messages.properties        中文（默认/回退基准）
 *   res/i18n/messages_en.properties     英文
 *   res/i18n/messages_ja.properties     日文
 *   res/i18n/messages_ko.properties     韩文
 *
 * 加载顺序：先装默认中文包 → 再叠加 Config.uiLanguage 对应语言包（缺失的 key 自动回落中文）。
 * 查找顺序：classpath（jar 内）→ appDir/res/i18n（exe 旁，便于用户手工改文案）。
 * t(key) 找不到时原样返回 key，因此资源缺失不会让界面出现空白。
 *
 * 作者 wxr，日期 2026-12-03。
 */
public final class I18n {

    private static volatile Properties props = new Properties();

    private I18n() {
    }

    static {
        reload();
    }

    /** 当前语言代码（zh/en/ja/ko），与 Config.uiLanguage 一致 */
    public static String lang() {
        String l = Config.get().uiLanguage;
        return l == null || l.trim().isEmpty() ? "zh" : l.trim();
    }

    /** 语言切换后重载文案（主流程：写配置 → 重启生效；也支持同 JVM 内即时切换） */
    public static void reload() {
        Properties merged = new Properties();
        // 1) 默认中文包（回退基准）
        loadInto(merged, "");
        // 2) 叠加目标语言包（非中文时）
        String lang = lang();
        if (!"zh".equalsIgnoreCase(lang)) {
            loadInto(merged, "_" + lang);
        }
        props = merged;
    }

    /** 从 classpath 与 appDir 两处尝试加载一个语言包，合并进 merged */
    private static void loadInto(Properties merged, String suffix) {
        String rel = "res/i18n/messages" + suffix + ".properties";
        // a) classpath（jar 内 / build 目录）
        InputStream in = I18n.class.getClassLoader().getResourceAsStream(rel);
        if (in != null) {
            try {
                try { merged.load(new InputStreamReader(in, StandardCharsets.UTF_8)); } finally { in.close(); }
            } catch (Exception ignored) {
            }
        }
        // b) appDir/res/i18n（解包部署或用户手改的副本，优先级更高，覆盖 classpath 值）
        try {
            File f = new File(Config.get().appDir, rel.replace('/', File.separatorChar));
            if (f.isFile()) {
                InputStream in2 = new FileInputStream(f);
                try { merged.load(new InputStreamReader(in2, StandardCharsets.UTF_8)); } finally { in2.close(); }
            }
        } catch (Exception ignored) {
        }
    }

    /** 取文案：无译文时回退默认中文，再无则原样返回 key */
    public static String t(String key) {
        String v = props.getProperty(key);
        return v != null ? v : key;
    }

    /** 带参数取文案（MessageFormat 占位 {0} {1}…；资源里请避免单引号） */
    public static String tf(String key, Object... args) {
        String v = props.getProperty(key);
        if (v == null) v = key;
        try {
            return MessageFormat.format(v, args);
        } catch (Exception e) {
            return v;
        }
    }
}

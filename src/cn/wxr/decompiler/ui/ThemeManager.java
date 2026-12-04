/**
 * ThemeManager —— 主题色板管理（昼/夜/导入）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.MiniJson;

import java.awt.Color;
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
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * 主题管理：内置 4 套配色 + 导入 IntelliJ IDEA .theme.json（只取颜色，不跑插件）。
 * 配色写入 ModernUI 的静态色板；切换主题由 MainFrame 重建窗口完成。
 */
public final class ThemeManager {

    public static final class Palette {
        public final String id;
        public final String name;
        public final boolean dark;
        public final Color bg, surface, surface2, border, text, muted, accent, accentSoft, select;
        public final Color editorBg, editorSelect;
        public String source = "";

        Palette(String id, String name, boolean dark,
                Color bg, Color surface, Color surface2, Color border, Color text, Color muted,
                Color accent, Color accentSoft, Color select, Color editorBg, Color editorSelect) {
            this.id = id;
            this.name = name;
            this.dark = dark;
            this.bg = bg;
            this.surface = surface;
            this.surface2 = surface2;
            this.border = border;
            this.text = text;
            this.muted = muted;
            this.accent = accent;
            this.accentSoft = accentSoft;
            this.select = select;
            this.editorBg = editorBg;
            this.editorSelect = editorSelect;
        }

        public boolean isCustom() {
            return id.startsWith("idea-");
        }
    }

    private static final List<Palette> BUILTINS = new ArrayList<Palette>();
    private static Palette override;

    static {
        // v2.9 新默认主题：极光系（靛蓝强调 + 石墨底），旧珊瑚系保留可随时切回
        BUILTINS.add(new Palette("aurora", I18n.t("ThemeManager.s570"), false,
                c(0xF3F5FA), c(0xFFFFFF), c(0xE9EDF6), c(0xD5DCEA), c(0x1B2431), c(0x6B7686),
                c(0x4F6BED), c(0xE3E9FF), c(0xE3E9FF), c(0xFFFFFF), c(0xC8D4FF)));
        BUILTINS.add(new Palette("aurora-night", I18n.t("ThemeManager.s571"), true,
                c(0x0D1117), c(0x161B22), c(0x1F2630), c(0x30363D), c(0xE6EDF3), c(0x8B949E),
                c(0x58A6FF), c(0x1C3A5E), c(0x223047), c(0x0D1117), c(0x264F78)));
        BUILTINS.add(new Palette("coral-dark", I18n.t("ThemeManager.s572"), true,
                c(0x16181D), c(0x1F2228), c(0x272B33), c(0x353A44), c(0xE6E8EC), c(0x9AA1AC),
                c(0xE07B5F), c(0x4A2F28), c(0x3A332E), c(0x17191F), c(0x5A3A30)));
        BUILTINS.add(new Palette("coral-light", I18n.t("ThemeManager.s573"), false,
                c(0xF6F4F1), c(0xFFFFFF), c(0xF0EDE8), c(0xE2DDD6), c(0x24262B), c(0x7A7F88),
                c(0xD96C4B), c(0xFBEAE3), c(0xFBEAE3), c(0xFFFFFF), c(0xF3D3C7)));
        BUILTINS.add(new Palette("sakura", I18n.t("ThemeManager.s574"), false,
                c(0xFBF3F5), c(0xFFFFFF), c(0xF7E9EE), c(0xEAD3DB), c(0x33262B), c(0x8C737D),
                c(0xD96A8C), c(0xFBDEE8), c(0xF7D9E3), c(0xFFFDFE), c(0xF7CFDC)));
        BUILTINS.add(new Palette("teal", I18n.t("ThemeManager.s575"), true,
                c(0x0F1719), c(0x162125), c(0x1C2A2F), c(0x2C3E44), c(0xE3EDEF), c(0x8FA3A8),
                c(0x4FB3C6), c(0x1E3A41), c(0x21424A), c(0x101A1D), c(0x244852)));
    }

    private ThemeManager() {
    }

    private static Color c(int rgb) {
        return new Color(rgb);
    }

    public static List<Palette> builtins() {
        return Collections.unmodifiableList(BUILTINS);
    }

    public static Palette builtin(String id) {
        for (Palette p : BUILTINS) if (p.id.equals(id)) return p;
        return BUILTINS.get(0); // aurora
    }

    /** 测试/命令行用：临时覆盖当前配色（不写配置） */
    public static void setOverride(Palette p) {
        override = p;
    }

    public static String currentId() {
        if (override != null) return override.id;
        String id = Config.get().theme;
        return id == null || id.isEmpty() ? "aurora" : id;
    }

    public static Palette current() {
        if (override != null) return override;
        return resolve(currentId());
    }

    /** 启动时调用：把当前主题色板灌进 UIManager，并同步代码区夜间标记 */
    public static void applyStartup() {
        Palette p = current();
        Config.get().codeDark = p.dark;
        ModernUI.apply(p);
    }

    public static Palette resolve(String id) {
        if (id == null || id.isEmpty()) id = "aurora";
        for (Palette p : BUILTINS) if (p.id.equals(id)) return p;
        File f = new File(themeDir(), id + ".properties");
        if (f.isFile()) {
            Palette p = loadCustom(f, id);
            if (p != null) return p;
        }
        return builtin("aurora");
    }

    /** 内置 + 用户导入的主题（themes/*.properties） */
    public static List<Palette> allThemes() {
        List<Palette> all = new ArrayList<Palette>(BUILTINS);
        File dir = themeDir();
        File[] fs = dir.listFiles();
        if (fs != null) {
            List<Palette> custom = new ArrayList<Palette>();
            for (File f : fs) {
                String n = f.getName();
                if (!f.isFile() || !n.toLowerCase(Locale.ROOT).endsWith(".properties")) continue;
                String id = n.substring(0, n.length() - ".properties".length());
                if (id.isEmpty() || !id.startsWith("idea-")) continue;
                Palette p = loadCustom(f, id);
                if (p != null) custom.add(p);
            }
            Collections.sort(custom, new Comparator<Palette>() {
                public int compare(Palette a, Palette b) {
                    return a.name.compareToIgnoreCase(b.name);
                }
            });
            all.addAll(custom);
        }
        return all;
    }

    public static File themeDir() {
        File d = new File(Config.get().appDir, "themes");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    // ---------- 导入 IDEA .theme.json ----------

    /**
     * 解析 IDEA 主题 JSON，取常用 UI/编辑器颜色映射成色板。
     * 插件 jar 里的主题无法直接运行，这里只读颜色定义文件。
     */
    public static Palette fromIdeaTheme(File f) throws IOException {
        String text;
        try {
            text = readText(f);
        } catch (IOException e) {
            throw new IOException(I18n.t("ThemeManager.s576") + e.getMessage());
        }
        Object rootObj;
        try {
            rootObj = MiniJson.parse(text);
        } catch (RuntimeException e) {
            throw new IOException(I18n.t("ThemeManager.s577") + e.getMessage());
        }
        if (!(rootObj instanceof Map)) throw new IOException(I18n.t("ThemeManager.s578"));
        Map<?, ?> root = (Map<?, ?>) rootObj;
        Object darkObj = root.get("dark");
        boolean explicitDark = darkObj instanceof Boolean && ((Boolean) darkObj).booleanValue();

        Color bg = firstColor(root, "ui/*/background", "ui/Panel/background", "ui/Editor/background",
                "colors/Panel.background", "colors/Editor.background", "colors/Tree.background",
                "colors/TextField.background", "colors/List.background");
        if (bg == null) throw new IOException("没找到背景色（ui.*.background / colors.Panel.background）");
        Color fg = firstColor(root, "ui/*/foreground", "ui/Panel/foreground", "ui/Label/foreground",
                "colors/Editor.foreground", "colors/Label.foreground", "colors/Tree.foreground",
                "colors/TextField.foreground");
        boolean dark = explicitDark || luminance(bg) < 0.45;
        if (fg == null) fg = dark ? c(0xE6E8EC) : c(0x24262B);
        if (Math.abs(luminance(bg) - luminance(fg)) < 0.18)
            fg = luminance(bg) > 0.5 ? c(0x24262B) : c(0xE6E8EC);

        Color surface = firstColor(root, "ui/Panel/background", "ui/*/background", "colors/Panel.background");
        if (surface == null) surface = bg;
        Color editorBg = firstColor(root, "colors/Editor.background", "ui/Editor/background", "colors/TextField.background");
        if (editorBg == null) editorBg = bg;
        Color accent = firstColor(root, "colors/Link.activeForeground", "colors/Focus.color",
                "ui/Component/focusColor", "ui/*/focusColor", "colors/Tree.selectionBackground",
                "ui/*/selectionBackground", "colors.Selection.background");
        if (accent == null) accent = dark ? c(0xE07B5F) : c(0xD96C4B);
        Color selection = firstColor(root, "colors/Tree.selectionBackground", "ui/*/selectionBackground",
                "colors/List.selectionBackground", "colors/Editor.selectionBackground");
        Color editorSelect = firstColor(root, "colors/Editor.selectionBackground", "colors/Selection.background");
        if (editorSelect == null) editorSelect = mix(accent, editorBg, dark ? 0.72f : 0.82f);

        Color surface2 = mix(surface, fg, dark ? 0.10f : 0.06f);
        if (same(surface2, surface)) surface2 = mix(surface, fg, 0.12f);
        Color border = mix(surface, fg, dark ? 0.24f : 0.16f);
        Color muted = mix(fg, bg, 0.40f);
        Color accentSoft = mix(accent, surface, dark ? 0.74f : 0.84f);
        Color select = selection != null ? selection : accentSoft;

        String name = stringOf(root.get("name"));
        if (name == null || name.trim().isEmpty()) name = stripExt(f.getName());
        String id = customId(f);
        Palette p = new Palette(id, name.trim() + "（IDEA）", dark,
                bg, surface, surface2, border, fg, muted, accent, accentSoft, select, editorBg, editorSelect);
        p.source = f.getAbsolutePath();
        return p;
    }

    /** 把导入的主题持久化到 themes/<id>.properties */
    public static void saveCustom(Palette p) throws IOException {
        File dir = themeDir();
        File f = new File(dir, p.id + ".properties");
        Properties props = new Properties();
        props.setProperty("name", p.name);
        props.setProperty("dark", p.dark ? "true" : "false");
        props.setProperty("source", p.source == null ? "" : p.source);
        props.setProperty("bg", hex(p.bg));
        props.setProperty("surface", hex(p.surface));
        props.setProperty("surface2", hex(p.surface2));
        props.setProperty("border", hex(p.border));
        props.setProperty("text", hex(p.text));
        props.setProperty("muted", hex(p.muted));
        props.setProperty("accent", hex(p.accent));
        props.setProperty("accentSoft", hex(p.accentSoft));
        props.setProperty("select", hex(p.select));
        props.setProperty("editorBg", hex(p.editorBg));
        props.setProperty("editorSelect", hex(p.editorSelect));
        Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
        try {
            props.store(w, "Claude Chan theme (imported from IDEA .theme.json)");
        } finally {
            w.close();
        }
    }

    private static Palette loadCustom(File f, String id) {
        Properties p = new Properties();
        try {
            Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8);
            try {
                p.load(r);
            } finally {
                r.close();
            }
            String name = p.getProperty("name", id);
            boolean dark = "true".equalsIgnoreCase(p.getProperty("dark", "false"));
            Palette pal = new Palette(id, name, dark,
                    colorOrDefault(p.getProperty("bg"), dark ? 0x16181D : 0xF6F4F1),
                    colorOrDefault(p.getProperty("surface"), dark ? 0x1F2228 : 0xFFFFFF),
                    colorOrDefault(p.getProperty("surface2"), dark ? 0x272B33 : 0xF0EDE8),
                    colorOrDefault(p.getProperty("border"), dark ? 0x353A44 : 0xE2DDD6),
                    colorOrDefault(p.getProperty("text"), dark ? 0xE6E8EC : 0x24262B),
                    colorOrDefault(p.getProperty("muted"), dark ? 0x9AA1AC : 0x7A7F88),
                    colorOrDefault(p.getProperty("accent"), dark ? 0xE07B5F : 0xD96C4B),
                    colorOrDefault(p.getProperty("accentSoft"), dark ? 0x4A2F28 : 0xFBEAE3),
                    colorOrDefault(p.getProperty("select"), dark ? 0x3A332E : 0xFBEAE3),
                    colorOrDefault(p.getProperty("editorBg"), dark ? 0x17191F : 0xFFFFFF),
                    colorOrDefault(p.getProperty("editorSelect"), dark ? 0x5A3A30 : 0xF3D3C7));
            pal.source = p.getProperty("source", "");
            return pal;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- 工具 ----------

    private static Color colorOrDefault(String v, int fallback) {
        Color c = parseColor(v);
        return c != null ? c : c(fallback);
    }

    private static String readText(File f) throws IOException {
        if (!f.isFile()) throw new IOException(I18n.t("ThemeManager.s579") + f);
        if (f.length() > 8L * 1024 * 1024) throw new IOException(I18n.t("ThemeManager.s580"));
        StringBuilder b = new StringBuilder();
        Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8);
        try {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) > 0) b.append(buf, 0, n);
        } finally {
            r.close();
        }
        return b.toString();
    }

    /** 按路径取颜色：ui/*\/background 表示 ui 下任意组件的 background */
    private static Color firstColor(Map<?, ?> root, String... paths) {
        for (String path : paths) {
            Object v = at(root, path.split("/"));
            Color c = parseColor(v instanceof String ? (String) v : null);
            if (c != null) return c;
        }
        return null;
    }

    private static Object at(Map<?, ?> root, String[] seg) {
        Object cur = root;
        for (String s : seg) {
            if (!(cur instanceof Map)) return null;
            Map<?, ?> m = (Map<?, ?>) cur;
            if ("*".equals(s)) {
                // ui/*/x：遍历所有子 map，返回第一个带 x 的值
                int idx = indexOf(seg, s);
                if (idx + 1 >= seg.length) return null;
                String key = seg[idx + 1];
                for (Object v : m.values()) {
                    if (v instanceof Map) {
                        Object x = ((Map<?, ?>) v).get(key);
                        if (x != null) return x;
                    }
                }
                return null;
            }
            cur = m.get(s);
        }
        return cur;
    }

    private static int indexOf(String[] arr, String s) {
        for (int i = 0; i < arr.length; i++) if (arr[i].equals(s)) return i;
        return -1;
    }

    private static String stringOf(Object o) {
        return o instanceof String ? (String) o : null;
    }

    private static String stripExt(String name) {
        int i = name.toLowerCase(Locale.ROOT).indexOf(".theme.json");
        if (i > 0) return name.substring(0, i);
        i = name.lastIndexOf('.');
        return i > 0 ? name.substring(0, i) : name;
    }

    private static String customId(File f) {
        String base = stripExt(f.getName()).toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder("idea-");
        boolean lossy = false;
        for (int i = 0; i < base.length(); i++) {
            char ch = base.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) b.append(ch);
            else if (ch == '-' || ch == '_') b.append('-');
            else lossy = true;
        }
        while (b.length() > 5 && b.charAt(b.length() - 1) == '-') b.setLength(b.length() - 1);
        if (b.length() <= 5) {
            b.append("imported");
            lossy = true;
        }
        if (lossy) b.append('-').append(Integer.toHexString(base.hashCode()));
        return b.toString();
    }

    public static Color parseColor(String v) {
        if (v == null) return null;
        String s = v.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() == 3) {
            s = "" + s.charAt(0) + s.charAt(0) + s.charAt(1) + s.charAt(1) + s.charAt(2) + s.charAt(2);
        }
        if (s.length() != 6 && s.length() != 8) return null;
        try {
            long n = Long.parseLong(s, 16);
            // IDEA 8 位颜色按 AARRGGBB，透明度丢弃
            int r = (int) ((n >> 16) & 0xFF);
            int g = (int) ((n >> 8) & 0xFF);
            int b = (int) (n & 0xFF);
            if (s.length() == 8) {
                int a = (int) ((n >> 24) & 0xFF);
                int rr = (int) ((n >> 16) & 0xFF), gg = (int) ((n >> 8) & 0xFF), bb = (int) (n & 0xFF);
                // AARRGGBB 时上面取的就是 RGB，无需再换；保留以防未来格式差异
                if (a == 0 && rr == 0 && gg == 0 && bb == 0) return null;
            }
            return new Color(r, g, b);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String hex(Color c) {
        return String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
    }

    static Color mix(Color a, Color b, float t) {
        return new Color(
                clamp((int) (a.getRed() + (b.getRed() - a.getRed()) * t)),
                clamp((int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t)),
                clamp((int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t)));
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static boolean same(Color a, Color b) {
        return a.getRGB() == b.getRGB();
    }

    public static double luminance(Color c) {
        return 0.2126 * lin(c.getRed() / 255.0) + 0.7152 * lin(c.getGreen() / 255.0)
                + 0.0722 * lin(c.getBlue() / 255.0);
    }

    private static double lin(double v) {
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }
}

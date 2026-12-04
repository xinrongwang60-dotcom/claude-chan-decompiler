# -*- coding: utf-8 -*-
# wxr 2026-12-04 v3.6.0：ModernUI 全局字号/缩放（按 Config.uiFontSize/uiScale），并即时应用到已开组件树
import io

P = r'D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\ui\ModernUI.java'
s = io.open(P, encoding='utf-8').read()
orig = s

# 1) apply() 中的基准字体：从 Config 读取，按 scale 缩放
old = '''        Font base = new Font("Microsoft YaHei UI", Font.PLAIN, 13);
        Font bold = new Font("Microsoft YaHei UI", Font.BOLD, 13);'''
new = '''        // v3.6.0 wxr：全局字号/缩放按设置中心配置（基准 13，缩放 80~150%），所有 UIManager 字体统一
        int size = scaledFontSize();
        Font base = new Font("Microsoft YaHei UI", Font.PLAIN, size);
        Font bold = new Font("Microsoft YaHei UI", Font.BOLD, size);'''
assert old in s
s = s.replace(old, new, 1)

# 2) 新增字号工具方法（插在 BASE_FONT_FAMILY 之后）
anchor = '    static final String BASE_FONT_FAMILY = "Microsoft YaHei UI";'
assert anchor in s
s = s.replace(anchor, anchor + '''

    /** v3.6.0 wxr：按配置计算全局字号 = uiFontSize × uiScale% */
    public static int scaledFontSize() {
        cn.wxr.decompiler.core.Config c = cn.wxr.decompiler.core.Config.get();
        int base = c.uiFontSize > 0 ? c.uiFontSize : 13;
        int scale = c.uiScale > 0 ? c.uiScale : 100;
        int size = base * scale / 100;
        return size < 9 ? 9 : (size > 32 ? 32 : size);
    }

    /**
     * v3.6.0 wxr：把新字号即时应用到一棵已存在的组件树（设置保存后不重建窗口也能生效）。
     * 保留各组件原有字体风格（粗体/斜体/等宽），只改字号；代码编辑区的 CodeView 另有
     * editorFontSize 配置，由 MainFrame.applyEditorFontSize 单独处理，这里跳过。
     */
    public static void applyFontSize(java.awt.Component root) {
        if (root == null) return;
        int size = scaledFontSize();
        java.awt.Font f = root.getFont();
        if (f != null && f.getSize() != size && !(root instanceof javax.swing.JTextArea)) {
            root.setFont(f.deriveFont((float) size));
        }
        if (root instanceof java.awt.Container) {
            for (java.awt.Component c : ((java.awt.Container) root).getComponents()) applyFontSize(c);
        }
    }''', 1)

# 3) fontFor 也跟随设置
old2 = '''    public static Font fontFor(String s) {
        if (s != null && needsGlyphFallback(s)) return new Font(Font.DIALOG, Font.PLAIN, 13);
        return new Font(BASE_FONT_FAMILY, Font.PLAIN, 13);
    }'''
new2 = '''    public static Font fontFor(String s) {
        int size = scaledFontSize();
        if (s != null && needsGlyphFallback(s)) return new Font(Font.DIALOG, Font.PLAIN, size);
        return new Font(BASE_FONT_FAMILY, Font.PLAIN, size);
    }'''
assert old2 in s
s = s.replace(old2, new2, 1)

assert s != orig
io.open(P, 'w', encoding='utf-8', newline='\n').write(s)
print('ModernUI.java patched: scaledFontSize/applyFontSize')

/**
 * ModernUI —— 现代扁平主题与全局字号缩放
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.JTabbedPane;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicTabbedPaneUI;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.util.HashMap;
import java.util.Map;

/** 现代扁平主题：珊瑚橙主色 + 圆角 + 细滚动条 + 下划线标签页 + 悬停效果 */
public final class ModernUI {
    public static Color BG, SURFACE, SURFACE2, BORDER, TEXT, MUTED, ACCENT, ACCENT_SOFT, SELECT;

    private static final Map<String, Object> SAVED = new HashMap<String, Object>();
    private static boolean installed;

    private ModernUI() {
    }

    /** 兼容旧调用：按明暗取内置珊瑚主题 */
    public static void apply(boolean dark) {
        apply(ThemeManager.builtin(dark ? "coral-dark" : "coral-light"));
    }

    /** 用主题色板刷新全局配色与 UIManager 默认值 */
    public static void apply(ThemeManager.Palette p) {
        BG = p.bg;
        SURFACE = p.surface;
        SURFACE2 = p.surface2;
        BORDER = p.border;
        TEXT = p.text;
        MUTED = p.muted;
        ACCENT = p.accent;
        ACCENT_SOFT = p.accentSoft;
        SELECT = p.select;
        boolean dark = p.dark;
        if (!installed) {
            installed = true;
        }
        // v3.6.0 wxr：全局字号/缩放按设置中心配置（基准 13，缩放 80~150%），所有 UIManager 字体统一
        int size = scaledFontSize();
        Font base = new Font("Microsoft YaHei UI", Font.PLAIN, size);
        Font bold = new Font("Microsoft YaHei UI", Font.BOLD, size);
        for (Object k : UIManager.getLookAndFeelDefaults().keySet()) {
            if (k != null && k.toString().toLowerCase().endsWith("font")) UIManager.put(k, base);
        }
        UIManager.put("Label.font", base);
        UIManager.put("Button.font", bold);
        UIManager.put("Menu.font", base);
        UIManager.put("MenuItem.font", base);
        UIManager.put("TabbedPane.font", base);
        UIManager.put("Tree.font", base);
        UIManager.put("List.font", base);
        UIManager.put("ComboBox.font", base);

        String[] bgKeys = {"Panel.background", "Viewport.background", "ScrollPane.background",
                "Tree.background", "List.background", "TextArea.background", "TextField.background",
                "TextPane.background", "EditorPane.background", "ComboBox.background",
                "OptionPane.background", "TabbedPane.background", "TabbedPane.tabAreaBackground",
                "PopupMenu.background", "Menu.background", "MenuItem.background",
                "MenuBar.background", "ToolBar.background", "SplitPane.background",
                "CheckBox.background", "RadioButton.background", "Table.background",
                "TableHeader.background", "FormattedTextField.background", "Spinner.background",
                "ProgressBar.background", "ScrollBar.background", "ToolBar.floatingBackground"};
        for (String k : bgKeys) UIManager.put(k, "MenuBar.background".equals(k) ? SURFACE : SURFACE);
        UIManager.put("TabbedPane.tabAreaBackground", BG);
        UIManager.put("Tree.textBackground", SURFACE);
        UIManager.put("SplitPane.background", BG);

        String[] fgKeys = {"Label.foreground", "Tree.foreground", "List.foreground", "Menu.foreground",
                "MenuItem.foreground", "MenuBar.foreground", "CheckBox.foreground", "RadioButton.foreground",
                "Table.foreground", "TextField.foreground", "TextArea.foreground", "TextPane.foreground",
                "ComboBox.foreground", "TabbedPane.foreground", "TabbedPane.selectedForeground",
                "ToolTip.foreground", "ProgressBar.foreground"};
        for (String k : fgKeys) UIManager.put(k, "ProgressBar.foreground".equals(k) ? ACCENT : TEXT);

        UIManager.put("Menu.selectionBackground", ACCENT_SOFT);
        UIManager.put("MenuItem.selectionBackground", ACCENT_SOFT);
        UIManager.put("MenuItem.selectionForeground", TEXT);
        UIManager.put("Menu.selectionForeground", TEXT);
        UIManager.put("Tree.selectionBackground", SELECT);
        UIManager.put("Tree.selectionForeground", TEXT);
        UIManager.put("Tree.selectionBorderColor", SELECT);
        UIManager.put("List.selectionBackground", SELECT);
        UIManager.put("List.selectionForeground", TEXT);
        UIManager.put("TextField.selectionBackground", ACCENT_SOFT);
        UIManager.put("TextField.selectionForeground", TEXT);
        UIManager.put("ComboBox.selectionBackground", ACCENT_SOFT);
        UIManager.put("ComboBox.selectionForeground", TEXT);
        UIManager.put("TabbedPane.selected", SURFACE);
        UIManager.put("TabbedPane.contentAreaColor", BG);
        UIManager.put("TabbedPane.focus", BG);
        UIManager.put("TabbedPane.darkShadow", BORDER);
        UIManager.put("TabbedPane.shadow", BORDER);
        UIManager.put("TabbedPane.light", SURFACE);
        UIManager.put("TabbedPane.highlight", SURFACE);
        UIManager.put("Separator.foreground", BORDER);
        UIManager.put("ToolTip.background", dark ? new Color(0x2A, 0x2E, 0x36) : new Color(0x33, 0x36, 0x3C));
        UIManager.put("ToolTip.foreground", new Color(0xF2, 0xF2, 0xF2));
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.thumb", BORDER);
        UIManager.put("ScrollBar.track", SURFACE);

        Border line = BorderFactory.createLineBorder(BORDER);
        Border pad = BorderFactory.createCompoundBorder(line, new EmptyBorder(3, 6, 3, 6));
        UIManager.put("TextField.border", pad);
        UIManager.put("ComboBox.border", line);
        UIManager.put("List.border", BorderFactory.createEmptyBorder());
        UIManager.put("Tree.border", BorderFactory.createEmptyBorder());
        UIManager.put("ProgressBar.border", BorderFactory.createEmptyBorder());
        UIManager.put("SplitPane.dividerSize", 6);
        UIManager.put("SplitPaneDivider.border", BorderFactory.createEmptyBorder());
        UIManager.put("PopupMenu.border", BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), new EmptyBorder(4, 4, 4, 4)));
        UIManager.put("MenuItem.borderPainted", Boolean.FALSE);
        UIManager.put("Menu.borderPainted", Boolean.FALSE);
        UIManager.put("CheckBox.icon", new CheckIcon());
        UIManager.put("RadioButton.icon", new RadioIcon());
    }

    /** 基准 UI 字体（物理字体） */
    static final String BASE_FONT_FAMILY = "Microsoft YaHei UI";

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
    }

    /**
     * 按文本内容挑字体（wxr 2026-12-04 v3.4.2 修语言菜单乱码）：
     * 「Microsoft YaHei UI」是物理字体、没有 Swing 复合字体的字形回退——
     * 韩文谚文显示 ????、越南语扩展变音字符显示垃圾字形。
     * 文本含雅黑缺字形（扩展拉丁 0x0100~0x024F / 谚文音节）时改用逻辑复合字体
     * Dialog（自动回退 Malgun Gothic / Arial 等），其余保持雅黑观感。
     */
    public static Font fontFor(String s) {
        int size = scaledFontSize();
        if (s != null && needsGlyphFallback(s)) return new Font(Font.DIALOG, Font.PLAIN, size);
        return new Font(BASE_FONT_FAMILY, Font.PLAIN, size);
    }

    /** 是否含雅黑可能缺字形的字符（越南语等扩展拉丁 / 韩文谚文） */
    static boolean needsGlyphFallback(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            // 0x0100~0x024F 拉丁扩展AB；0x1E00~0x1EFF 拉丁扩展附加（越南语 ế ệ 等）；0xAC00~ 谚文
            if ((c >= 0x0100 && c <= 0x024F) || (c >= 0x1E00 && c <= 0x1EFF)
                    || (c >= 0xAC00 && c <= 0xD7A3)) return true;
        }
        return false;
    }

    /** 给组件树里的按钮/滚动条换自定义 UI（UI 类名方式在部分 JDK 下不生效，逐组件更稳） */
    public static void applyTo(Component root) {
        if (root == null) return;
        if (root instanceof JButton) {
            JButton b = (JButton) root;
            if (!(b.getUI() instanceof RoundedButtonUI)) b.setUI(new RoundedButtonUI());
        } else if (root instanceof JScrollBar) {
            JScrollBar sb = (JScrollBar) root;
            if (!(sb.getUI() instanceof ThinScrollBarUI)) sb.setUI(new ThinScrollBarUI());
        } else if (root instanceof JComboBox) {
            ModernComboBoxUI.apply((JComboBox) root);
        }
        if (root instanceof java.awt.Container) {
            Component[] cs = ((java.awt.Container) root).getComponents();
            for (Component c : cs) applyTo(c);
        }
    }

    public static void applyTabs(JTabbedPane tp) {
        if (tp != null) tp.setUI(new ModernTabbedPaneUI());
    }

    /** 对话框统一配色：面板/标签/文本区/列表跟随主题（JDialog 默认面板不受 UIManager 控制） */
    public static void applyDialog(java.awt.Window w) {
        if (!(w instanceof javax.swing.JDialog)) return;
        javax.swing.JDialog d = (javax.swing.JDialog) w;
        styleDialogTree(d.getContentPane());
        d.repaint();
    }

    private static void styleDialogTree(Component c) {
        if (c instanceof javax.swing.JPanel) {
            c.setBackground(SURFACE);
        } else if (c instanceof javax.swing.JLabel) {
            c.setForeground(TEXT);
        } else if (c instanceof javax.swing.JCheckBox || c instanceof javax.swing.JRadioButton) {
            c.setForeground(TEXT);
        } else if (c instanceof javax.swing.JTextArea) {
            c.setBackground(ThemeManager.current().editorBg);
            c.setForeground(TEXT);
            ((javax.swing.JTextArea) c).setCaretColor(ACCENT);
            ((javax.swing.JTextArea) c).setSelectionColor(ThemeManager.current().editorSelect);
        } else if (c instanceof javax.swing.JTextPane) {
            c.setBackground(ThemeManager.current().editorBg);
            c.setForeground(TEXT);
        } else if (c instanceof javax.swing.JList) {
            c.setBackground(SURFACE);
            c.setForeground(TEXT);
        } else if (c instanceof javax.swing.JScrollPane) {
            ((javax.swing.JScrollPane) c).getViewport().setBackground(SURFACE);
            c.setBackground(SURFACE);
        }
        if (c instanceof java.awt.Container) {
            for (Component ch : ((java.awt.Container) c).getComponents()) styleDialogTree(ch);
        }
    }

    public static Color mix(Color a, Color b, float t) {
        return new Color(
                (int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    public static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
    }

    /** 树节点小图标：0 目录 1 class 2 文本 3 二进制 */
    public static Icon treeIcon(int type) {
        return new TypeIcon(type);
    }

    /** 复选框：圆角小方块 + 白勾 */
    public static class CheckIcon implements Icon {
        public int getIconWidth() {
            return 18;
        }

        public int getIconHeight() {
            return 18;
        }

        public void paintIcon(Component c, Graphics g, int x, int y) {
            boolean sel = c instanceof AbstractButton && ((AbstractButton) c).isSelected();
            boolean en = c == null || c.isEnabled();
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x + 1, y + 1);
            Color fill = sel ? (en ? ACCENT : MUTED) : SURFACE2;
            Color line = sel ? fill : BORDER;
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, 15, 15, 4, 4);
            g2.setColor(line);
            g2.drawRoundRect(0, 0, 14, 14, 4, 4);
            if (sel) {
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(4, 7, 7, 10);
                g2.drawLine(7, 10, 12, 4);
            }
            g2.dispose();
        }
    }

    /** 单选框：细圆环 + 实心圆点 */
    public static class RadioIcon implements Icon {
        public int getIconWidth() {
            return 18;
        }

        public int getIconHeight() {
            return 18;
        }

        public void paintIcon(Component c, Graphics g, int x, int y) {
            boolean sel = c instanceof AbstractButton && ((AbstractButton) c).isSelected();
            boolean en = c == null || c.isEnabled();
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x + 1, y + 1);
            g2.setColor(ModernUI.SURFACE2);
            g2.fillOval(0, 0, 15, 15);
            g2.setColor(sel ? (en ? ACCENT : MUTED) : BORDER);
            g2.setStroke(new BasicStroke(1.6f));
            g2.drawOval(1, 1, 13, 13);
            if (sel) {
                g2.setColor(en ? ACCENT : MUTED);
                g2.fillOval(5, 5, 6, 6);
            }
            g2.dispose();
        }
    }

    public static class TypeIcon implements Icon {
        private final int type;

        TypeIcon(int type) {
            this.type = type;
        }

        public int getIconWidth() {
            return 16;
        }

        public int getIconHeight() {
            return 16;
        }

        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            if (type == 0) {
                g2.setColor(ModernUI.alpha(ModernUI.ACCENT, 40));
                g2.fillRoundRect(1, 4, 14, 10, 4, 4);
                g2.setColor(ModernUI.ACCENT);
                g2.drawRoundRect(1, 4, 13, 9, 4, 4);
                g2.setColor(ModernUI.alpha(ModernUI.ACCENT, 40));
                g2.fillRoundRect(1, 2, 7, 5, 3, 3);
                g2.setColor(ModernUI.ACCENT);
                g2.drawRoundRect(1, 2, 6, 4, 3, 3);
            } else if (type == 1) {
                g2.setColor(ModernUI.SURFACE2);
                g2.fillRoundRect(2, 1, 12, 14, 3, 3);
                g2.setColor(ModernUI.ACCENT);
                g2.drawRoundRect(2, 1, 11, 13, 3, 3);
                g2.setFont(new Font("Consolas", Font.BOLD, 9));
                g2.drawString("C", 5, 12);
            } else {
                g2.setColor(ModernUI.BG);
                g2.fillRoundRect(3, 1, 10, 14, 3, 3);
                g2.setColor(type == 3 ? ModernUI.BORDER : ModernUI.ACCENT);
                g2.drawRoundRect(3, 1, 9, 13, 3, 3);
                g2.setColor(ModernUI.MUTED);
                for (int i = 0; i < 3; i++) g2.fillRoundRect(5, 5 + i * 3, 6 - (i == 2 ? 2 : 0), 1, 1, 1);
            }
            g2.dispose();
        }
    }

    /** 圆角胶囊按钮，悬停提亮、按下压暗；flat 属性为 true 时只画文字 */
    public static class RoundedButtonUI extends BasicButtonUI {
        protected void installDefaults(AbstractButton b) {
            super.installDefaults(b);
            b.setRolloverEnabled(true);
            b.setBorder(new EmptyBorder(6, 14, 6, 14));
            b.setContentAreaFilled(false);
            b.setFocusPainted(false);
        }

        public void paint(Graphics g, JComponent c) {
            AbstractButton b = (AbstractButton) c;
            ButtonModel m = b.getModel();
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = c.getWidth(), h = c.getHeight();
            boolean flat = Boolean.TRUE.equals(b.getClientProperty("modern.flat"));
            boolean accent = Boolean.TRUE.equals(b.getClientProperty("modern.accent"))
                    || (b instanceof JButton && ((JButton) b).isDefaultButton());
            if (!flat) {
                Color base = accent ? ACCENT : SURFACE2;
                if (m.isPressed()) base = mix(base, Color.BLACK, 0.12f);
                else if (m.isRollover()) base = mix(base, Color.WHITE, accent ? 0.14f : 0.10f);
                if (!m.isEnabled()) base = mix(SURFACE2, SURFACE, 0.5f);
                g2.setColor(base);
                g2.fillRoundRect(0, 0, w - 1, h - 1, 14, 14);
                g2.setColor(m.isRollover() ? alpha(accent ? Color.WHITE : ACCENT, m.isPressed() ? 220 : 150) : (accent ? ACCENT : BORDER));
                g2.drawRoundRect(0, 0, w - 1, h - 1, 14, 14);
            }
            String text = b.getText();
            Icon icon = b.getIcon();
            Font f = b.getFont();
            g2.setFont(f);
            FontMetrics fm = g2.getFontMetrics(f);
            Insets in = b.getInsets();
            int tw = text == null ? 0 : fm.stringWidth(text);
            int iw = icon == null ? 0 : icon.getIconWidth() + (text == null ? 0 : 6);
            int x = (w - tw - iw) / 2 + (icon == null ? 0 : 0);
            if (icon != null) icon.paintIcon(c, g2, x, (h - icon.getIconHeight()) / 2);
            if (text != null) {
                Color fg = flat ? MUTED : (m.isEnabled() ? (accent ? Color.WHITE : TEXT) : MUTED);
                g2.setColor(fg);
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(text, x + iw, ty);
            }
            g2.dispose();
        }
    }

    /** 扁平标签页：选中圆角卡片 + 珊瑚色下划线 */
    public static class ModernTabbedPaneUI extends BasicTabbedPaneUI {
        protected void installDefaults() {
            super.installDefaults();
            tabInsets = new Insets(8, 14, 8, 14);
            selectedTabPadInsets = new Insets(0, 0, 0, 0);
            tabAreaInsets = new Insets(4, 6, 0, 0);
            contentBorderInsets = new Insets(0, 0, 0, 0);
        }

        protected void paintTabBackground(Graphics g, int placement, int index, int x, int y, int w, int h, boolean selected) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (selected) {
                g2.setColor(SURFACE);
                g2.fillRoundRect(x + 2, y + 1, w - 4, h - 2, 12, 12);
                g2.setColor(alpha(ACCENT, 60));
                g2.drawRoundRect(x + 2, y + 1, w - 4, h - 2, 12, 12);
            }
            g2.dispose();
        }

        protected void paintTabBorder(Graphics g, int placement, int index, int x, int y, int w, int h, boolean selected) {
        }

        public void paint(Graphics g, JComponent c) {
            JTabbedPane tp = (JTabbedPane) c;
            g.setColor(BG);
            g.fillRect(0, 0, c.getWidth(), c.getHeight());
            super.paint(g, c);
            int sel = tp.getSelectedIndex();
            if (sel >= 0 && rects != null && sel < rects.length && rects[sel] != null) {
                java.awt.Rectangle r = rects[sel];
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ACCENT);
                g2.setStroke(new BasicStroke(2.4f));
                int y = r.y + r.height - 4;
                g2.drawLine(r.x + r.width / 2 - 12, y, r.x + r.width / 2 + 12, y);
                g2.dispose();
            }
        }
    }

    /** 细圆角滚动条 */
    public static class ThinScrollBarUI extends BasicScrollBarUI {
        protected JButton createDecreaseButton(int orientation) {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            return b;
        }

        protected JButton createIncreaseButton(int orientation) {
            return createDecreaseButton(orientation);
        }

        protected void paintTrack(Graphics g, JComponent c, java.awt.Rectangle r) {
            g.setColor(SURFACE);
            g.fillRect(r.x, r.y, r.width, r.height);
        }

        protected void paintThumb(Graphics g, JComponent c, java.awt.Rectangle r) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(isThumbRollover() ? ACCENT : BORDER);
            if (scrollbar.getOrientation() == JScrollBar.VERTICAL)
                g2.fillRoundRect(r.x + 2, r.y + 2, Math.max(4, r.width - 4), Math.max(8, r.height - 4), 8, 8);
            else
                g2.fillRoundRect(r.x + 2, r.y + 2, Math.max(8, r.width - 4), Math.max(4, r.height - 4), 8, 8);
            g2.dispose();
        }
    }
}

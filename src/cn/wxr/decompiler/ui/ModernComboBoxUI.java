/**
 * ModernComboBoxUI —— 下拉框扁平化渲染
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import javax.swing.BorderFactory;
import javax.swing.ComboBoxEditor;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicComboBoxUI;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;

/** 圆角下拉框：自绘边框、细箭头、留白渲染器、选中行柔和底色 */
public final class ModernComboBoxUI extends BasicComboBoxUI {
    private static final String FONT = "Microsoft YaHei UI";

    /**
     * v3.8.0 wxr 2026-12-04：已应用过的可编辑下拉框登记在册，
     * 主题切换后统一刷新编辑器配色（否则换肤后输入框底色仍是旧主题色）。
     */
    private static final List<JComboBox> EDITABLES = new ArrayList<JComboBox>();

    public static void apply(JComboBox combo) {
        if (!(combo.getUI() instanceof ModernComboBoxUI)) combo.setUI(new ModernComboBoxUI());
        if (!Boolean.TRUE.equals(combo.getClientProperty("modern.combo"))) {
            combo.setRenderer(new Renderer());
            combo.putClientProperty("modern.combo", Boolean.TRUE);
        }
        combo.setOpaque(false);
        combo.setForeground(ModernUI.TEXT);
        // v3.8.0 wxr：字号跟随全局设置（原来写死 13，设置中心调字号对下拉框无效）
        combo.setFont(new Font(FONT, Font.PLAIN, ModernUI.scaledFontSize()));
        combo.setBorder(new EmptyBorder(0, 10, 0, 2));
        if (combo.isEditable()) {
            styleEditor(combo);
            boolean known = false;
            for (JComboBox c : EDITABLES) {
                if (c == combo) { known = true; break; }
            }
            if (!known) EDITABLES.add(combo);
        }
    }

    /**
     * v3.8.0 wxr 2026-12-04：可编辑下拉框的编辑器此前是
     * BasicComboBoxEditor$BorderlessTextField（无背景、无边框），
     * 在浅色主题下与面板同色 —— 界面上"看不见输入框"，只剩一根闪烁光标，
     * 看起来像输入框塌成了 3px 细线。这里统一补底色、边框、最小高度与内边距。
     */
    static void styleEditor(JComboBox combo) {
        if (combo == null) return;
        ComboBoxEditor ed = combo.getEditor();
        if (ed == null) return;
        Component c = ed.getEditorComponent();
        if (!(c instanceof JTextField)) return;
        JTextField tf = (JTextField) c;
        Color bg = ModernUI.SURFACE != null ? ModernUI.SURFACE : Color.WHITE;
        Color fg = ModernUI.TEXT != null ? ModernUI.TEXT : Color.DARK_GRAY;
        Color line = ModernUI.BORDER != null ? ModernUI.BORDER : new Color(0xC8, 0xC8, 0xC8);
        Color accent = ModernUI.ACCENT != null ? ModernUI.ACCENT : new Color(0xE2, 0x6A, 0x4A);
        tf.setOpaque(true);
        tf.setBackground(bg);
        tf.setForeground(fg);
        tf.setCaretColor(accent);
        tf.setSelectionColor(ModernUI.ACCENT_SOFT != null
                ? ModernUI.ACCENT_SOFT : new Color(0xF2, 0xD5, 0xCC));
        tf.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 1, 1, 1, line),
                BorderFactory.createEmptyBorder(1, 6, 1, 6)));
        tf.setMinimumSize(new Dimension(80, 24));
        if (tf.getColumns() < 8) tf.setColumns(8);
    }

    /** v3.8.0 wxr：主题切换后刷新所有可编辑下拉框的编辑器配色 */
    public static void refreshEditors() {
        for (JComboBox c : new ArrayList<JComboBox>(EDITABLES)) {
            styleEditor(c);
            c.repaint();
        }
    }

    protected JButton createArrowButton() {
        JButton b = new JButton(new Chevron());
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setContentAreaFilled(false);
        b.setOpaque(false);
        b.setFocusable(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setPreferredSize(new Dimension(24, 20));
        return b;
    }

    public void paint(Graphics g, JComponent c) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = c.getWidth(), h = c.getHeight();
        g2.setColor(ModernUI.SURFACE2);
        g2.fillRoundRect(1, 1, w - 2, h - 2, 10, 10);
        g2.setColor(ModernUI.BORDER);
        g2.drawRoundRect(1, 1, w - 3, h - 3, 10, 10);
        g2.dispose();
        super.paint(g, c);
    }

    public void paintCurrentValueBackground(Graphics g, java.awt.Rectangle bounds, boolean hasFocus) {
        // 背景由 paint() 统一画圆角
    }

    private static final class Chevron implements Icon {
        public int getIconWidth() {
            return 10;
        }

        public int getIconHeight() {
            return 6;
        }

        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(c != null && !c.isEnabled() ? ModernUI.BORDER : ModernUI.MUTED);
            g2.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(x + 1, y + 1, x + 5, y + 5);
            g2.drawLine(x + 5, y + 5, x + 9, y + 1);
            g2.dispose();
        }
    }

    private static final class Renderer extends DefaultListCellRenderer {
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focus) {
            JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focus);
            // wxr 2026-12-04 v3.4.2：按值挑字体（韩文/越南语等雅黑缺字形走逻辑复合字体回退）
            l.setFont(ModernUI.fontFor(value == null ? "" : value.toString()));
            l.setBorder(new EmptyBorder(5, 10, 5, 10));
            if (index < 0) {
                l.setOpaque(false);
                l.setForeground(ModernUI.TEXT);
            } else {
                l.setOpaque(true);
                l.setBackground(selected ? ModernUI.ACCENT_SOFT : ModernUI.SURFACE);
                l.setForeground(ModernUI.TEXT);
            }
            return l;
        }
    }
}

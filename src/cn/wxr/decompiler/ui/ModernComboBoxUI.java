/**
 * ModernComboBoxUI —— 下拉框扁平化渲染
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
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

/** 圆角下拉框：自绘边框、细箭头、留白渲染器、选中行柔和底色 */
public final class ModernComboBoxUI extends BasicComboBoxUI {
    private static final String FONT = "Microsoft YaHei UI";

    public static void apply(JComboBox combo) {
        if (!(combo.getUI() instanceof ModernComboBoxUI)) combo.setUI(new ModernComboBoxUI());
        if (!Boolean.TRUE.equals(combo.getClientProperty("modern.combo"))) {
            combo.setRenderer(new Renderer());
            combo.putClientProperty("modern.combo", Boolean.TRUE);
        }
        combo.setOpaque(false);
        combo.setForeground(ModernUI.TEXT);
        combo.setFont(new Font(FONT, Font.PLAIN, 13));
        combo.setBorder(new EmptyBorder(0, 10, 0, 2));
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

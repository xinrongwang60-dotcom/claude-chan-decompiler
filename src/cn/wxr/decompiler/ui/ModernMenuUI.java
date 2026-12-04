/**
 * ModernMenuUI —— 菜单扁平化渲染
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.KeyStroke;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicCheckBoxMenuItemUI;
import javax.swing.plaf.basic.BasicMenuBarUI;
import javax.swing.plaf.basic.BasicMenuItemUI;
import javax.swing.plaf.basic.BasicMenuUI;
import javax.swing.plaf.basic.BasicPopupMenuUI;
import javax.swing.plaf.basic.BasicRadioButtonMenuItemUI;
import javax.swing.plaf.basic.BasicSeparatorUI;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

/** 自绘菜单：菜单栏悬停圆角、下拉项圆角高亮、细对勾/圆点、右对齐快捷键、细箭头、分隔线 */
public final class ModernMenuUI {
    private static final String FONT = "Microsoft YaHei UI";

    private ModernMenuUI() {
    }

    public static void apply(JMenuBar bar) {
        if (bar == null) return;
        bar.setUI(new BarUI());
        bar.setOpaque(true);
        bar.setBackground(ModernUI.SURFACE);
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ModernUI.BORDER));
        for (int i = 0; i < bar.getMenuCount(); i++) styleMenu(bar.getMenu(i));
    }

    /** 右键菜单等独立弹窗 */
    public static void applyPopup(JPopupMenu popup) {
        if (popup == null) return;
        stylePopup(popup);
    }

    private static void styleMenu(JMenu menu) {
        if (menu == null) return;
        menu.setUI(new MenuUI());
        menu.setOpaque(false);
        menu.setForeground(ModernUI.TEXT);
        stylePopup(menu.getPopupMenu());
    }

    private static void stylePopup(JPopupMenu popup) {
        if (popup == null) return;
        boolean trans = canTranslucent();
        popup.setUI(new PopupUI());
        popup.setOpaque(!trans);
        popup.setBackground(trans ? new Color(0, 0, 0, 0) : ModernUI.SURFACE);
        popup.setBorder(trans ? new PopupBorder(10, 9, 13, 9) : new PopupBorder(6, 5, 6, 5));
        styleChildren(popup);
    }

    private static boolean canTranslucent() {
        try {
            return java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                    .isWindowTranslucencySupported(java.awt.GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        } catch (Throwable t) {
            return false;
        }
    }

    private static void styleChildren(JPopupMenu popup) {
        for (Component c : popup.getComponents()) {
            if (c instanceof JMenu) {
                styleMenu((JMenu) c);
            } else if (c instanceof JPopupMenu.Separator) {
                c.setPreferredSize(new Dimension(0, 9));
                ((JPopupMenu.Separator) c).setUI(new SepUI());
            } else if (c instanceof JRadioButtonMenuItem) {
                ((JRadioButtonMenuItem) c).setUI(new RadioItemUI());
                c.setForeground(ModernUI.TEXT);
            } else if (c instanceof JCheckBoxMenuItem) {
                ((JCheckBoxMenuItem) c).setUI(new CheckItemUI());
                c.setForeground(ModernUI.TEXT);
            } else if (c instanceof JMenuItem) {
                ((JMenuItem) c).setUI(new ItemUI());
                c.setForeground(ModernUI.TEXT);
            }
        }
    }

    // ---------- 菜单栏 ----------

    public static class BarUI extends BasicMenuBarUI {
        public void paint(Graphics g, JComponent c) {
            g.setColor(ModernUI.SURFACE);
            g.fillRect(0, 0, c.getWidth(), c.getHeight());
        }

        public void update(Graphics g, JComponent c) {
            paint(g, c);
        }
    }

    // ---------- 菜单（菜单栏项 / 子菜单） ----------

    public static class MenuUI extends BasicMenuUI {
        protected void installDefaults() {
            super.installDefaults();
            boolean inBar = menuItem.getParent() instanceof JMenuBar;
            menuItem.setFont(ModernUI.fontFor(menuItem.getText()));
            menuItem.setForeground(ModernUI.TEXT);
            menuItem.setOpaque(false);
            menuItem.setBorder(new EmptyBorder(inBar ? 7 : 6, inBar ? 12 : 14,
                    inBar ? 7 : 6, inBar ? 12 : 18));
        }

        public void paint(Graphics g, JComponent c) {
            paintItem(g, (JMenuItem) c, c.getParent() instanceof JMenuBar);
        }

        public void update(Graphics g, JComponent c) {
            paint(g, c);
        }
    }

    // ---------- 普通菜单项 ----------

    public static class ItemUI extends BasicMenuItemUI {
        protected void installDefaults() {
            super.installDefaults();
            menuItem.setFont(ModernUI.fontFor(menuItem.getText()));
            menuItem.setForeground(ModernUI.TEXT);
            menuItem.setOpaque(false);
            menuItem.setBorder(new EmptyBorder(6, 14, 6, 16));
        }

        public void paint(Graphics g, JComponent c) {
            paintItem(g, (JMenuItem) c, false);
        }

        public void update(Graphics g, JComponent c) {
            paint(g, c);
        }
    }

    // ---------- 单选 / 复选菜单项（保留正确的点击选中行为） ----------

    public static class RadioItemUI extends BasicRadioButtonMenuItemUI {
        protected void installDefaults() {
            super.installDefaults();
            menuItem.setFont(ModernUI.fontFor(menuItem.getText()));
            menuItem.setForeground(ModernUI.TEXT);
            menuItem.setOpaque(false);
            menuItem.setBorder(new EmptyBorder(6, 14, 6, 16));
        }

        public void paint(Graphics g, JComponent c) {
            paintItem(g, (JMenuItem) c, false);
        }

        public void update(Graphics g, JComponent c) {
            paint(g, c);
        }
    }

    public static class CheckItemUI extends BasicCheckBoxMenuItemUI {
        protected void installDefaults() {
            super.installDefaults();
            menuItem.setFont(ModernUI.fontFor(menuItem.getText()));
            menuItem.setForeground(ModernUI.TEXT);
            menuItem.setOpaque(false);
            menuItem.setBorder(new EmptyBorder(6, 14, 6, 16));
        }

        public void paint(Graphics g, JComponent c) {
            paintItem(g, (JMenuItem) c, false);
        }

        public void update(Graphics g, JComponent c) {
            paint(g, c);
        }
    }

    // ---------- 弹窗 / 分隔线 / 边框 ----------

    public static class PopupUI extends BasicPopupMenuUI {
        public void paint(Graphics g, JComponent c) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = c.getWidth(), h = c.getHeight();
            if (!c.isOpaque()) {
                int sw = w - 11, sh = h - 13;
                g2.setColor(new Color(0, 0, 0, 80));
                g2.fillRoundRect(4, 6, sw, sh, 16, 16);
                g2.setColor(ModernUI.SURFACE);
                g2.fillRoundRect(1, 1, sw, sh, 14, 14);
            } else {
                g2.setColor(ModernUI.SURFACE);
                g2.fillRect(0, 0, w, h);
            }
            g2.dispose();
        }

        public void update(Graphics g, JComponent c) {
            paint(g, c);
        }
    }

    public static class SepUI extends BasicSeparatorUI {
        public void paint(Graphics g, JComponent c) {
            g.setColor(ModernUI.BORDER);
            g.fillRect(10, c.getHeight() / 2, Math.max(0, c.getWidth() - 20), 1);
        }

        public Dimension getPreferredSize(JComponent c) {
            return new Dimension(0, 9);
        }
    }

    static final class PopupBorder extends EmptyBorder {
        PopupBorder(int top, int left, int bottom, int right) {
            super(top, left, bottom, right);
        }

        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(ModernUI.BORDER);
            if (c.isOpaque()) g2.drawRoundRect(x + 1, y + 1, w - 3, h - 3, 12, 12);
            else g2.drawRoundRect(x + 1, y + 1, w - 12, h - 14, 14, 14);
            g2.dispose();
        }
    }

    // ---------- 绘制 ----------

    private static void paintItem(Graphics g, JMenuItem mi, boolean inBar) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = mi.getWidth();
        int h = mi.getHeight();
        boolean active = mi.isArmed() || (mi instanceof JMenu && mi.isSelected());
        if (active && mi.isEnabled()) {
            g2.setColor(ModernUI.ACCENT_SOFT);
            if (inBar) g2.fillRoundRect(3, 3, w - 6, h - 7, 10, 10);
            else g2.fillRoundRect(4, 2, w - 8, h - 4, 10, 10);
        }

        Font f = mi.getFont() != null ? mi.getFont() : new Font(FONT, Font.PLAIN, 13);
        g2.setFont(f);
        FontMetrics fm = g2.getFontMetrics(f);
        String text = mi.getText() == null ? "" : mi.getText();
        int baseline = (h - fm.getHeight()) / 2 + fm.getAscent();
        Color fg = mi.isEnabled() ? ModernUI.TEXT : ModernUI.MUTED;

        if (inBar) {
            int x = (w - fm.stringWidth(text)) / 2;
            g2.setColor(fg);
            g2.drawString(text, x, baseline);
            g2.dispose();
            return;
        }

        // 勾选指示器
        if (mi instanceof JCheckBoxMenuItem) {
            int bx = 12, by = (h - 14) / 2;
            g2.setColor(mi.isSelected() ? ModernUI.ACCENT : ModernUI.SURFACE2);
            g2.fillRoundRect(bx, by, 14, 14, 4, 4);
            g2.setColor(mi.isSelected() ? ModernUI.ACCENT : ModernUI.BORDER);
            g2.drawRoundRect(bx, by, 13, 13, 4, 4);
            if (mi.isSelected()) {
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(bx + 3, by + 7, bx + 6, by + 10);
                g2.drawLine(bx + 6, by + 10, bx + 11, by + 4);
            }
        } else if (mi instanceof JRadioButtonMenuItem) {
            int bx = 12, by = (h - 14) / 2;
            g2.setColor(ModernUI.SURFACE2);
            g2.fillOval(bx, by, 14, 14);
            g2.setColor(mi.isSelected() ? ModernUI.ACCENT : ModernUI.BORDER);
            g2.drawOval(bx, by, 13, 13);
            if (mi.isSelected()) {
                g2.setColor(ModernUI.ACCENT);
                g2.fillOval(bx + 4, by + 4, 6, 6);
            }
        }

        int textX = 34;
        Icon icon = mi.getIcon();
        if (icon != null) {
            icon.paintIcon(mi, g2, 12, (h - icon.getIconHeight()) / 2);
            textX = Math.max(textX, 14 + icon.getIconWidth() + 8);
        }
        g2.setColor(fg);
        g2.drawString(text, textX, baseline);

        if (mi instanceof JMenu) {
            int ax = w - 18;
            int ay = h / 2;
            g2.setColor(mi.isEnabled() ? ModernUI.MUTED : ModernUI.BORDER);
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(ax, ay - 4, ax + 4, ay);
            g2.drawLine(ax + 4, ay, ax, ay + 4);
        } else {
            KeyStroke ks = mi.getAccelerator();
            if (ks != null) {
                Font af = f.deriveFont(Font.PLAIN, 12f);
                g2.setFont(af);
                FontMetrics afm = g2.getFontMetrics(af);
                String acc = accelText(ks);
                g2.setColor(ModernUI.MUTED);
                g2.drawString(acc, w - 16 - afm.stringWidth(acc),
                        (h - afm.getHeight()) / 2 + afm.getAscent());
            }
        }
        g2.dispose();
    }

    private static String accelText(KeyStroke ks) {
        StringBuilder b = new StringBuilder();
        int m = ks.getModifiers();
        if ((m & InputEvent.CTRL_DOWN_MASK) != 0 || (m & InputEvent.CTRL_MASK) != 0) b.append("Ctrl+");
        if ((m & InputEvent.ALT_DOWN_MASK) != 0 || (m & InputEvent.ALT_MASK) != 0) b.append("Alt+");
        if ((m & InputEvent.SHIFT_DOWN_MASK) != 0 || (m & InputEvent.SHIFT_MASK) != 0) b.append("Shift+");
        if ((m & InputEvent.META_DOWN_MASK) != 0 || (m & InputEvent.META_MASK) != 0) b.append("Meta+");
        int kc = ks.getKeyCode();
        if (kc == KeyEvent.VK_UNDEFINED && ks.getKeyChar() != KeyEvent.CHAR_UNDEFINED) {
            b.append(Character.toUpperCase(ks.getKeyChar()));
        } else {
            b.append(KeyEvent.getKeyText(kc));
        }
        return b.toString();
    }
}

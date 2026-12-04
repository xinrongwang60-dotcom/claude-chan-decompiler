# -*- coding: utf-8 -*-
"""
v3.8.0 A 批次核心修复（wxr 2026-12-04）
1) ModernComboBoxUI：可编辑下拉框的编辑器加底色/边框/最小高度（原来无背景无边框 → 界面上"看不见输入框"，只剩一根光标）
2) AiChatPanel：分隔条改用 ioSplit 自身高度计算（原来用面板总高 → 参数面板一展开，输入区被压成 0 高度，"对话区被锁"）
3) MainFrame：AI 停靠显隐改为语义化 showAiDock(boolean)（原来启动时用 toggleAiDock() 恢复，状态被翻转）
4) Config：新增 aiDockAutoOpen（默认 false → AI 助手默认关闭）
"""
import io, sys, re

BASE = r'D:\wxr-tools\decompiler-cn'


def read(p):
    return io.open(BASE + '/' + p, encoding='utf-8').read()


def write(p, s):
    io.open(BASE + '/' + p, 'w', encoding='utf-8').write(s)


def patch(path, pairs, label):
    s = read(path)
    for old, new in pairs:
        if s.count(old) != 1:
            print('FAIL[%s] anchor count=%d for: %r' % (label, s.count(old), old[:90]))
            sys.exit(2)
        s = s.replace(old, new, 1)
    write(path, s)
    print('OK ' + label)


# ---------------------------------------------------------------- 1) ModernComboBoxUI
patch('src/cn/wxr/decompiler/ui/ModernComboBoxUI.java', [
(
"""import javax.swing.BorderFactory;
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
""",
"""import javax.swing.BorderFactory;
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
"""),
(
"""public final class ModernComboBoxUI extends BasicComboBoxUI {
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
""",
"""public final class ModernComboBoxUI extends BasicComboBoxUI {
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
        tf.setSelectionTextColor(fg);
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
"""),
], 'ModernComboBoxUI')

# ---------------------------------------------------------------- 2) AiChatPanel
patch('src/cn/wxr/decompiler/ui/AiChatPanel.java', [
(
"""        // 面板尺寸变化时保持用户拖出的输入区高度（记忆恢复）
        addComponentListener(new java.awt.event.ComponentAdapter() {
            public void componentResized(java.awt.event.ComponentEvent e) {
                int h = AiChatPanel.this.getHeight();
                if (h > 100) ioSplit.setDividerLocation(Math.max(80, h - Config.get().aiInputHeight));
            }
        });
""",
"""        // 面板尺寸变化时保持用户拖出的输入区高度（记忆恢复）
        // v3.8.0 wxr 2026-12-04：改用 ioSplit 自身高度计算分隔条。
        // 原实现用「面板总高 - 输入区高」，而分隔条是相对 ioSplit 的高度定位的；
        // 参数面板一展开（north 变高）ioSplit 就变矮，分隔条超出范围 → 输入区被压成 0 高度，
        // 整条输入框与工具条消失，用户表现为「对话区被锁住」。
        addComponentListener(new java.awt.event.ComponentAdapter() {
            public void componentResized(java.awt.event.ComponentEvent e) {
                applyInputHeight();
            }
        });
        // 首次显示后布局尺寸才最终确定，需要补一次定位
        javax.swing.SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                applyInputHeight();
            }
        });
"""),
(
"""        cfgToggle.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                cfgPanel.setVisible(!cfgPanel.isVisible());
                cfgPanel.revalidate();
            }
        });
""",
"""        cfgToggle.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                cfgPanel.setVisible(!cfgPanel.isVisible());
                cfgPanel.revalidate();
                // v3.8.0 wxr：参数面板展开/收起会改变 north 高度，需要重算分隔条
                javax.swing.SwingUtilities.invokeLater(new Runnable() {
                    public void run() {
                        applyInputHeight();
                    }
                });
            }
        });
"""),
(
"""    /**
     * v3.4.3 可折叠参数面板（wxr 2026-12-04）：API 端点 / Key / 模型 / 协议 / 目标文件，
     * 默认收起，点头部「⚙ 参数设置」展开。
     */
""",
"""    /**
     * v3.8.0 wxr 2026-12-04：按 ioSplit 自身高度重算分隔条，保证输入区始终可见。
     * 分隔条位置 = ioSplit 高度 - 期望输入区高度，并做上下限钳制。
     */
    private void applyInputHeight() {
        if (ioSplit == null) return;
        int sh = ioSplit.getHeight();
        if (sh <= 0) return;
        int want = Config.get().aiInputHeight;
        if (want < 64) want = 64;
        if (want > sh - 90) want = sh - 90;
        if (want < 64) want = 64;
        int loc = sh - want;
        if (loc < 90) loc = 90;
        if (Math.abs(ioSplit.getDividerLocation() - loc) > 2) {
            ioSplit.setDividerLocation(loc);
        }
    }

    /**
     * v3.4.3 可折叠参数面板（wxr 2026-12-04）：API 端点 / Key / 模型 / 协议 / 目标文件，
     * 默认收起，点头部「⚙ 参数设置」展开。
     */
"""),
], 'AiChatPanel')

# ---------------------------------------------------------------- 3) MainFrame：AI 显隐语义化
patch('src/cn/wxr/decompiler/ui/MainFrame.java', [
(
"""    public void toggleAiDock() {
        Container cp = getContentPane();
        if (aiPanel == null) {
            aiPanel = new AiChatPanel(this);
""",
"""    public void toggleAiDock() {
        showAiDock(!aiDockVisible);
    }

    /**
     * v3.8.0 wxr 2026-12-04：AI 停靠面板显隐（语义化版本）。
     * 原来只有 toggleAiDock()，启动恢复显隐时调用它会把状态翻转
     * （记住「显示」→ 恢复后变成「隐藏」），且无法精确控制为关闭状态。
     */
    public void showAiDock(final boolean visible) {
        Container cp = getContentPane();
        if (aiPanel == null) {
            aiPanel = new AiChatPanel(this);
"""),
(
"""        aiDockVisible = !aiDockVisible;
        if (aiDockVisible) {
""",
"""        aiDockVisible = visible;
        if (aiDockVisible) {
"""),
(
"""        // v3.4.0（wxr）：恢复 AI 停靠面板显隐状态（记住上次的样子，不会"下次点开就没了"）
        if (Config.get().aiDockVisible) {
            toggleAiDock();
        }
""",
"""        // v3.8.0 wxr：AI 助手默认关闭。只有用户在设置里显式开启「启动时自动展开」
        // 才恢复上次的展开状态；否则每次启动都保持收起（避免一上来就占掉半屏）。
        if (Config.get().aiDockAutoOpen && Config.get().aiDockVisible) {
            showAiDock(true);
        }
"""),
], 'MainFrame')

# ---------------------------------------------------------------- 4) Config：aiDockAutoOpen
patch('src/cn/wxr/decompiler/core/Config.java', [
(
"""    public volatile boolean aiDockVisible = false;
""",
"""    public volatile boolean aiDockVisible = false;
    /** v3.8.0 wxr：启动时自动展开 AI 助手面板（默认 false → AI 助手默认关闭） */
    public volatile boolean aiDockAutoOpen = false;
"""),
(
"""        aiDockVisible = "true".equalsIgnoreCase(p.getProperty("aiDockVisible"));
""",
"""        aiDockVisible = "true".equalsIgnoreCase(p.getProperty("aiDockVisible"));
        aiDockAutoOpen = "true".equalsIgnoreCase(p.getProperty("aiDockAutoOpen"));
"""),
(
"""        p.setProperty("aiDockVisible", aiDockVisible ? "true" : "false");
""",
"""        p.setProperty("aiDockVisible", aiDockVisible ? "true" : "false");
        p.setProperty("aiDockAutoOpen", aiDockAutoOpen ? "true" : "false");
"""),
], 'Config')

print('A batch done')

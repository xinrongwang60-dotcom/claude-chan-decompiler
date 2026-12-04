/**
 * SettingsDialog —— 设置中心（外观/字号/历史/编辑器/AI）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.I18n;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.net.URI;

/**
 * v3.3.0 设置中心（wxr）。
 *
 * 五页签：关于/支持（默认第一页）· 外观 · 历史备份 · 外部编辑器 · AI 助手。
 * - 关于页：项目/版本/主页 + 开发者「水太寒」 + 联系邮箱（点击复制） + 微信收款码（缩略图点击看大图）。
 * - 外观：主题 / 界面语言（保存后热重建主窗口，与菜单同款逻辑）。
 * - 历史备份：开关 + 保留版本数 / 全局预算 / 过期天数 / 节流秒（v3.2.0 字段收编）。
 * - 外部编辑器：路径手选 + 自动探测（Notepad++ → VS Code → Sublime）。
 * - AI 助手：与 AiChatDialog 顶部配置同一份 Config 字段，两边改都生效。
 * 作者：wxr
 * 日期：2026-12-04
 */
public class SettingsDialog extends JDialog {

    public static final String DEVELOPER = "水太寒";
    public static final String EMAIL = "17538590504@189.cn";
    public static final String GITHUB = "https://github.com/xinrongwang60-dotcom/claude-chan-decompiler";

    /**
     * wxr 2026-12-04（v3.4.0 多语言扩展）：界面语言代码表。
     * 与 MainFrame.buildLanguageMenu 同一套代码；下拉框第 i 项对应 LANGS[i][0]。
     */
    private static final String[][] LANGS = {
            {"zh", "简体中文"}, {"zh-TW", "繁體中文"},
            {"en", "English"}, {"ja", "日本語"}, {"ko", "한국어"},
            {"fr", "Français"}, {"de", "Deutsch"}, {"es", "Español"},
            {"pt", "Português"}, {"it", "Italiano"},
            {"ru", "Русский"}, {"vi", "Tiếng Việt"}};

    /** 语言代码 → 下拉索引；未知代码回落简体中文（0） */
    private static int langIndex(String code) {
        String c = code == null ? "" : code.trim();
        for (int i = 0; i < LANGS.length; i++) {
            if (LANGS[i][0].equalsIgnoreCase(c)) return i;
        }
        return 0;
    }

    /** 下拉索引 → 语言代码；越界回落简体中文（0） */
    private static String langCodeAt(int idx) {
        return idx >= 0 && idx < LANGS.length ? LANGS[idx][0] : "zh";
    }

    private final MainFrame main;

    // 外观
    private final JComboBox<String> themeBox = new JComboBox<String>();
    private final JComboBox<String> langBox = new JComboBox<String>();
    /** v3.4.1 代码字号（11~30，保存后立即应用到所有已开页签） */
    private final JComboBox<Integer> fontBox = new JComboBox<Integer>();
    // v3.6.0 wxr：全局界面字号与缩放
    private final JComboBox<Integer> uiFontBox = new JComboBox<Integer>();
    private final JComboBox<Integer> uiScaleBox = new JComboBox<Integer>();
    /** v3.7.0 wxr：启动时自动检查更新开关 */
    private final JCheckBox updateEnabledBox = new JCheckBox(I18n.t("SettingsDialog.s39"));
    // 历史备份
    private final JCheckBox histEnabled = new JCheckBox(I18n.t("SettingsDialog.s14"));
    private final JTextField histKeep = new JTextField(6);
    private final JTextField histBudget = new JTextField(6);
    private final JTextField histExpire = new JTextField(6);
    private final JTextField histThrottle = new JTextField(6);
    // 外部编辑器
    private final JTextField editorPath = new JTextField(28);
    // v3.8.0 wxr：启动时自动展开 AI 助手（默认关闭，用户可在此开启）
    private final JCheckBox aiAutoOpenBox = new JCheckBox(I18n.t("SettingsDialog.s42"));
    // AI 助手
    private final JComboBox<String> aiBase = new JComboBox<String>();
    private final JPasswordField aiKey = new JPasswordField("", 22);
    private final JComboBox<String> aiModel = new JComboBox<String>();
    /** v3.4.0 API 协议（OpenAI 兼容 / Anthropic），与 AI 面板同一份 Config 字段 */
    private final JComboBox<String> aiProto = new JComboBox<String>();
    private final JComboBox<String> aiScope = new JComboBox<String>(new String[]{
            I18n.t("AiChatDialog.s1"), I18n.t("AiChatDialog.s2")});

    private boolean themeChanged, langChanged;

    /**
     * @param tabIndex 初始页：0=关于/支持（帮助菜单「支持开发者」直接跳这里）
     */
    public SettingsDialog(MainFrame main, int tabIndex) {
        super(main, I18n.t("SettingsDialog.s1"), true);
        this.main = main;
        // wxr 2026-12-04 fix: 必须在 buildUi 之前记录初始页，否则 tabIndex 永远不生效
        this.tabIndex0 = tabIndex;
        buildUi();
        loadValues();
    }

    /** 便捷打开：0=关于/支持 */
    public static void open(MainFrame main, int tabIndex) {
        SettingsDialog d = new SettingsDialog(main, tabIndex);
        d.setVisible(true);
    }

    /** 初始页（构造前记录，buildUi 末尾按此选中；0=关于/支持，「支持开发者」入口直接跳这里） */
    private int tabIndex0;

    // ---------- 构建 UI ----------

    private void buildUi() {
        setLayout(new BorderLayout(0, 6));
        JTabbedPane tabs = new JTabbedPane(JTabbedPane.LEFT);
        tabs.addTab(I18n.t("SettingsDialog.s2"), buildAboutPane());
        tabs.addTab(I18n.t("SettingsDialog.s3"), buildAppearancePane());
        tabs.addTab(I18n.t("SettingsDialog.s4"), buildHistoryPane());
        tabs.addTab(I18n.t("SettingsDialog.s5"), buildEditorPane());
        tabs.addTab(I18n.t("SettingsDialog.s6"), buildAiPane());
        add(tabs, BorderLayout.CENTER);

        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton ok = new JButton(I18n.t("SettingsDialog.s27"));
        JButton cancel = new JButton(I18n.t("SettingsDialog.s28"));
        ok.putClientProperty("modern.accent", true);
        ok.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                if (saveAndApply()) dispose();
            }
        });
        cancel.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        south.add(cancel);
        south.add(ok);
        add(south, BorderLayout.SOUTH);

        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
        setSize(640, 560);
        setLocationRelativeTo(main);
        // 构造里指定的初始页（关于页 = 支持开发者入口）
        if (tabIndex0 > 0) {
            tabs.setSelectedIndex(Math.min(tabIndex0, tabs.getTabCount() - 1));
        }
    }

    // ---------- 页 1：关于 / 支持 ----------

    private JPanel buildAboutPane() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(14, 16, 10, 16));
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0; gc.gridy = 0;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(4, 4, 4, 4);

        Font titleF = new Font(Font.SANS_SERIF, Font.BOLD, 20);
        Font bigF = new Font(Font.SANS_SERIF, Font.PLAIN, 14);
        Font small = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
        Color link = new Color(0x2A, 0x60, 0xA0);

        JLabel title = new JLabel(Config.APP_NAME + "  v" + Config.VERSION);
        title.setFont(titleF);
        p.add(title, gc);

        gc.gridy++;
        JLabel dev = new JLabel(I18n.t("SettingsDialog.s7") + "：" + DEVELOPER);
        dev.setFont(bigF);
        p.add(dev, gc);

        gc.gridy++;
        final JLabel mail = new JLabel(I18n.t("SettingsDialog.s8") + "：" + EMAIL);
        mail.setFont(bigF);
        mail.setForeground(link);
        mail.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        mail.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(EMAIL), null);
                JOptionPane.showMessageDialog(SettingsDialog.this,
                        I18n.t("SettingsDialog.s11"), EMAIL, JOptionPane.INFORMATION_MESSAGE);
            }
        });
        p.add(mail, gc);

        gc.gridy++;
        final JLabel gh = new JLabel(I18n.t("SettingsDialog.s9") + "：" + GITHUB);
        gh.setFont(small);
        gh.setForeground(link);
        gh.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        gh.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                try {
                    Desktop.getDesktop().browse(new URI(GITHUB));
                } catch (Exception ex) {
                    Toolkit.getDefaultToolkit().getSystemClipboard()
                            .setContents(new StringSelection(GITHUB), null);
                }
            }
        });
        p.add(gh, gc);

        // 收款码缩略图（点击看大图，方便扫码）
        gc.gridy++;
        gc.insets = new Insets(10, 4, 2, 4);
        final JLabel qr = new JLabel();
        Image img = loadDonateImage();
        if (img != null) {
            final Image scaled = img.getScaledInstance(200, -1, Image.SCALE_SMOOTH);
            qr.setIcon(new javax.swing.ImageIcon(scaled));
            qr.setToolTipText(I18n.t("SettingsDialog.s10"));
            qr.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            qr.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    showDonateBig(img);
                }
            });
        } else {
            qr.setText(I18n.t("SettingsDialog.s10"));
        }
        p.add(qr, gc);

        gc.gridy++;
        gc.insets = new Insets(2, 4, 8, 4);
        JLabel tip = new JLabel(I18n.t("SettingsDialog.s10"));
        tip.setFont(small);
        p.add(tip, gc);

        // v3.7.0 wxr：更新检查设置（低风险版，只检查/只提示）
        gc.gridy++;
        gc.insets = new Insets(12, 4, 4, 4);
        JPanel updateRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        updateRow.setOpaque(false);
        updateRow.add(updateEnabledBox);
        JButton checkNow = new JButton(I18n.t("SettingsDialog.s40"));
        checkNow.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                if (main != null) main.checkUpdateAsync(true);
            }
        });
        updateRow.add(checkNow);
        p.add(updateRow, gc);

        JScrollPane sp = new JScrollPane(p);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.add(sp, BorderLayout.CENTER);
        return wrap;
    }

    /** 读打包资源里的收款码（jar 根 /donate.png），缺失返回 null */
    private Image loadDonateImage() {
        try {
            java.io.InputStream in = SettingsDialog.class.getResourceAsStream("/donate.png");
            if (in == null) return null;
            byte[] buf = new byte[4096];
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bo.toByteArray()));
        } catch (Exception e) {
            return null;
        }
    }

    /** 收款码大图窗口（方便扫码） */
    private void showDonateBig(final Image img) {
        JFrame f = new JFrame(I18n.t("SettingsDialog.s10"));
        JLabel lb = new JLabel(new javax.swing.ImageIcon(img));
        lb.setHorizontalAlignment(JLabel.CENTER);
        f.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        f.getContentPane().add(new JScrollPane(lb));
        f.setSize(img.getWidth(null) + 40, Math.min(img.getHeight(null) + 40, 900));
        f.setLocationRelativeTo(this);
        f.setVisible(true);
    }

    // ---------- 页 2：外观 ----------

    private JPanel buildAppearancePane() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(16, 16, 10, 16));
        GridBagConstraints gc = new GridBagConstraints();
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(6, 4, 6, 4);
        gc.gridx = 0; gc.gridy = 0;
        p.add(new JLabel(I18n.t("SettingsDialog.s12")), gc);
        gc.gridx = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
        for (ThemeManager.Palette pal : ThemeManager.builtins()) themeBox.addItem(pal.id + " · " + pal.name);
        p.add(themeBox, gc);
        gc.gridx = 0; gc.gridy = 1; gc.fill = GridBagConstraints.NONE; gc.weightx = 0;
        p.add(new JLabel(I18n.t("SettingsDialog.s13")), gc);
        gc.gridx = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
        langBox.addItem("简体中文 (zh)");
        langBox.addItem("繁體中文 (zh-TW)");
        langBox.addItem("English (en)");
        langBox.addItem("日本語 (ja)");
        langBox.addItem("한국어 (ko)");
        langBox.addItem("Français (fr)");
        langBox.addItem("Deutsch (de)");
        langBox.addItem("Español (es)");
        langBox.addItem("Português (pt)");
        langBox.addItem("Italiano (it)");
        langBox.addItem("Русский (ru)");
        langBox.addItem("Tiếng Việt (vi)");
        p.add(langBox, gc);
        // v3.6.0 wxr：字号与缩放——参考 web 组件库「用户能一眼看清」原则，三项集中外观页
        int[] fontSizes = {12, 13, 14, 15, 16, 17, 18, 20, 22};
        for (int v : fontSizes) fontBox.addItem(v);
        for (int v : fontSizes) uiFontBox.addItem(v);
        int[] scales = {80, 90, 100, 110, 120, 130, 140, 150};
        for (int v : scales) uiScaleBox.addItem(v);
        String[] sizeLabels = {
                I18n.t("SettingsDialog.s36"),  // 代码字号
                I18n.t("SettingsDialog.s37"),  // 界面字号
                I18n.t("SettingsDialog.s38")   // 界面缩放
        };
        JComboBox<Integer>[] boxes = new JComboBox[]{fontBox, uiFontBox, uiScaleBox};
        for (int i = 0; i < boxes.length; i++) {
            gc.gridx = 0; gc.gridy = i + 2; gc.fill = GridBagConstraints.NONE; gc.weightx = 0;
            p.add(new JLabel(sizeLabels[i]), gc);
            gc.gridx = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
            p.add(boxes[i], gc);
        }
        return p;
    }

    // ---------- 页 3：历史备份 ----------

    private JPanel buildHistoryPane() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(16, 16, 10, 16));
        GridBagConstraints gc = new GridBagConstraints();
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(5, 4, 5, 4);
        gc.gridx = 0; gc.gridy = 0; gc.gridwidth = 2;
        p.add(histEnabled, gc);
        gc.gridwidth = 1;
        String[] labels = {
                I18n.t("SettingsDialog.s15"), I18n.t("SettingsDialog.s16"),
                I18n.t("SettingsDialog.s17"), I18n.t("SettingsDialog.s18")};
        JTextField[] fields = {histKeep, histBudget, histExpire, histThrottle};
        for (int i = 0; i < labels.length; i++) {
            gc.gridx = 0; gc.gridy = i + 1;
            p.add(new JLabel(labels[i]), gc);
            gc.gridx = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
            p.add(fields[i], gc);
            gc.fill = GridBagConstraints.NONE; gc.weightx = 0;
        }
        return p;
    }

    // ---------- 页 4：外部编辑器 ----------

    private JPanel buildEditorPane() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(16, 16, 10, 16));
        GridBagConstraints gc = new GridBagConstraints();
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(6, 4, 6, 4);
        gc.gridx = 0; gc.gridy = 0; gc.gridwidth = 3;
        p.add(new JLabel(I18n.t("SettingsDialog.s19")), gc);
        gc.gridwidth = 1; gc.gridy = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
        p.add(editorPath, gc);
        gc.gridx = 1; gc.fill = GridBagConstraints.NONE; gc.weightx = 0;
        JButton browse = new JButton(I18n.t("SettingsDialog.s20"));
        browse.setMargin(new Insets(1, 10, 1, 10));
        browse.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                JFileChooser fc = new JFileChooser(editorPath.getText().isEmpty() ? null : new File(editorPath.getText()));
                if (fc.showOpenDialog(SettingsDialog.this) == JFileChooser.APPROVE_OPTION)
                    editorPath.setText(fc.getSelectedFile().getAbsolutePath());
            }
        });
        p.add(browse, gc);
        gc.gridx = 2;
        JButton detect = new JButton(I18n.t("SettingsDialog.s21"));
        detect.setMargin(new Insets(1, 10, 1, 10));
        detect.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                File f = cn.wxr.decompiler.core.ExternalEditor.detect();
                if (f != null) editorPath.setText(f.getAbsolutePath());
                else JOptionPane.showMessageDialog(SettingsDialog.this, I18n.t("SettingsDialog.s22"));
            }
        });
        p.add(detect, gc);
        return p;
    }

    // ---------- 页 5：AI 助手 ----------

    private JPanel buildAiPane() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(16, 16, 10, 16));
        GridBagConstraints gc = new GridBagConstraints();
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(6, 4, 6, 4);
        String[] labels = {
                I18n.t("SettingsDialog.s23"), I18n.t("SettingsDialog.s24"),
                I18n.t("SettingsDialog.s25"), I18n.t("AiChatDialog.s55"),
                I18n.t("SettingsDialog.s26")};
        for (int i = 0; i < labels.length; i++) {
            gc.gridx = 0; gc.gridy = i; gc.fill = GridBagConstraints.NONE; gc.weightx = 0;
            p.add(new JLabel(labels[i]), gc);
            gc.gridx = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
            if (i == 0) {
                aiBase.setEditable(true);
                aiBase.addItem("https://api.deepseek.com/v1");
                aiBase.addItem("https://api.moonshot.cn/v1");
                aiBase.addItem("https://api.openai.com/v1");
                aiBase.addItem("https://api.anthropic.com");
                aiBase.addItem("https://generativelanguage.googleapis.com/v1beta/openai");
                aiBase.addItem("https://api.groq.com/openai/v1");
                aiBase.addItem("https://dashscope.aliyuncs.com/compatible-mode/v1");
                aiBase.addItem("https://open.bigmodel.cn/api/paas/v4");
                aiBase.addItem("http://localhost:11434/v1");
                p.add(aiBase, gc);
            } else if (i == 1) {
                aiKey.setEchoChar('•');
                p.add(aiKey, gc);
            } else if (i == 2) {
                aiModel.setEditable(true);
                aiModel.addItem("deepseek-chat");
                aiModel.addItem("deepseek-reasoner");
                aiModel.addItem("kimi-k2");
                aiModel.addItem("gpt-4o");
                aiModel.addItem("gpt-4o-mini");
                aiModel.addItem("gpt-5-codex");
                aiModel.addItem("claude-sonnet-4-5");
                aiModel.addItem("gemini-2.5-flash");
                aiModel.addItem("qwen-max");
                aiModel.addItem("glm-4.6");
                p.add(aiModel, gc);
            } else if (i == 3) {
                aiProto.addItem("OpenAI 兼容");
                aiProto.addItem("Anthropic (Claude)");
                p.add(aiProto, gc);
            } else {
                p.add(aiScope, gc);
            }
        }
        // v3.8.0 wxr：AI 助手默认关闭，这里给一个可见开关
        gc.gridx = 0; gc.gridy = labels.length; gc.fill = GridBagConstraints.NONE; gc.weightx = 0;
        p.add(new JLabel(""), gc);
        gc.gridx = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
        p.add(aiAutoOpenBox, gc);
        return p;
    }

    // ---------- 读值 / 保存 ----------

    private void loadValues() {
        Config c = Config.get();
        // 外观
        for (int i = 0; i < themeBox.getItemCount(); i++) {
            if (themeBox.getItemAt(i).startsWith(c.theme + " ")) {
                themeBox.setSelectedIndex(i);
                break;
            }
        }
        langBox.setSelectedIndex("en".equals(c.uiLanguage) ? 1
                : "ja".equals(c.uiLanguage) ? 2 : "ko".equals(c.uiLanguage) ? 3 : 0);
        // v3.6.0 wxr：字号/缩放回填
        fontBox.setSelectedItem(Integer.valueOf(c.editorFontSize));
        uiFontBox.setSelectedItem(Integer.valueOf(c.uiFontSize));
        uiScaleBox.setSelectedItem(Integer.valueOf(c.uiScale));
        // v3.7.0 wxr：更新检查开关
        updateEnabledBox.setSelected(c.updateCheckEnabled);
        // v3.8.0 wxr：AI 助手启动时自动展开开关
        aiAutoOpenBox.setSelected(c.aiDockAutoOpen);
        // 历史备份
        histEnabled.setSelected(c.historyEnabled);
        histKeep.setText(String.valueOf(c.historyKeep));
        histBudget.setText(String.valueOf(c.historyBudgetMB));
        histExpire.setText(String.valueOf(c.historyExpireDays));
        histThrottle.setText(String.valueOf(c.historyThrottleSec));
        // 外部编辑器
        editorPath.setText(c.externalEditor == null ? "" : c.externalEditor.getAbsolutePath());
        // AI
        aiBase.setSelectedItem(c.aiBaseUrl);
        aiKey.setText(c.aiApiKey);
        if (c.aiModel != null && !c.aiModel.isEmpty()) aiModel.setSelectedItem(c.aiModel);
        aiProto.setSelectedIndex("anthropic".equals(c.aiProto) ? 1 : 0);
        aiScope.setSelectedIndex("full".equals(c.aiScope) ? 1 : 0);
    }

    /** 保存全部页签；主题/语言变更走热重建。返回 true=可关闭对话框 */
    private boolean saveAndApply() {
        Config c = Config.get();
        try {
            // 外观
            Object th = themeBox.getSelectedItem();
            String newTheme = th == null ? c.theme : th.toString().split(" · ")[0];
            themeChanged = !newTheme.equals(c.theme);
            // wxr 2026-12-04 v3.4.1 修复：原来只识别 (en)/(ja)/(ko) 结尾，选其它语言保存会切回 zh；
            // 改用 langCodeAt 全表映射
            String langCode = langCodeAt(langBox.getSelectedIndex());
            langChanged = !langCode.equals(I18n.lang());
            // v3.6.0 wxr：字号/缩放
            Integer fs = (Integer) fontBox.getSelectedItem();
            c.editorFontSize = fs == null ? 15 : fs;
            Integer ufs = (Integer) uiFontBox.getSelectedItem();
            c.uiFontSize = ufs == null ? 13 : ufs;
            Integer us = (Integer) uiScaleBox.getSelectedItem();
            c.uiScale = us == null ? 100 : us;
            // v3.7.0 wxr：更新检查开关
            c.updateCheckEnabled = updateEnabledBox.isSelected();
            // 历史备份
            c.historyEnabled = histEnabled.isSelected();
            c.historyKeep = Math.max(1, Integer.parseInt(histKeep.getText().trim()));
            c.historyBudgetMB = Math.max(10, Integer.parseInt(histBudget.getText().trim()));
            c.historyExpireDays = Math.max(0, Integer.parseInt(histExpire.getText().trim()));
            c.historyThrottleSec = Math.max(0, Integer.parseInt(histThrottle.getText().trim()));
            // 外部编辑器
            String ep = editorPath.getText().trim();
            c.externalEditor = ep.isEmpty() ? null : new File(ep);
            // AI
            Object b = aiBase.getSelectedItem();
            if (b != null && !b.toString().trim().isEmpty()) c.aiBaseUrl = b.toString().trim();
            c.aiApiKey = new String(aiKey.getPassword()).trim();
            Object m = aiModel.getSelectedItem();
            c.aiModel = m == null ? "" : m.toString().trim();
            c.aiProto = aiProto.getSelectedIndex() == 1 ? "anthropic" : "openai";
            c.aiScope = aiScope.getSelectedIndex() == 1 ? "full" : "tool";
            // v3.8.0 wxr：AI 助手默认关闭，此开关决定启动时是否自动展开面板
            c.aiDockAutoOpen = aiAutoOpenBox.isSelected();
            c.save();
        } catch (NumberFormatException nfe) {
            JOptionPane.showMessageDialog(this,
                    I18n.t("SettingsDialog.s33") + nfe.getMessage(), // 数值无效：
                    I18n.t("SettingsDialog.s1"), JOptionPane.ERROR_MESSAGE);
            return false;
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, String.valueOf(ex),
                    I18n.t("SettingsDialog.s1"), JOptionPane.ERROR_MESSAGE);
            return false;
        }
        // 字号立即生效（不重建窗口；若同时切了语言，重建后新窗口也会按配置应用）
        main.applyEditorFontSize(c.editorFontSize);
        // v3.6.0 wxr：全局字号即时应用（不重建窗口）
        ModernUI.applyFontSize(main);
        for (java.awt.Window w : java.awt.Window.getWindows()) {
            if (w != main && w.isShowing()) ModernUI.applyFontSize(w);
        }
        // 语言优先重建（重建后主题跟随配置），其次主题重建
        if (langChanged) {
            main.restartWithLanguage(langCodeAt(langBox.getSelectedIndex()));
        } else if (themeChanged) {
            Object th = themeBox.getSelectedItem();
            main.restartWithTheme(th.toString().split(" · ")[0]);
        }
        return true;
    }
}

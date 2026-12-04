/**
 * EngineDialog —— 引擎路径与参数设置对话框
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.EngineOptions;
import cn.wxr.decompiler.core.I18n;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.io.IOException;

/**
 * 引擎路径 + 参数设置（v3.5.0 加引擎参数页，wxr 2026-12-04）
 *
 * 参数名从 Fernflower 内核常量池实测提取，预设 default/fast/fidelity/obfuscated/custom，
 * 改参数保存后自动让反编译缓存失效（Project.cacheTag 含参数指纹）。
 */
public class EngineDialog extends JDialog {
    private final MainFrame main;
    private final JTextField tfJava = new JTextField(44);
    private final JTextField tfFern = new JTextField(44);
    private final JTextField tfCfr = new JTextField(44);
    private final JTextField tfDex = new JTextField(44);
    private final JTextField tfJadx = new JTextField(44);

    // v3.5.0 参数页
    private final JComboBox<String> presetBox = new JComboBox<String>();
    private final JComboBox<String> threadsBox = new JComboBox<String>();
    private final JCheckBox prefetchChk = new JCheckBox(I18n.t("EngineDialog.s468"));
    private final JTextField prefetchSize = new JTextField(6);
    private final JTextField ffCustom = new JTextField(36);
    private final JTextField cfrOpt = new JTextField(36);
    private final JLabel presetHint = new JLabel();

    public EngineDialog(MainFrame main) {
        super(main, I18n.t("EngineDialog.s440"), true);
        this.main = main;
        Config c = Config.get();
        tfJava.setText(c.engineJava == null ? "" : c.engineJava.getAbsolutePath());
        tfFern.setText(c.fernflowerJar == null ? "" : c.fernflowerJar.getAbsolutePath());
        tfCfr.setText(c.cfrJar == null ? "" : c.cfrJar.getAbsolutePath());
        tfDex.setText(c.dex2jarJar == null ? "" : c.dex2jarJar.getAbsolutePath());
        tfJadx.setText(c.jadxJar == null ? "" : c.jadxJar.getAbsolutePath());

        for (String p : EngineOptions.PRESETS) presetBox.addItem(p);
        presetBox.setSelectedItem(c.ffPreset == null ? "default" : c.ffPreset);
        threadsBox.addItem(I18n.t("EngineDialog.s467")); // 自动 = 0
        for (int i = 1; i <= 16; i++) threadsBox.addItem(String.valueOf(i));
        threadsBox.setSelectedIndex(c.engineThreads > 0 && c.engineThreads <= 16
                ? c.engineThreads : 0);
        prefetchChk.setSelected(c.prefetchEnabled);
        prefetchSize.setText(String.valueOf(c.prefetchSize));
        ffCustom.setText(c.ffCustom == null ? "" : c.ffCustom);
        cfrOpt.setText(c.cfrOptions == null ? "" : c.cfrOptions);
        updateHint();
        presetBox.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { updateHint(); }
        });

        setLayout(new BorderLayout(8, 8));
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab(I18n.t("EngineDialog.s440"), buildPathPane());
        tabs.addTab(I18n.t("EngineDialog.s464"), buildOptionsPane());
        add(tabs, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton bTest = new JButton(I18n.t("EngineDialog.s446"));
        bTest.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { test(); }
        });
        JButton bSave = new JButton(I18n.t("MainFrame.s85"));
        bSave.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { save(); }
        });
        JButton bCancel = new JButton(I18n.t("MainFrame.s25"));
        bCancel.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { dispose(); }
        });
        buttons.add(bTest);
        buttons.add(bSave);
        buttons.add(bCancel);
        add(buttons, BorderLayout.SOUTH);
        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
        pack();
        setLocationRelativeTo(main);
    }

    private JPanel buildPathPane() {
        JPanel form = new JPanel(new BorderLayout(4, 8));
        JPanel rows = new JPanel(new BorderLayout(0, 8));
        rows.add(row(I18n.t("EngineDialog.s441"), tfJava), BorderLayout.NORTH);
        JPanel mid = new JPanel(new BorderLayout(0, 8));
        mid.add(row(I18n.t("EngineDialog.s442"), tfFern), BorderLayout.NORTH);
        mid.add(row(I18n.t("EngineDialog.s443"), tfCfr), BorderLayout.CENTER);
        JPanel low = new JPanel(new BorderLayout(0, 8));
        low.add(row(I18n.t("EngineDialog.s444"), tfDex), BorderLayout.NORTH);
        low.add(row(I18n.t("EngineDialog.s445"), tfJadx), BorderLayout.CENTER);
        mid.add(low, BorderLayout.SOUTH);
        rows.add(mid, BorderLayout.CENTER);
        form.add(rows, BorderLayout.CENTER);
        form.setBorder(BorderFactory.createEmptyBorder(10, 12, 4, 12));
        return form;
    }

    /** v3.5.0 参数页：预设 + 并行数 + 批量预取 + 高级串 */
    private JPanel buildOptionsPane() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(12, 14, 8, 14));
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 6, 4, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.gridwidth = 1;

        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0;
        p.add(new JLabel(I18n.t("EngineDialog.s465")), gc);
        gc.gridx = 1; gc.weightx = 1;
        presetBox.setPreferredSize(new java.awt.Dimension(260, 28));
        p.add(presetBox, gc);
        gc.gridx = 2; gc.weightx = 0;
        p.add(presetHint, gc);

        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0;
        p.add(new JLabel(I18n.t("EngineDialog.s466")), gc);
        gc.gridx = 1; gc.weightx = 1;
        threadsBox.setPreferredSize(new java.awt.Dimension(260, 28));
        p.add(threadsBox, gc);

        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0;
        p.add(new JLabel(I18n.t("EngineDialog.s468")), gc);
        gc.gridx = 1; gc.weightx = 1;
        JPanel pre = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        pre.add(prefetchChk);
        pre.add(prefetchSize);
        pre.add(new JLabel("个/批"));
        p.add(pre, gc);
        gc.gridx = 2; gc.weightx = 0;
        p.add(new JLabel(I18n.t("EngineDialog.s469")), gc);

        gc.gridx = 0; gc.gridy = 3; gc.weightx = 0;
        p.add(new JLabel("Fernflower"), gc);
        gc.gridx = 1; gc.gridwidth = 2; gc.weightx = 1;
        ffCustom.setPreferredSize(new java.awt.Dimension(420, 28));
        p.add(ffCustom, gc);
        gc.gridwidth = 1;

        gc.gridx = 0; gc.gridy = 4; gc.weightx = 0;
        p.add(new JLabel(I18n.t("EngineDialog.s471")), gc);
        gc.gridx = 1; gc.gridwidth = 2; gc.weightx = 1;
        cfrOpt.setPreferredSize(new java.awt.Dimension(420, 28));
        p.add(cfrOpt, gc);
        gc.gridwidth = 1;

        gc.gridx = 0; gc.gridy = 5; gc.gridwidth = 3; gc.weightx = 1;
        JLabel note = new JLabel(I18n.t("EngineDialog.s470") + " / " + I18n.t("EngineDialog.s472"));
        note.setForeground(ModernUI.MUTED);
        p.add(note, gc);
        return p;
    }

    private void updateHint() {
        Object o = presetBox.getSelectedItem();
        presetHint.setText(EngineOptions.presetHint(o == null ? "default" : o.toString()));
        presetHint.setForeground(ModernUI.MUTED);
    }

    private JPanel row(String label, final JTextField tf) {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        p.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        JLabel l = new JLabel(label);
        l.setPreferredSize(new java.awt.Dimension(300, l.getPreferredSize().height));
        p.add(l, BorderLayout.WEST);
        p.add(tf, BorderLayout.CENTER);
        JButton b = new JButton(I18n.t("DiffDialog.s431"));
        b.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                JFileChooser fc = new JFileChooser();
                fc.setFileSelectionMode(JFileChooser.FILES_ONLY);
                if (fc.showOpenDialog(EngineDialog.this) == JFileChooser.APPROVE_OPTION)
                    tf.setText(fc.getSelectedFile().getAbsolutePath());
            }
        });
        p.add(b, BorderLayout.EAST);
        return p;
    }

    private void test() {
        StringBuilder sb = new StringBuilder();
        File j = new File(tfJava.getText().trim());
        int major = Config.majorOf(j);
        sb.append(I18n.t("EngineDialog.s447")).append(j.isFile() ? I18n.t("EngineDialog.s448") : I18n.t("EngineDialog.s449"));
        if (j.isFile()) sb.append(I18n.t("EngineDialog.s450")).append(major >= 0 ? String.valueOf(major) : "?");
        sb.append('\n');
        File fern = new File(tfFern.getText().trim());
        sb.append(I18n.t("EngineDialog.s451")).append(fern.isFile() ? I18n.t("EngineDialog.s448") : I18n.t("EngineDialog.s449")).append('\n');
        if (fern.isFile())
            sb.append("  → ").append(fern.isFile() && major >= 21 ? I18n.t("EngineDialog.s452")
                    : I18n.t("EngineDialog.s453") + major).append('\n');
        File cfr = new File(tfCfr.getText().trim());
        sb.append(I18n.t("EngineDialog.s454")).append(cfr.isFile() ? I18n.t("EngineDialog.s448") : I18n.t("EngineDialog.s455")).append('\n');
        if (cfr.isFile())
            sb.append("  → ").append(major >= 8 ? I18n.t("MainFrame.s358") : I18n.t("EngineDialog.s456")).append('\n');
        File dex = new File(tfDex.getText().trim());
        sb.append(I18n.t("EngineDialog.s457")).append(dex.isFile() ? I18n.t("EngineDialog.s448") : I18n.t("EngineDialog.s458")).append('\n');
        File jadx = new File(tfJadx.getText().trim());
        sb.append(I18n.t("EngineDialog.s459")).append(jadx.isFile() ? I18n.t("EngineDialog.s448") : I18n.t("EngineDialog.s460")).append('\n');
        if (jadx.isFile())
            sb.append("  → ").append(major >= 11 ? I18n.t("EngineDialog.s461")
                    : I18n.t("EngineDialog.s462") + major).append('\n');
        // v3.5.0 参数预览
        sb.append("\nFernflower: ").append(EngineOptions.fernflower(Config.get()));
        JTextArea ta = new JTextArea(sb.toString());
        ta.setEditable(false);
        JOptionPane.showMessageDialog(this, ta, I18n.t("EngineDialog.s463"), JOptionPane.INFORMATION_MESSAGE);
    }

    private void save() {
        Config c = Config.get();
        c.engineJava = emptyToNull(tfJava.getText());
        c.fernflowerJar = emptyToNull(tfFern.getText());
        c.cfrJar = emptyToNull(tfCfr.getText());
        c.dex2jarJar = emptyToNull(tfDex.getText());
        c.jadxJar = emptyToNull(tfJadx.getText());
        // v3.5.0 参数
        String preset = presetBox.getSelectedItem() == null ? "default" : presetBox.getSelectedItem().toString();
        EngineOptions.applyPreset(c, preset);
        c.ffPreset = preset;
        c.engineThreads = threadsBox.getSelectedIndex() == 0 ? 0 : threadsBox.getSelectedIndex();
        c.prefetchEnabled = prefetchChk.isSelected();
        try {
            c.prefetchSize = Integer.parseInt(prefetchSize.getText().trim());
        } catch (Exception ex) {
            c.prefetchSize = 40;
        }
        if (c.prefetchSize < 0 || c.prefetchSize > 500) c.prefetchSize = 40;
        c.ffCustom = ffCustom.getText().trim();
        c.cfrOptions = cfrOpt.getText().trim();
        try {
            c.save();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, I18n.t("DiffDialog.s439") + ex.getMessage(), I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
            return;
        }
        main.refreshEngines();
        dispose();
    }

    private static File emptyToNull(String s) {
        if (s == null) return null;
        s = s.trim();
        return s.isEmpty() ? null : new File(s);
    }
}

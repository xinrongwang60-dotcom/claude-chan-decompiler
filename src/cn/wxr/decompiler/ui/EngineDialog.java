package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.Config;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.io.IOException;

/** 引擎路径设置 */
public class EngineDialog extends JDialog {
    private final MainFrame main;
    private final JTextField tfJava = new JTextField(44);
    private final JTextField tfFern = new JTextField(44);
    private final JTextField tfCfr = new JTextField(44);
    private final JTextField tfDex = new JTextField(44);
    private final JTextField tfJadx = new JTextField(44);

    public EngineDialog(MainFrame main) {
        super(main, "引擎设置", true);
        this.main = main;
        Config c = Config.get();
        tfJava.setText(c.engineJava == null ? "" : c.engineJava.getAbsolutePath());
        tfFern.setText(c.fernflowerJar == null ? "" : c.fernflowerJar.getAbsolutePath());
        tfCfr.setText(c.cfrJar == null ? "" : c.cfrJar.getAbsolutePath());
        tfDex.setText(c.dex2jarJar == null ? "" : c.dex2jarJar.getAbsolutePath());
        tfJadx.setText(c.jadxJar == null ? "" : c.jadxJar.getAbsolutePath());
        setLayout(new BorderLayout(8, 8));
        JPanel form = new JPanel(new BorderLayout(4, 8));
        JPanel rows = new JPanel(new BorderLayout(0, 8));
        rows.add(row("引擎运行时 java.exe（Fernflower 需 21+，推荐 IDEA 自带 JBR）", tfJava), BorderLayout.NORTH);
        JPanel mid = new JPanel(new BorderLayout(0, 8));
        mid.add(row("Fernflower 内核 java-decompiler.jar", tfFern), BorderLayout.NORTH);
        mid.add(row("CFR 内核 cfr-bcv.jar（可选备用）", tfCfr), BorderLayout.CENTER);
        JPanel low = new JPanel(new BorderLayout(0, 8));
        low.add(row("dex2jar 内核 dex2jar-bcv.jar（apk/dex 支持）", tfDex), BorderLayout.NORTH);
        low.add(row("jadx 内核 jadx-*-all.jar（可选第三引擎，需 Java 11+）", tfJadx), BorderLayout.CENTER);
        mid.add(low, BorderLayout.SOUTH);
        rows.add(mid, BorderLayout.CENTER);
        form.add(rows, BorderLayout.CENTER);
        form.setBorder(BorderFactory.createEmptyBorder(10, 12, 4, 12));
        add(form, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton bTest = new JButton("测试");
        bTest.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                test();
            }
        });
        JButton bSave = new JButton("保存");
        bSave.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                save();
            }
        });
        JButton bCancel = new JButton("取消");
        bCancel.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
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

    private JPanel row(String label, final JTextField tf) {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        p.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        JLabel l = new JLabel(label);
        l.setPreferredSize(new java.awt.Dimension(300, l.getPreferredSize().height));
        p.add(l, BorderLayout.WEST);
        p.add(tf, BorderLayout.CENTER);
        JButton b = new JButton("浏览…");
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
        sb.append("运行时 java：").append(j.isFile() ? "存在" : "【不存在】");
        if (j.isFile()) sb.append("，版本 ").append(major >= 0 ? String.valueOf(major) : "?");
        sb.append('\n');
        File fern = new File(tfFern.getText().trim());
        sb.append("Fernflower 内核：").append(fern.isFile() ? "存在" : "【不存在】").append('\n');
        if (fern.isFile())
            sb.append("  → ").append(fern.isFile() && major >= 21 ? "可用（运行时满足 21+）"
                    : "不可用：内核需 Java 21+，当前 " + major).append('\n');
        File cfr = new File(tfCfr.getText().trim());
        sb.append("CFR 内核：").append(cfr.isFile() ? "存在" : "【不存在，可不配置】").append('\n');
        if (cfr.isFile())
            sb.append("  → ").append(major >= 8 ? "可用" : "不可用：需 Java 8+").append('\n');
        File dex = new File(tfDex.getText().trim());
        sb.append("dex2jar 内核：").append(dex.isFile() ? "存在" : "【不存在，apk/dex 将无法打开】").append('\n');
        File jadx = new File(tfJadx.getText().trim());
        sb.append("jadx 内核：").append(jadx.isFile() ? "存在" : "【不存在，可选】").append('\n');
        if (jadx.isFile())
            sb.append("  → ").append(major >= 11 ? "可用（运行时满足 11+）"
                    : "不可用：jadx 需 Java 11+，当前 " + major).append('\n');
        JTextArea ta = new JTextArea(sb.toString());
        ta.setEditable(false);
        JOptionPane.showMessageDialog(this, ta, "测试结果", JOptionPane.INFORMATION_MESSAGE);
    }

    private void save() {
        Config c = Config.get();
        c.engineJava = emptyToNull(tfJava.getText());
        c.fernflowerJar = emptyToNull(tfFern.getText());
        c.cfrJar = emptyToNull(tfCfr.getText());
        c.dex2jarJar = emptyToNull(tfDex.getText());
        c.jadxJar = emptyToNull(tfJadx.getText());
        try {
            c.save();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "保存失败: " + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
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

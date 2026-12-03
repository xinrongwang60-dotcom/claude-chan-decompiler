package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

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
        super(main, I18n.t("EngineDialog.s440"), true);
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
        add(form, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton bTest = new JButton(I18n.t("EngineDialog.s446"));
        bTest.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                test();
            }
        });
        JButton bSave = new JButton(I18n.t("MainFrame.s85"));
        bSave.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                save();
            }
        });
        JButton bCancel = new JButton(I18n.t("MainFrame.s25"));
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

/**
 * ReplaceDialog —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

import cn.wxr.decompiler.core.EditTool;
import cn.wxr.decompiler.core.Project;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;

/** 查找替换：预览差异、全工程/当前文件、执行前自动快照 */
public class ReplaceDialog extends JDialog {
    private final MainFrame main;
    private final JTextField find = new JTextField(24);
    private final JTextField repl = new JTextField(24);
    private final JCheckBox regex = new JCheckBox(I18n.t("ReplaceDialog.s495"));
    private final JCheckBox ignoreCase = new JCheckBox(I18n.t("ReplaceDialog.s496"), true);
    private final JCheckBox fuzzy = new JCheckBox(I18n.t("ReplaceDialog.s497"));
    private final JRadioButton scopeAll = new JRadioButton(I18n.t("ReplaceDialog.s498"), true);
    private final JRadioButton scopeCur = new JRadioButton(I18n.t("ReplaceDialog.s499"), false);
    private final JTextArea preview = new JTextArea(16, 90);
    private final JLabel status = new JLabel(I18n.t("ReplaceDialog.s500"));
    private final JButton doBtn = new JButton(I18n.t("ReplaceDialog.s501"));
    private String currentRel;

    public ReplaceDialog(MainFrame main) {
        super(main, I18n.t("ReplaceDialog.s502"), true);
        this.main = main;
        currentRel = main.activeJavaRel();
        String prefill = main.replacePrefill(); // v3.1.0 大对话框「打开替换对话框」带过来的查找词
        if (prefill != null && !prefill.isEmpty()) find.setText(prefill);
        Project p = main.getProject();
        if (p == null) {
            JOptionPane.showMessageDialog(main, I18n.t("MainFrame.s230"), I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            dispose();
            return;
        }
        setLayout(new BorderLayout(6, 6));
        JPanel form = new JPanel(new BorderLayout(0, 4));
        JPanel r1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        r1.add(new JLabel(I18n.t("CodeView.s376")));
        r1.add(find);
        r1.add(new JLabel(I18n.t("ReplaceDialog.s503")));
        r1.add(repl);
        JPanel r2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        r2.add(regex);
        r2.add(ignoreCase);
        r2.add(fuzzy);
        r2.add(new JLabel(I18n.t("ReplaceDialog.s504")));
        r2.add(scopeAll);
        r2.add(scopeCur);
        javax.swing.ButtonGroup bg = new javax.swing.ButtonGroup();
        bg.add(scopeAll);
        bg.add(scopeCur);
        if (currentRel == null) {
            scopeCur.setEnabled(false);
            scopeCur.setText(I18n.t("ReplaceDialog.s505"));
        } else {
            scopeCur.setText(I18n.t("ReplaceDialog.s506") + currentRel);
        }
        form.add(r1, BorderLayout.NORTH);
        form.add(r2, BorderLayout.SOUTH);
        form.setBorder(BorderFactory.createEmptyBorder(8, 10, 2, 10));
        add(form, BorderLayout.NORTH);

        preview.setEditable(false);
        preview.setFont(new Font("Consolas", Font.PLAIN, 12));
        add(new JScrollPane(preview), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(6, 0));
        bottom.setBorder(BorderFactory.createEmptyBorder(2, 10, 8, 10));
        bottom.add(status, BorderLayout.CENTER);
        JPanel bs = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton pv = new JButton(I18n.t("ReplaceDialog.s507"));
        JButton close = new JButton(I18n.t("ApkInfoDialog.s402"));
        bs.add(pv);
        bs.add(doBtn);
        bs.add(close);
        bottom.add(bs, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);
        pv.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                startPreview();
            }
        });
        doBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                startReplace();
            }
        });
        close.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
        pack();
        setLocationRelativeTo(main);
    }

    private String scopeRel() {
        return scopeCur.isSelected() ? currentRel : null;
    }

    private boolean validateInput() {
        if (find.getText().isEmpty()) {
            status.setText(I18n.t("ReplaceDialog.s508"));
            return false;
        }
        if (fuzzy.isSelected()) {
            status.setText(I18n.t("ReplaceDialog.s509"));
            return false;
        }
        if (regex.isSelected()) {
            try {
                java.util.regex.Pattern.compile(find.getText());
            } catch (Exception ex) {
                status.setText(I18n.t("ReplaceDialog.s510") + ex.getMessage());
                return false;
            }
        }
        return true;
    }

    private void startPreview() {
        if (!validateInput()) return;
        final Project p = main.getProject();
        if (p == null) return;
        final String f = find.getText(), r = repl.getText();
        final boolean re = regex.isSelected(), ic = ignoreCase.isSelected();
        final String only = scopeRel();
        status.setText(I18n.t("ReplaceDialog.s511"));
        main.progressIndeterminate(true);
        new SwingWorker<EditTool.Preview, Void>() {
            protected EditTool.Preview doInBackground() throws Exception {
                return EditTool.preview(p.decompiledDir, f, r, re, ic, only, new Project.Progress() {
                    public boolean on(String note, int done, int total) {
                        main.progressValue(done, total);
                        return true;
                    }
                });
            }

            protected void done() {
                main.progressIndeterminate(false);
                try {
                    EditTool.Preview pv = get();
                    StringBuilder sb = new StringBuilder();
                    sb.append(I18n.t("ReplaceDialog.s512")).append(pv.total).append(I18n.t("ReplaceDialog.s513")).append(pv.changes.size()).append(I18n.t("ReplaceDialog.s514"));
                    for (EditTool.Change c : pv.changes) sb.append(c.rel).append("  ×").append(c.count).append('\n');
                    sb.append(I18n.t("ReplaceDialog.s515"));
                    for (String s : pv.samples) sb.append(s).append('\n');
                    preview.setText(sb.toString());
                    preview.setCaretPosition(0);
                    status.setText(pv.total == 0 ? I18n.t("ReplaceDialog.s516") : I18n.t("ReplaceDialog.s517") + pv.total + I18n.t("CodeView.s387"));
                } catch (Exception ex) {
                    status.setText(I18n.t("ReplaceDialog.s518") + ex.getMessage());
                }
            }
        }.execute();
    }

    private void startReplace() {
        if (!validateInput()) return;
        final Project p = main.getProject();
        if (p == null) return;
        final String f = find.getText(), r = repl.getText();
        final boolean re = regex.isSelected(), ic = ignoreCase.isSelected();
        final String only = scopeRel();
        if (JOptionPane.showConfirmDialog(this,
                I18n.t("ReplaceDialog.s519") + (only == null ? I18n.t("ReplaceDialog.s520") : I18n.t("ReplaceDialog.s499")) + I18n.t("ReplaceDialog.s521"),
                I18n.t("ReplaceDialog.s522"), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        status.setText(I18n.t("ReplaceDialog.s523"));
        main.progressIndeterminate(true);
        new SwingWorker<String, Void>() {
            protected String doInBackground() throws Exception {
                return EditTool.apply(p.decompiledDir, new java.io.File(p.workDir, "history"),
                        f, r, re, ic, only, new Project.Progress() {
                            public boolean on(String note, int done, int total) {
                                main.progressValue(done, total);
                                return true;
                            }
                        });
            }

            protected void done() {
                main.progressIndeterminate(false);
                try {
                    String id = get();
                    if (id == null) {
                        status.setText(I18n.t("ReplaceDialog.s524"));
                        return;
                    }
                    main.refreshAfterEdit(only);
                    status.setText(I18n.t("ReplaceDialog.s525") + id);
                    preview.setText(I18n.t("ReplaceDialog.s526") + id + I18n.t("ReplaceDialog.s527") + new java.io.File(p.workDir, "history/" + id)
                            + I18n.t("ReplaceDialog.s528"));
                    if (JOptionPane.showConfirmDialog(ReplaceDialog.this, I18n.t("ReplaceDialog.s529"), I18n.t("HistoryDialog.s472"),
                            JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION)
                        main.showHistoryDialog();
                } catch (Exception ex) {
                    status.setText(I18n.t("ReplaceDialog.s530") + ex.getMessage());
                    JOptionPane.showMessageDialog(ReplaceDialog.this, I18n.t("ReplaceDialog.s531") + ex.getMessage(), I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }
}

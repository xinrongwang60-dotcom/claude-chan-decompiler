package cn.wxr.decompiler.ui;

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
    private final JCheckBox regex = new JCheckBox("正则");
    private final JCheckBox ignoreCase = new JCheckBox("忽略大小写", true);
    private final JCheckBox fuzzy = new JCheckBox("模糊(仅搜索)");
    private final JRadioButton scopeAll = new JRadioButton("全部源码", true);
    private final JRadioButton scopeCur = new JRadioButton("当前文件", false);
    private final JTextArea preview = new JTextArea(16, 90);
    private final JLabel status = new JLabel("输入查找/替换内容后先预览");
    private final JButton doBtn = new JButton("执行替换");
    private String currentRel;

    public ReplaceDialog(MainFrame main) {
        super(main, "全局查找替换（自动备份）", true);
        this.main = main;
        currentRel = main.activeJavaRel();
        Project p = main.getProject();
        if (p == null) {
            JOptionPane.showMessageDialog(main, "请先打开文件", "提示", JOptionPane.WARNING_MESSAGE);
            dispose();
            return;
        }
        setLayout(new BorderLayout(6, 6));
        JPanel form = new JPanel(new BorderLayout(0, 4));
        JPanel r1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        r1.add(new JLabel("查找:"));
        r1.add(find);
        r1.add(new JLabel("替换为:"));
        r1.add(repl);
        JPanel r2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        r2.add(regex);
        r2.add(ignoreCase);
        r2.add(fuzzy);
        r2.add(new JLabel("范围:"));
        r2.add(scopeAll);
        r2.add(scopeCur);
        javax.swing.ButtonGroup bg = new javax.swing.ButtonGroup();
        bg.add(scopeAll);
        bg.add(scopeCur);
        if (currentRel == null) {
            scopeCur.setEnabled(false);
            scopeCur.setText("当前文件（未打开 Java 源码）");
        } else {
            scopeCur.setText("当前文件: " + currentRel);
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
        JButton pv = new JButton("预览差异");
        JButton close = new JButton("关闭");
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
            status.setText("请输入查找内容");
            return false;
        }
        if (fuzzy.isSelected()) {
            status.setText("模糊匹配只用于搜索，替换请关闭「模糊」");
            return false;
        }
        if (regex.isSelected()) {
            try {
                java.util.regex.Pattern.compile(find.getText());
            } catch (Exception ex) {
                status.setText("正则无效: " + ex.getMessage());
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
        status.setText("预览中…");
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
                    sb.append("命中 ").append(pv.total).append(" 处，涉及 ").append(pv.changes.size()).append(" 个文件\n\n");
                    for (EditTool.Change c : pv.changes) sb.append(c.rel).append("  ×").append(c.count).append('\n');
                    sb.append("\n--- 样例 ---\n");
                    for (String s : pv.samples) sb.append(s).append('\n');
                    preview.setText(sb.toString());
                    preview.setCaretPosition(0);
                    status.setText(pv.total == 0 ? "没有匹配" : "预览完成：共 " + pv.total + " 处");
                } catch (Exception ex) {
                    status.setText("预览失败: " + ex.getMessage());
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
                "将对" + (only == null ? "全部反编译源码" : "当前文件") + "执行替换。\n执行前会自动快照到工程历史目录，可随时还原。\n继续？",
                "确认替换", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        status.setText("替换中…");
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
                        status.setText("没有需要替换的内容");
                        return;
                    }
                    main.refreshAfterEdit(only);
                    status.setText("替换完成，历史记录: " + id);
                    preview.setText("替换完成。\n历史记录: " + id + "\n快照目录: " + new java.io.File(p.workDir, "history/" + id)
                            + "\n\n可到【搜索-改动历史】查看 diff 或一键还原。");
                    if (JOptionPane.showConfirmDialog(ReplaceDialog.this, "替换完成，查看改动历史？", "完成",
                            JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION)
                        main.showHistoryDialog();
                } catch (Exception ex) {
                    status.setText("替换失败: " + ex.getMessage());
                    JOptionPane.showMessageDialog(ReplaceDialog.this, "替换失败：\n" + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }
}

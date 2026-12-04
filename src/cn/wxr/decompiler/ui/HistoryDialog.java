/**
 * HistoryDialog —— 反编译工坊功能组件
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
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;

/** 改动历史：每次替换的快照条目 + diff + 一键还原 */
public class HistoryDialog extends JDialog {
    private final MainFrame main;
    private final Project project;
    private final File historyRoot;
    private final DefaultListModel<EditTool.Entry> model = new DefaultListModel<EditTool.Entry>();
    private final JList<EditTool.Entry> list = new JList<EditTool.Entry>(model);
    private final JTextArea diff = new JTextArea();
    private final JLabel status = new JLabel(" ");

    public HistoryDialog(MainFrame main) {
        super(main, I18n.t("HistoryDialog.s464"), true);
        this.main = main;
        this.project = main.getProject();
        this.historyRoot = project == null ? new File(System.getProperty("java.io.tmpdir"))
                : new File(project.workDir, "history");
        if (project == null) {
            dispose();
            return;
        }
        setLayout(new BorderLayout(6, 6));
        list.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        diff.setEditable(false);
        diff.setFont(new Font("Consolas", Font.PLAIN, 12));
        JSplitPane sp = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(list), new JScrollPane(diff));
        sp.setResizeWeight(0.32);
        sp.setDividerLocation(300);
        add(sp, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(2, 8, 8, 8));
        bottom.add(status, BorderLayout.CENTER);
        JPanel bs = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton restore = new JButton(I18n.t("HistoryDialog.s465"));
        JButton refresh = new JButton(I18n.t("MainFrame.s14"));
        JButton close = new JButton(I18n.t("ApkInfoDialog.s402"));
        bs.add(restore);
        bs.add(refresh);
        bs.add(close);
        bottom.add(bs, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);
        list.addListSelectionListener(new ListSelectionListener() {
            public void valueChanged(ListSelectionEvent e) {
                EditTool.Entry en = list.getSelectedValue();
                if (en == null) return;
                diff.setText(EditTool.diff(historyRoot, en.id));
                diff.setCaretPosition(0);
                status.setText(I18n.t("HistoryDialog.s466") + en.id + I18n.t("HistoryDialog.s467") + en.files + I18n.t("MainFrame.s167"));
            }
        });
        refresh.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                reload();
            }
        });
        restore.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                EditTool.Entry en = list.getSelectedValue();
                if (en == null) return;
                if (JOptionPane.showConfirmDialog(HistoryDialog.this,
                        I18n.t("HistoryDialog.s468"), I18n.t("HistoryDialog.s469"),
                        JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
                try {
                    int n = EditTool.restore(historyRoot, project.decompiledDir, en.id);
                    main.refreshAfterEdit(null);
                    status.setText(I18n.t("HistoryDialog.s470") + n + I18n.t("HistoryDialog.s471"));
                    JOptionPane.showMessageDialog(HistoryDialog.this, I18n.t("HistoryDialog.s470") + n + I18n.t("HistoryDialog.s471"), I18n.t("HistoryDialog.s472"),
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(HistoryDialog.this, I18n.t("MainFrame.s34") + ex.getMessage(), I18n.t("MainFrame.s35"),
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        });
        close.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        reload();
        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
        setSize(1000, 620);
        setLocationRelativeTo(main);
    }

    private void reload() {
        model.clear();
        java.util.List<EditTool.Entry> es = EditTool.history(historyRoot);
        for (EditTool.Entry en : es) model.addElement(en);
        status.setText(es.isEmpty() ? I18n.t("HistoryDialog.s473") : I18n.t("CodeView.s386") + es.size() + I18n.t("HistoryDialog.s474"));
    }
}

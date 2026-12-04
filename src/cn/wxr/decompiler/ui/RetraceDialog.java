/**
 * RetraceDialog —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

import cn.wxr.decompiler.core.MappingFile;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;

/** 混淆堆栈还原对话框：粘贴堆栈 → 还原类/方法/原始行号 */
public class RetraceDialog extends JDialog {
    private final MainFrame main;
    private final JTextArea input = new JTextArea();
    private final JTextArea output = new JTextArea();
    private final JLabel status = new JLabel(" ");

    public RetraceDialog(MainFrame main) {
        super(main, I18n.t("RetraceDialog.s532"), false);
        this.main = main;
        setLayout(new BorderLayout(8, 8));

        input.setFont(new Font("Monospaced", Font.PLAIN, 13));
        input.setLineWrap(false);
        output.setFont(new Font("Monospaced", Font.PLAIN, 13));
        output.setLineWrap(false);
        output.setEditable(false);

        JPanel top = new JPanel(new BorderLayout(0, 4));
        top.add(new JLabel(I18n.t("RetraceDialog.s533")), BorderLayout.NORTH);
        top.add(new JScrollPane(input), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.add(new JLabel(I18n.t("RetraceDialog.s534")), BorderLayout.NORTH);
        bottom.add(new JScrollPane(output), BorderLayout.CENTER);
        bottom.add(status, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, bottom);
        split.setResizeWeight(0.45);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton bMap = new JButton(I18n.t("RetraceDialog.s535"));
        bMap.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                updateStatus(main.chooseMapping(false));
            }
        });
        JButton bRun = new JButton(I18n.t("RetraceDialog.s536"));
        bRun.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                runRetrace();
            }
        });
        JButton bCopy = new JButton(I18n.t("RetraceDialog.s537"));
        bCopy.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                String s = output.getText();
                if (s == null || s.isEmpty()) return;
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(s), null);
                status.setText(I18n.t("RetraceDialog.s538"));
            }
        });
        JButton bClose = new JButton(I18n.t("ApkInfoDialog.s402"));
        bClose.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        buttons.add(bMap);
        buttons.add(bRun);
        buttons.add(bCopy);
        buttons.add(bClose);
        add(buttons, BorderLayout.SOUTH);

        updateStatus(main.getMapping());
        setSize(1040, 680);
        setMinimumSize(new Dimension(720, 480));
        setLocationRelativeTo(main);
        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
    }

    private void runRetrace() {
        MappingFile mf = main.getMapping();
        if (mf == null) mf = main.chooseMapping(false);
        if (mf == null) {
            status.setText(I18n.t("RetraceDialog.s539"));
            return;
        }
        String src = input.getText();
        if (src == null || src.trim().isEmpty()) {
            status.setText(I18n.t("RetraceDialog.s540"));
            return;
        }
        output.setText(mf.retrace(src));
        output.setCaretPosition(0);
        updateStatus(mf);
        status.setText(status.getText() + I18n.t("RetraceDialog.s541"));
    }

    private void updateStatus(MappingFile mf) {
        if (mf == null) {
            status.setText(I18n.t("RetraceDialog.s542"));
        } else {
            status.setText(I18n.t("RetraceDialog.s543") + mf.file.getName() + I18n.t("MainFrame.s327") + mf.classCount
                    + I18n.t("MainFrame.s328") + mf.methodCount + I18n.t("MainFrame.s329") + mf.fieldCount + "）");
        }
    }
}

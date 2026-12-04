/**
 * ProgressDialog —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;

/** 模态进度框：进度条 + 说明 + 取消 */
public class ProgressDialog extends JDialog {
    private final JLabel note = new JLabel(I18n.t("ProgressDialog.s494"));
    private final JProgressBar bar = new JProgressBar();
    private Runnable cancelAction;

    public ProgressDialog(JFrame owner, String title) {
        this(owner, title, true);
    }

    /** modal=false 为非模态：立即返回、不阻塞事件流，适合打开文件这类后台任务 */
    public ProgressDialog(JFrame owner, String title, boolean modal) {
        super(owner, title, modal ? Dialog.ModalityType.APPLICATION_MODAL : Dialog.ModalityType.MODELESS);
        setLayout(new BorderLayout(8, 8));
        JPanel c = new JPanel(new BorderLayout(0, 6));
        bar.setIndeterminate(true);
        bar.setPreferredSize(new Dimension(440, 16));
        c.add(note, BorderLayout.NORTH);
        c.add(bar, BorderLayout.CENTER);
        c.setBorder(javax.swing.BorderFactory.createEmptyBorder(10, 12, 10, 12));
        add(c, BorderLayout.CENTER);
        JButton cancel = new JButton(I18n.t("MainFrame.s25"));
        cancel.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                if (cancelAction != null) cancelAction.run();
                close();
            }
        });
        JPanel bp = new JPanel(new FlowLayout(FlowLayout.CENTER));
        bp.add(cancel);
        add(bp, BorderLayout.SOUTH);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        ModernUI.applyTo(getContentPane());
        pack();
        setLocationRelativeTo(owner);
    }

    public void setNote(String s) {
        if (s != null) note.setText(s);
    }

    public void setProgress(int done, int total) {
        bar.setIndeterminate(false);
        bar.setMaximum(Math.max(total, 1));
        bar.setValue(Math.min(done, Math.max(total, 1)));
    }

    public void setCancelAction(Runnable r) {
        cancelAction = r;
    }

    public void close() {
        setVisible(false);
        dispose();
    }
}

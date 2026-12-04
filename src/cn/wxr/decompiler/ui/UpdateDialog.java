/**
 * UpdateDialog —— 新版本提示对话框（低风险版：只展示 + 打开网页，不碰本地文件）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.core.UpdateChecker;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.net.URI;

/**
 * 发现新版本时的提示框：显示当前版本 → 最新版本、更新说明，
 * 提供「去下载」「跳过此版」「稍后」三个按钮。全程不修改本地文件。
 */
public final class UpdateDialog extends JDialog {
    private final Frame ownerFrame;

    /** 显示更新提示；owner 为主窗口 */
    public UpdateDialog(Frame owner, UpdateChecker.UpdateInfo info) {
        super(owner, I18n.t("UpdateDialog.s1"), true);
        this.ownerFrame = owner;
        setSize(560, 420);
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(javax.swing.BorderFactory.createEmptyBorder(16, 18, 12, 18));

        JLabel title = new JLabel(I18n.tf("UpdateDialog.s2",
                Config.VERSION, info.version));
        title.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 16));
        root.add(title, BorderLayout.NORTH);

        JTextArea notes = new JTextArea(UpdateChecker.clipNotes(info.notes, 3000));
        notes.setEditable(false);
        notes.setLineWrap(true);
        notes.setWrapStyleWord(true);
        notes.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 13));
        JScrollPane sp = new JScrollPane(notes);
        sp.setBorder(javax.swing.BorderFactory.createTitledBorder(I18n.t("UpdateDialog.s3")));
        root.add(sp, BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout(8, 8));
        JLabel tip = new JLabel(I18n.t("UpdateDialog.s4"));
        south.add(tip, BorderLayout.WEST);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        JButton later = new JButton(I18n.t("UpdateDialog.s5"));
        JButton skip = new JButton(I18n.t("UpdateDialog.s6"));
        JButton download = new JButton(I18n.t("UpdateDialog.s7"));
        download.putClientProperty("modern.accent", Boolean.TRUE);
        later.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { dispose(); }
        });
        skip.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                UpdateChecker.markSkipped(info.version);
                dispose();
            }
        });
        download.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                openReleasePage(info.url);
                dispose();
            }
        });
        btns.add(later);
        btns.add(skip);
        btns.add(download);
        south.add(btns, BorderLayout.EAST);
        root.add(south, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(download);

        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
    }

    /** 打开 Release 下载页；失败则复制链接到剪贴板并提示 */
    private void openReleasePage(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
                return;
            }
            throw new UnsupportedOperationException("browse unsupported");
        } catch (Exception ex) {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(url), null);
                javax.swing.JOptionPane.showMessageDialog(ownerFrame,
                        I18n.t("UpdateDialog.s8"), I18n.t("UpdateDialog.s1"),
                        javax.swing.JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception ignored) {
            }
        }
    }
}

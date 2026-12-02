package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.ApkInfo;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;

/** APK 概览：manifest 权限/组件、解码 XML、签名证书、资源表摘要 */
public class ApkInfoDialog extends JDialog {
    private final JTabbedPane tabs = new JTabbedPane();
    private final JTextArea overview = area();
    private final JTextArea manifest = area();
    private final JTextArea signature = area();
    private final JTextArea arsc = area();

    public ApkInfoDialog(MainFrame main, File apk) {
        super(main, "APK 信息 — " + apk.getName(), true);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        ApkInfo info = ApkInfo.parse(apk);
        setCursor(Cursor.getDefaultCursor());

        overview.setText(info.summary());
        manifest.setText(info.manifestXml.isEmpty() ? info.error : info.manifestXml);
        signature.setText(info.signatureText());
        arsc.setText(info.arscSummary);
        tabs.addTab("概览", new JScrollPane(overview));
        tabs.addTab("Manifest XML", new JScrollPane(manifest));
        tabs.addTab("签名", new JScrollPane(signature));
        tabs.addTab("资源表", new JScrollPane(arsc));

        setLayout(new BorderLayout(8, 8));
        add(tabs, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton bCopy = new JButton("复制当前页");
        bCopy.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                int i = tabs.getSelectedIndex();
                JTextArea a = i == 0 ? overview : i == 1 ? manifest : i == 2 ? signature : arsc;
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(a.getText()), null);
            }
        });
        JButton bClose = new JButton("关闭");
        bClose.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        buttons.add(bCopy);
        buttons.add(bClose);
        add(buttons, BorderLayout.SOUTH);

        setSize(1000, 720);
        setMinimumSize(new Dimension(760, 520));
        setLocationRelativeTo(main);
        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
    }

    private static JTextArea area() {
        JTextArea a = new JTextArea();
        a.setEditable(false);
        a.setLineWrap(false);
        a.setFont(new Font("Monospaced", Font.PLAIN, 13));
        return a;
    }
}

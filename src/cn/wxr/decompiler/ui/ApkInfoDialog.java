/**
 * ApkInfoDialog —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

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

    /** APK 概览头部加固识别摘要（v2.9.2） */
    private static String hardeningSummary(File apk) {
        if (apk == null || !apk.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".apk"))
            return "";
        cn.wxr.decompiler.core.HardeningDetect.Report hd = cn.wxr.decompiler.core.HardeningDetect.detectZip(apk);
        if (hd.vendor.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(I18n.t("ApkInfoDialog.s391"));
        sb.append(I18n.t("ApkInfoDialog.s392")).append(hd.name).append('\n');
        for (int i = 0; i < hd.indicators.size() && i < 8; i++)
            sb.append(I18n.t("ApkInfoDialog.s393")).append(hd.indicators.get(i)).append('\n');
        if (hd.indicators.size() > 8)
            sb.append(I18n.t("ApkInfoDialog.s394")).append(hd.indicators.size()).append(I18n.t("ApkInfoDialog.s395"));
        sb.append(I18n.t("ApkInfoDialog.s396")).append(hd.advice).append("\n\n");
        return sb.toString();
    }

    public ApkInfoDialog(MainFrame main, File apk) {
        super(main, I18n.t("ApkInfoDialog.s397") + apk.getName(), true);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        ApkInfo info = ApkInfo.parse(apk);
        setCursor(Cursor.getDefaultCursor());

        overview.setText(hardeningSummary(apk) + info.summary());
        manifest.setText(info.manifestXml.isEmpty() ? info.error : info.manifestXml);
        signature.setText(info.signatureText());
        arsc.setText(info.arscSummary);
        tabs.addTab(I18n.t("ApkInfoDialog.s398"), new JScrollPane(overview));
        tabs.addTab("Manifest XML", new JScrollPane(manifest));
        tabs.addTab(I18n.t("ApkInfoDialog.s399"), new JScrollPane(signature));
        tabs.addTab(I18n.t("ApkInfoDialog.s400"), new JScrollPane(arsc));

        setLayout(new BorderLayout(8, 8));
        add(tabs, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton bCopy = new JButton(I18n.t("ApkInfoDialog.s401"));
        bCopy.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                int i = tabs.getSelectedIndex();
                JTextArea a = i == 0 ? overview : i == 1 ? manifest : i == 2 ? signature : arsc;
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(a.getText()), null);
            }
        });
        JButton bClose = new JButton(I18n.t("ApkInfoDialog.s402"));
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

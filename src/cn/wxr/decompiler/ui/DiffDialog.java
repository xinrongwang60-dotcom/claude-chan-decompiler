package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.VersionDiff;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

/** 双版本对比：jar/apk/class/目录 新增删除类、方法字段签名、字符串差异 */
public class DiffDialog extends JDialog {
    private final JTextField tfA = new JTextField(46);
    private final JTextField tfB = new JTextField(46);
    private final JTextArea report = new JTextArea();
    private final JLabel summary = new JLabel("选择两个版本后开始对比");
    private final JButton startBtn = new JButton("开始对比");
    private SwingWorker<VersionDiff.Result, Void> worker;

    public DiffDialog(MainFrame owner) {
        super(owner, "版本对比", true);
        setLayout(new BorderLayout(8, 8));
        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setBorder(BorderFactory.createEmptyBorder(10, 12, 0, 12));
        top.add(row("版本 A:", tfA), BorderLayout.NORTH);
        top.add(row("版本 B:", tfB), BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        report.setEditable(false);
        report.setFont(new Font("Monospaced", Font.PLAIN, 13));
        report.setLineWrap(false);
        report.setCaretPosition(0);
        JScrollPane sp = new JScrollPane(report);
        sp.setPreferredSize(new Dimension(880, 520));
        add(sp, BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout(8, 4));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton save = new JButton("保存报告…");
        JButton close = new JButton("关闭");
        buttons.add(summary);
        buttons.add(startBtn);
        buttons.add(save);
        buttons.add(close);
        south.add(buttons, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);
        startBtn.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                start();
            }
        });
        save.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                saveReport();
            }
        });
        close.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                if (worker != null) worker.cancel(true);
                dispose();
            }
        });
        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
        pack();
        setLocationRelativeTo(owner);
    }

    public void setFiles(File a, File b) {
        if (a != null) tfA.setText(a.getAbsolutePath());
        if (b != null) tfB.setText(b.getAbsolutePath());
    }

    /** 测试用：文件已预填时自动开始对比 */
    public void autoStart() {
        javax.swing.Timer t = new javax.swing.Timer(400, new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                ((javax.swing.Timer) e.getSource()).stop();
                start();
            }
        });
        t.setRepeats(false);
        t.start();
    }

    private JPanel row(String label, final JTextField tf) {
        JPanel p = new JPanel(new BorderLayout(6, 0));
        JLabel l = new JLabel(label);
        l.setPreferredSize(new Dimension(60, l.getPreferredSize().height));
        p.add(l, BorderLayout.WEST);
        p.add(tf, BorderLayout.CENTER);
        JButton browse = new JButton("浏览…");
        browse.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                JFileChooser fc = new JFileChooser();
                fc.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
                fc.setDialogTitle("选择 jar / apk / class / 目录");
                File cur = new File(tf.getText().trim());
                if (cur.getParentFile() != null && cur.getParentFile().isDirectory())
                    fc.setCurrentDirectory(cur.getParentFile());
                if (fc.showOpenDialog(DiffDialog.this) == JFileChooser.APPROVE_OPTION)
                    tf.setText(fc.getSelectedFile().getAbsolutePath());
            }
        });
        p.add(browse, BorderLayout.EAST);
        return p;
    }

    private void start() {
        if (tfA.getText().trim().isEmpty() || tfB.getText().trim().isEmpty()) {
            JOptionPane.showMessageDialog(this, "请填写两个版本的文件/目录", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        File a = new File(tfA.getText().trim());
        File b = new File(tfB.getText().trim());
        if (!a.exists() || !b.exists()) {
            JOptionPane.showMessageDialog(this, "请选择两个存在的文件/目录", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (worker != null && !worker.isDone()) return;
        startBtn.setEnabled(false);
        summary.setText("正在扫描 class…");
        report.setText("");
        worker = new SwingWorker<VersionDiff.Result, Void>() {
            private String err;

            protected VersionDiff.Result doInBackground() {
                try {
                    return VersionDiff.compare(a, b);
                } catch (Exception e) {
                    err = e.getMessage();
                    return null;
                }
            }

            protected void done() {
                startBtn.setEnabled(true);
                try {
                    VersionDiff.Result r = get();
                    if (r == null) throw new Exception(err);
                    report.setText(r.report());
                    report.setCaretPosition(0);
                    summary.setText(r.summary());
                } catch (java.util.concurrent.CancellationException ce) {
                    summary.setText("已取消");
                } catch (Exception ex) {
                    summary.setText("对比失败");
                    JOptionPane.showMessageDialog(DiffDialog.this, "对比失败：\n" + ex.getMessage(),
                            "版本对比", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    private void saveReport() {
        String txt = report.getText();
        if (txt.trim().isEmpty()) {
            JOptionPane.showMessageDialog(this, "还没有可保存的报告", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("version-diff-report.txt"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        try {
            Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
            try {
                w.write(txt);
            } finally {
                w.close();
            }
            summary.setText("报告已保存: " + f.getAbsolutePath());
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "保存失败: " + e.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
        }
    }
}

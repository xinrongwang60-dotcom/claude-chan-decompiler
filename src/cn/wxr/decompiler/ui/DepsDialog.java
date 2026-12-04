/**
 * DepsDialog —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

import cn.wxr.decompiler.core.DependencyAnalyzer;
import cn.wxr.decompiler.core.Descriptors;
import cn.wxr.decompiler.core.Project;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 依赖/调用图：包依赖、类依赖、入口方法调用链（基于字节码，不依赖反编译） */
public class DepsDialog extends JDialog {
    private final Project project;
    private DependencyAnalyzer analyzer;
    private final JLabel status = new JLabel(I18n.t("DepsDialog.s403"));
    private final JProgressBar bar = new JProgressBar();
    private final JTextArea overview = area();
    private final DefaultListModel<String> pkgModel = new DefaultListModel<String>();
    private final JList<String> pkgList = new JList<String>(pkgModel);
    private final JTextArea pkgDetail = area();
    private final DefaultListModel<String> classModel = new DefaultListModel<String>();
    private final JList<String> classList = new JList<String>(classModel);
    private final JTextArea classDetail = area();
    private final JTextField classFilter = new JTextField();
    private final JComboBox<String> entryCombo = new JComboBox<String>();
    private final JSpinner depthSpinner = new JSpinner(new SpinnerNumberModel(4, 1, 20, 1));
    private final JTextArea callText = area();
    private final List<String> pkgKeys = new ArrayList<String>();
    private final List<String> classKeys = new ArrayList<String>();
    private final List<String> entryKeys = new ArrayList<String>();

    public DepsDialog(MainFrame owner, Project project) {
        super(owner, I18n.t("DepsDialog.s404"), true);
        this.project = project;
        setLayout(new BorderLayout(6, 6));
        JPanel north = new JPanel(new BorderLayout(6, 0));
        north.setBorder(BorderFactory.createEmptyBorder(8, 10, 0, 10));
        bar.setIndeterminate(true);
        bar.setPreferredSize(new Dimension(180, 14));
        north.add(status, BorderLayout.CENTER);
        north.add(bar, BorderLayout.EAST);
        add(north, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab(I18n.t("ApkInfoDialog.s398"), new JScrollPane(overview));
        tabs.addTab(I18n.t("DepsDialog.s405"), buildPackageTab());
        tabs.addTab(I18n.t("DepsDialog.s406"), buildClassTab());
        tabs.addTab(I18n.t("DepsDialog.s407"), buildCallTab());
        add(tabs, BorderLayout.CENTER);

        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        JButton dot = new JButton(I18n.t("DepsDialog.s408"));
        JButton close = new JButton(I18n.t("ApkInfoDialog.s402"));
        dot.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                exportFiles();
            }
        });
        close.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        south.add(dot);
        south.add(close);
        add(south, BorderLayout.SOUTH);
        for (JTextArea a : new JTextArea[]{overview, pkgDetail, classDetail, callText}) {
            a.setFont(new Font("Monospaced", Font.PLAIN, 13));
            a.setLineWrap(false);
            a.setEditable(false);
        }
        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
        setSize(1000, 680);
        setLocationRelativeTo(owner);
        scan();
    }

    private static JTextArea area() {
        JTextArea a = new JTextArea();
        a.setEditable(false);
        a.setLineWrap(false);
        return a;
    }

    private JPanel buildPackageTab() {
        pkgList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        pkgList.addListSelectionListener(new ListSelectionListener() {
            public void valueChanged(ListSelectionEvent e) {
                int i = pkgList.getSelectedIndex();
                if (i >= 0 && i < pkgKeys.size())
                    pkgDetail.setText(analyzer.packageDepsText(pkgKeys.get(i)));
            }
        });
        JSplitPane sp = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                new JScrollPane(pkgList), new JScrollPane(pkgDetail));
        sp.setDividerLocation(300);
        JPanel p = new JPanel(new BorderLayout());
        p.add(sp, BorderLayout.CENTER);
        return p;
    }

    private JPanel buildClassTab() {
        classList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        classList.addListSelectionListener(new ListSelectionListener() {
            public void valueChanged(ListSelectionEvent e) {
                int i = classList.getSelectedIndex();
                if (i >= 0 && i < classKeys.size())
                    classDetail.setText(analyzer.classDepText(classKeys.get(i)));
            }
        });
        classFilter.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                fillClasses();
            }

            public void removeUpdate(DocumentEvent e) {
                fillClasses();
            }

            public void changedUpdate(DocumentEvent e) {
            }
        });
        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.add(new JLabel(I18n.t("DepsDialog.s409")), BorderLayout.WEST);
        top.add(classFilter, BorderLayout.CENTER);
        JSplitPane sp = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                new JScrollPane(classList), new JScrollPane(classDetail));
        sp.setDividerLocation(300);
        JPanel p = new JPanel(new BorderLayout(4, 4));
        p.add(top, BorderLayout.NORTH);
        p.add(sp, BorderLayout.CENTER);
        return p;
    }

    private JPanel buildCallTab() {
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel(I18n.t("DepsDialog.s410")));
        entryCombo.setPreferredSize(new Dimension(520, 26));
        top.add(entryCombo);
        top.add(new JLabel(I18n.t("DepsDialog.s411")));
        top.add(depthSpinner);
        JButton build = new JButton(I18n.t("DepsDialog.s412"));
        build.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                buildCallTree();
            }
        });
        top.add(build);
        JPanel p = new JPanel(new BorderLayout(4, 4));
        p.add(top, BorderLayout.NORTH);
        p.add(new JScrollPane(callText), BorderLayout.CENTER);
        return p;
    }

    private void scan() {
        new SwingWorker<DependencyAnalyzer, Void>() {
            private String err;

            protected DependencyAnalyzer doInBackground() {
                try {
                    return DependencyAnalyzer.scanProject(project);
                } catch (Exception e) {
                    err = e.getMessage();
                    return null;
                }
            }

            protected void done() {
                bar.setIndeterminate(false);
                bar.setValue(100);
                try {
                    analyzer = get();
                    if (analyzer == null) throw new Exception(err);
                    status.setText(I18n.t("MainFrame.s178") + analyzer.classes.size() + I18n.t("DepsDialog.s413") + analyzer.packages().size()
                            + I18n.t("DepsDialog.s414") + analyzer.packageEdges().size());
                    overview.setText(analyzer.report());
                    overview.setCaretPosition(0);
                    fillPackages();
                    fillClasses();
                    fillEntries();
                } catch (Exception e) {
                    status.setText(I18n.t("DepsDialog.s415") + e.getMessage());
                    JOptionPane.showMessageDialog(DepsDialog.this, I18n.t("DepsDialog.s416") + e.getMessage(),
                            I18n.t("DepsDialog.s417"), JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void fillPackages() {
        pkgModel.clear();
        pkgKeys.clear();
        for (String p : analyzer.packages()) {
            pkgKeys.add(p);
            pkgModel.addElement(p.isEmpty() ? I18n.t("DepsDialog.s418") : Descriptors.javaName(p));
        }
        if (!pkgModel.isEmpty()) pkgList.setSelectedIndex(0);
    }

    private void fillClasses() {
        if (analyzer == null) return;
        String f = classFilter.getText().trim().toLowerCase();
        classModel.clear();
        classKeys.clear();
        List<String> all = new ArrayList<String>(analyzer.classes.keySet());
        for (String c : all) {
            String d = Descriptors.javaName(c);
            if (!f.isEmpty() && !d.toLowerCase().contains(f)) continue;
            classKeys.add(c);
            classModel.addElement(d);
            if (classModel.size() >= 5000) break;
        }
        if (!classModel.isEmpty()) classList.setSelectedIndex(0);
        else classDetail.setText(I18n.t("DepsDialog.s419"));
    }

    private void fillEntries() {
        entryCombo.removeAllItems();
        entryKeys.clear();
        for (String key : analyzer.entryPoints()) {
            entryKeys.add(key);
            entryCombo.addItem(DependencyAnalyzer.displayMethodKey(key));
        }
        if (entryKeys.isEmpty()) {
            entryCombo.addItem(I18n.t("DepsDialog.s420"));
        }
    }

    private void buildCallTree() {
        int i = entryCombo.getSelectedIndex();
        if (analyzer == null || i < 0 || i >= entryKeys.size()) {
            callText.setText(I18n.t("DepsDialog.s421"));
            return;
        }
        int depth = ((Number) depthSpinner.getValue()).intValue();
        callText.setText(analyzer.callTree(entryKeys.get(i), depth));
        callText.setCaretPosition(0);
    }

    private void exportFiles() {
        if (analyzer == null) {
            JOptionPane.showMessageDialog(this, I18n.t("DepsDialog.s422"), I18n.t("MainFrame.s160"), JOptionPane.WARNING_MESSAGE);
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(I18n.t("DepsDialog.s423"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File dir = fc.getSelectedFile();
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) throw new Exception(I18n.t("DepsDialog.s424"));
            write(new File(dir, "packages.dot"), analyzer.dotPackage());
            write(new File(dir, "classes.dot"), analyzer.dotClass());
            write(new File(dir, "deps-report.txt"), analyzer.report());
            status.setText(I18n.t("MainFrame.s245") + dir.getAbsolutePath());
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, I18n.t("MainFrame.s246") + e.getMessage(), I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
        }
    }

    private static void write(File f, String text) throws Exception {
        Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
        try {
            w.write(text);
        } finally {
            w.close();
        }
    }
}

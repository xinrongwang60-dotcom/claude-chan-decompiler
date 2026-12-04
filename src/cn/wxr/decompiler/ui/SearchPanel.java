/**
 * SearchPanel —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.I18n;

import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.core.SearchHit;
import cn.wxr.decompiler.core.UserData;
import cn.wxr.decompiler.engine.EngineLog;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** 左侧「搜索」模块：跨全部反编译源码查关键字（支持正则/类型过滤），单击结果跳转 */
public class SearchPanel extends JPanel {
    private final MainFrame main;
    private final JTextField kw = new JTextField(10);
    private final JCheckBox ignoreCase = new JCheckBox(I18n.t("ReplaceDialog.s496"), true);
    private final JCheckBox regexBox = new JCheckBox(I18n.t("ReplaceDialog.s495"), false);
    private final JCheckBox fuzzyBox = new JCheckBox(I18n.t("SearchPanel.s544"), false);
    private final JCheckBox fuzzyNameBox = new JCheckBox(I18n.t("SearchPanel.s545"), false);
    private static final String[] TYPES = {I18n.t("MainFrame.s305"), I18n.t("SearchPanel.s546"), I18n.t("SearchPanel.s547"), I18n.t("SearchPanel.s548"), I18n.t("SearchPanel.s549"), I18n.t("SearchPanel.s550")};
    private final JComboBox<String> typeCombo = new JComboBox<String>(TYPES);
    private final JButton startBtn = new JButton(I18n.t("MainFrame.s9"));
    private final JButton stopBtn = new JButton(I18n.t("SearchPanel.s551"));
    private final JButton histBtn = new JButton(I18n.t("MainFrame.s11"));
    private final JButton saveBtn = new JButton(I18n.t("SearchPanel.s552"));
    private final JLabel note = new JLabel(I18n.t("SearchPanel.s553"));
    private final DefaultListModel<SearchHit> model = new DefaultListModel<SearchHit>();
    private final JList<SearchHit> results = new JList<SearchHit>(model);
    private SwingWorker<Void, String> worker;

    public SearchPanel(MainFrame main) {
        super(new BorderLayout(4, 4));
        this.main = main;
        JPanel top = new JPanel(new BorderLayout());
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row1.add(new JLabel(I18n.t("SearchPanel.s554")));
        kw.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                start();
            }
        });
        row1.add(kw);
        row1.add(startBtn);
        row1.add(stopBtn);
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row2.add(ignoreCase);
        row2.add(regexBox);
        row2.add(new JLabel(I18n.t("ReplaceDialog.s504")));
        typeCombo.setPreferredSize(new java.awt.Dimension(92, 24));
        row2.add(typeCombo);
        JPanel row3 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row3.add(fuzzyBox);
        row3.add(fuzzyNameBox);
        row3.add(histBtn);
        top.add(row1, BorderLayout.NORTH);
        top.add(row2, BorderLayout.CENTER);
        top.add(row3, BorderLayout.SOUTH);
        startBtn.setMargin(new java.awt.Insets(2, 8, 2, 8));
        stopBtn.setMargin(new java.awt.Insets(2, 8, 2, 8));
        histBtn.setMargin(new java.awt.Insets(2, 8, 2, 8));
        saveBtn.setMargin(new java.awt.Insets(2, 8, 2, 8));
        startBtn.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                start();
            }
        });
        stopBtn.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                cancel();
            }
        });
        histBtn.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                showHistory();
            }
        });
        saveBtn.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                saveResults();
            }
        });
        add(top, BorderLayout.NORTH);
        results.setCellRenderer(new HitRenderer());
        results.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                int clicks = e.getClickCount();
                int i = results.locationToIndex(e.getPoint());
                if (i >= 0 && results.getCellBounds(i, i).contains(e.getPoint()) && clicks >= 1) {
                    SearchHit h = model.get(i);
                    main.showJavaRel(h.javaRel, h.line);
                }
            }
        });
        add(new javax.swing.JScrollPane(results), BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout(4, 0));
        south.add(note, BorderLayout.CENTER);
        south.add(saveBtn, BorderLayout.EAST);
        add(south, BorderLayout.SOUTH);
        ModernUI.applyTo(this);
    }

    void focusInput() {
        kw.requestFocusInWindow();
        kw.selectAll();
    }

    private void cancel() {
        if (worker != null) worker.cancel(true);
        if (main.getEngine() != null) main.getEngine().destroy();
        note.setText(I18n.t("SearchPanel.s555"));
        main.progressIndeterminate(false);
    }

    private void start() {
        final String needle = kw.getText().trim();
        if (needle.isEmpty()) {
            note.setText(I18n.t("CodeView.s388"));
            return;
        }
        runSearch(needle, ignoreCase.isSelected(), regexBox.isSelected(), typeCombo.getSelectedIndex(),
                fuzzyBox.isSelected(), fuzzyNameBox.isSelected(), -1, null);
    }

    /** 查找引用入口：kind 0 自动 1 类名；结果带「声明/引用」标签 */
    void searchReferences(final String word, final int kind) {
        if (word == null || word.trim().isEmpty()) return;
        kw.setText(word);
        runSearch(word.trim(), false, false, 0, false, false, kind, word.trim());
    }

    private void runSearch(final String needle, final boolean ic, final boolean regex, final int type,
                           final boolean fuzzy, final boolean fuzzyName,
                           final int refKind, final String refWord) {
        if (worker != null && !worker.isDone()) {
            note.setText(I18n.t("SearchPanel.s556"));
            return;
        }
        final Project p = main.getProject();
        if (p == null) {
            note.setText(I18n.t("MainFrame.s230"));
            return;
        }
        model.clear();
        startBtn.setEnabled(false);
        main.progressIndeterminate(true);
        note.setText(refKind >= 0 ? I18n.t("SearchPanel.s557") : I18n.t("SearchPanel.s558"));
        worker = new SwingWorker<Void, String>() {
            private List<SearchHit> hits;
            private String fail;

            protected Void doInBackground() {
                try {
                    EngineLog log = new EngineLog() {
                        public void info(String m) {
                            if (m != null && !m.isEmpty()) publish(m.length() > 120 ? m.substring(0, 120) : m);
                        }
                    };
                    Project.Progress prog = new Project.Progress() {
                        public boolean on(String s, int done, int total) {
                            publish("PROG " + done + " " + total);
                            return !isCancelled();
                        }
                    };
                    hits = refKind >= 0
                            ? p.findReferences(refWord, refKind, log, prog)
                            : p.search(needle, ic, regex, type, fuzzy, fuzzyName, log, prog);
                } catch (Exception e) {
                    fail = String.valueOf(e.getMessage());
                }
                return null;
            }

            protected void process(List<String> chunks) {
                String last = chunks.get(chunks.size() - 1);
                if (last.startsWith("PROG ")) {
                    String[] a = last.split(" ");
                    try {
                        int done = Integer.parseInt(a[1]);
                        int total = Integer.parseInt(a[2]);
                        main.progressValue(done, total);
                        note.setText(I18n.t("SearchPanel.s559") + done + " / " + total);
                    } catch (Exception ignored) {
                    }
                } else {
                    note.setText(last);
                }
            }

            protected void done() {
                startBtn.setEnabled(true);
                main.progressIndeterminate(false);
                if (isCancelled()) {
                    note.setText(I18n.t("SearchPanel.s560") + model.size() + I18n.t("SearchPanel.s561"));
                    return;
                }
                if (fail != null) {
                    note.setText(I18n.t("MainFrame.s193") + fail);
                    return;
                }
                for (SearchHit h : hits) model.addElement(h);
                if (refKind >= 0) {
                    note.setText("「" + refWord + I18n.t("SearchPanel.s562") + hits.size() + I18n.t("CodeView.s387")
                            + (hits.size() >= 3000 ? I18n.t("SearchPanel.s563") : ""));
                } else {
                    note.setText(I18n.t("CodeView.s386") + hits.size() + I18n.t("CodeView.s387") + (hits.size() >= 2000 ? I18n.t("SearchPanel.s563") : ""));
                    UserData.addSearch(needle, flagsOf(ic, regex, type, fuzzy, fuzzyName));
                }
            }
        };
        worker.execute();
    }

    private static String flagsOf(boolean ic, boolean regex, int type,
                                  boolean fuzzy, boolean fuzzyName) {
        StringBuilder b = new StringBuilder();
        if (ic) b.append(I18n.t("SearchPanel.s564"));
        if (regex) b.append(I18n.t("SearchPanel.s565"));
        if (type > 0 && type < TYPES.length) b.append(TYPES[type]).append(' ');
        if (fuzzy) b.append(I18n.t("SearchPanel.s566"));
        if (fuzzyName) b.append(I18n.t("SearchPanel.s545"));
        return b.toString().trim();
    }

    private void showHistory() {
        List<UserData.SearchRec> list = UserData.searches();
        JPopupMenu pop = new JPopupMenu();
        if (list.isEmpty()) {
            JMenuItem empty = new JMenuItem(I18n.t("SearchPanel.s567"));
            empty.setEnabled(false);
            pop.add(empty);
        } else {
            for (int i = 0; i < list.size() && i < 20; i++) {
                final UserData.SearchRec rec = list.get(i);
                JMenuItem mi = new JMenuItem(rec.display());
                mi.addActionListener(new java.awt.event.ActionListener() {
                    public void actionPerformed(java.awt.event.ActionEvent e) {
                        kw.setText(rec.query);
                        start();
                    }
                });
                pop.add(mi);
            }
        }
        ModernMenuUI.applyPopup(pop);
        pop.show(histBtn, 0, histBtn.getHeight());
    }

    private void saveResults() {
        if (model.isEmpty()) {
            note.setText(I18n.t("SearchPanel.s568"));
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("search-results.txt"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        try {
            Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
            try {
                for (int i = 0; i < model.size(); i++) {
                    SearchHit h = model.get(i);
                    w.write(h.javaRel + ":" + h.line
                            + (h.tag == null ? "" : " [" + h.tag + "]")
                            + "\t" + h.text + "\n");
                }
            } finally {
                w.close();
            }
            note.setText(I18n.t("SearchPanel.s569") + f.getAbsolutePath());
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, I18n.t("DiffDialog.s439") + e.getMessage(), I18n.t("MainFrame.s35"), JOptionPane.ERROR_MESSAGE);
        }
    }

    private static class HitRenderer extends javax.swing.DefaultListCellRenderer {
        public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                                                               int index, boolean sel, boolean focus) {
            java.awt.Component c = super.getListCellRendererComponent(list, value, index, sel, focus);
            if (value instanceof SearchHit) {
                SearchHit h = (SearchHit) value;
                setText((h.tag == null ? "" : "[" + h.tag + "] ") + h.javaRel + ":" + h.line);
                setToolTipText(h.text);
            }
            return c;
        }
    }
}

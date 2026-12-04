/**
 * FindReplaceDialog —— Notepad++ 风格查找替换对话框
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.HistoryStore;
import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.core.SearchHit;
import cn.wxr.decompiler.core.TextLoader;
import cn.wxr.decompiler.core.UserData;
import cn.wxr.decompiler.engine.EngineLog;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * v3.1.0 Notepad++ 风格「查找 / 替换 / 文件查找 / 工程中查找 / 标记」多页签大对话框（wxr）。
 *
 * 设计要点：
 * - 当前文件（查找/替换/标记）在内存里同步执行（<60 万字符毫秒级，无延迟感）；
 * - 文件查找/在文件中替换与工程中查找走后台 SwingWorker，可随时取消，进度进主窗口状态栏；
 * - 匹配规格统一为正则引擎：普通=字面量转义、扩展=\n \r \t \0 \xHH 解码后转义、正则=原样；
 *   全词用 \b 包裹；不区分大小写用 CASE_INSENSITIVE|UNICODE_CASE；
 * - 在文件中替换：BOM/严格 UTF-8 探测 → UTF-8 失败按 GBK 解码，写回用同一编码（不破坏原文件编码）；
 *   每个被改文件先走 HistoryStore.beforeWrite 留备份（与保存同一套历史库）；
 * - 工程中查找复用 Project.search 并行引擎；替换复用既有 ReplaceDialog（带历史快照与还原）；
 * - 标记基于 RSyntaxTextArea Gutter 书签图标（红旗圆点），清除=removeAllTrackingIcons。
 *
 * 作者 wxr，日期 2026-12-03。
 */
public class FindReplaceDialog extends JDialog {
    private final MainFrame main;
    private final JTabbedPane tp = new JTabbedPane();
    private final JLabel status = new JLabel(" ");

    // ---------- 匹配选项（每个页签一套，页签内自洽） ----------
    private static final String[] MODES = {
            I18n.t("FindReplaceDialog.s1"),   // 普通
            I18n.t("FindReplaceDialog.s2"),   // 扩展 (\n \r \t \0 \x...)
            I18n.t("FindReplaceDialog.s3"),   // 正则表达式
    };
    private static final String[] ENC_HINTS = {"UTF-8", "GBK"};
    private static final int MAX_HITS_LIST = 2000;   // 结果列表上限
    private static final int MAX_HITS_COUNT = 20000; // 计数上限
    private static final int MAX_SCAN_FILES = 30000; // 文件扫描数上限
    private static final long REPLACE_FILE_CAP = 5L * 1024 * 1024; // 单文件替换上限

    public FindReplaceDialog(MainFrame main) {
        super(main, I18n.t("FindReplaceDialog.s4"), false); // 非模态
        this.main = main;
        tp.addTab(I18n.t("FindReplaceDialog.s5"), buildFindTab());
        tp.addTab(I18n.t("FindReplaceDialog.s6"), buildReplaceTab());
        tp.addTab(I18n.t("FindReplaceDialog.s7"), buildFileTab());
        tp.addTab(I18n.t("FindReplaceDialog.s8"), buildProjectTab());
        tp.addTab(I18n.t("FindReplaceDialog.s9"), buildMarkTab());
        tp.addChangeListener(new javax.swing.event.ChangeListener() {
            public void stateChanged(javax.swing.event.ChangeEvent e) {
                syncFindText();
            }
        });
        setLayout(new BorderLayout(0, 4));
        add(tp, BorderLayout.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(2, 10, 4, 10));
        add(status, BorderLayout.SOUTH);
        // Esc 关闭
        getRootPane().registerKeyboardAction(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        }, KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        ModernUI.applyTo(getContentPane());
        ModernUI.applyDialog(this);
        setSize(700, 470); // v3.6.0 wxr：窗口尺寸合理化（1366x850 屏占比<40%，不遮挡代码区）
        setLocationRelativeTo(main);
    }

    /** Ctrl+F=查找页 / Ctrl+H=替换页；打开并把选中词预填进查找目标 */
    void openAt(int tabIndex) {
        String sel = null;
        CodeView cv = main.activeEditor();
        if (cv != null) {
            sel = cv.textComponent().getSelectedText();
        }
        if (sel != null && !sel.isEmpty() && sel.indexOf('\n') < 0) {
            setFindTextAllTabs(sel);
        }
        tp.setSelectedIndex(tabIndex);
        syncFindText();
        setVisible(true);
        toFront();
    }

    /** 全部页签的查找框同步同一文本 */
    private void setFindTextAllTabs(String t) {
        for (JComboBox<?> c : findCombos) {
            c.setSelectedItem(t);
        }
    }

    private void syncFindText() {
        JComboBox<?> src = findCombos[tp.getSelectedIndex()];
        String t = src.getSelectedItem() == null ? "" : src.getSelectedItem().toString();
        if (!t.isEmpty()) setFindTextAllTabs(t);
    }

    private final JComboBox<String>[] findCombos = new JComboBox[]{
            null, null, null, null, null
    };

    private JComboBox<String> newFindCombo(int slot) {
        JComboBox<String> c = new JComboBox<String>();
        c.setEditable(true);
        // wxr 2026-12-04 v3.4.2：空历史时塌缩成箭头宽（布局 bug），给足首选宽度
        c.setPreferredSize(new Dimension(420, 28));
        for (UserData.SearchRec r : UserData.searches()) {
            c.addItem(r.query);
        }
        findCombos[slot] = c;
        return c;
    }

    private JComboBox<String> newReplaceCombo() {
        JComboBox<String> c = new JComboBox<String>();
        c.setEditable(true);
        c.setPreferredSize(new Dimension(420, 28));
        return c;
    }

    private void rememberFind(JComboBox<String> c) {
        String t = c.getSelectedItem() == null ? "" : c.getSelectedItem().toString().trim();
        if (!t.isEmpty()) {
            UserData.addSearch(t, "");
        }
    }

    // ================= 页签 1：查找（当前文件） =================

    private JComboBox<String> fFind;
    private JCheckBox fReverse, fWhole, fCase, fWrap;
    private JRadioButton[] fMode;
    private DefaultHitList fList;
    private Spec fSpec;

    private JPanel buildFindTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        fFind = newFindCombo(0);
        fReverse = new JCheckBox(I18n.t("FindReplaceDialog.s10"));
        fWhole = new JCheckBox(I18n.t("FindReplaceDialog.s11"));
        fCase = new JCheckBox(I18n.t("FindReplaceDialog.s12"));
        fWrap = new JCheckBox(I18n.t("FindReplaceDialog.s13"), true);
        fMode = modeRadios();

        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(3, 6, 3, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        gc.gridx = 0;
        gc.gridy = 0;
        JPanel r1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        r1.add(new JLabel(I18n.t("FindReplaceDialog.s14")));
        r1.add(fFind);
        top.add(r1, gc);
        JPanel opts = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        opts.add(fReverse);
        opts.add(fWhole);
        opts.add(fCase);
        opts.add(fWrap);
        gc.gridy = 1;
        top.add(opts, gc);
        JPanel modeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        modeRow.add(new JLabel(I18n.t("FindReplaceDialog.s15")));
        for (JRadioButton r : fMode) modeRow.add(r);
        gc.gridy = 2;
        top.add(modeRow, gc);
        top.setBorder(BorderFactory.createEmptyBorder(6, 4, 2, 4));
        p.add(top, BorderLayout.NORTH);

        fList = new DefaultHitList();
        p.add(fList.scroll, BorderLayout.CENTER);

        JPanel btns = new JPanel();
        btns.setLayout(new javax.swing.BoxLayout(btns, javax.swing.BoxLayout.Y_AXIS));
        btns.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 8));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s16"), new Runnable() { // 查找下一个
            public void run() {
                findNextInCur();
            }
        }));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s17"), new Runnable() { // 计数
            public void run() {
                countInCur();
            }
        }));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s18"), new Runnable() { // 在当前文件中查找（全部列出）
            public void run() {
                listAllInCur();
            }
        }));
        btns.add(listBtn(I18n.t("ApkInfoDialog.s402"), new Runnable() { // 取消（关闭）
            public void run() {
                dispose();
            }
        }));
        JPanel east = new JPanel(new BorderLayout());
        east.add(btns, BorderLayout.NORTH);
        p.add(east, BorderLayout.EAST);
        return p;
    }

    /** 取当前查找页匹配规格（含校验） */
    private Spec curSpec() {
        String needle = fFind.getSelectedItem() == null ? "" : fFind.getSelectedItem().toString();
        if (needle.isEmpty()) {
            status.setText(I18n.t("FindReplaceDialog.s19"));
            return null;
        }
        try {
            rememberFind(fFind);
            return new Spec(needle, fMode[2].isSelected(), fMode[1].isSelected(),
                    fCase.isSelected(), fWhole.isSelected(), fWrap.isSelected(), fReverse.isSelected());
        } catch (PatternSyntaxException ex) {
            status.setText(I18n.t("FindReplaceDialog.s20") + ex.getMessage());
            return null;
        }
    }

    private CodeView needEditor() {
        CodeView cv = main.activeEditor();
        if (cv == null) {
            status.setText(I18n.t("FindReplaceDialog.s21"));
            return null;
        }
        return cv;
    }

    private void findNextInCur() {
        fSpec = curSpec();
        CodeView cv = fSpec == null ? null : needEditor();
        if (cv == null) return;
        String hay = cv.currentText();
        javax.swing.text.JTextComponent tc = cv.textComponent();
        int caret = tc.getCaretPosition();
        int from = fSpec.reverse ? caret - 1 : caret;
        int[] hit = fSpec.next(hay, from, tc.getSelectedText() != null && !tc.getSelectedText().isEmpty());
        if (hit == null) {
            status.setText(I18n.t("FindReplaceDialog.s22"));
            return;
        }
        cv.reveal(hit[0], hit[1]);
        status.setText(I18n.t("FindReplaceDialog.s23") + lineOf(hay, hit[0]));
    }

    private void countInCur() {
        fSpec = curSpec();
        CodeView cv = fSpec == null ? null : needEditor();
        if (cv == null) return;
        int n = fSpec.count(cv.currentText(), MAX_HITS_COUNT);
        status.setText(I18n.t("FindReplaceDialog.s24") + n + I18n.t("CodeView.s387"));
    }

    private void listAllInCur() {
        fSpec = curSpec();
        CodeView cv = fSpec == null ? null : needEditor();
        if (cv == null) return;
        String hay = cv.currentText();
        List<int[]> all = fSpec.all(hay, MAX_HITS_LIST);
        fList.setHitsCur(hay, all);
        status.setText(I18n.t("FindReplaceDialog.s25") + all.size()
                + (all.size() >= MAX_HITS_LIST ? I18n.t("FindReplaceDialog.s26") : "")
                + I18n.t("CodeView.s387"));
    }

    private static int lineOf(String hay, int offset) {
        int line = 1;
        for (int i = 0; i < offset && i < hay.length(); i++) {
            if (hay.charAt(i) == '\n') line++;
        }
        return line;
    }

    // ================= 页签 2：替换（当前文件） =================

    private JComboBox<String> rFind, rRepl;
    private JCheckBox rWhole, rCase, rWrap;
    private JRadioButton[] rMode;

    private JPanel buildReplaceTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        rFind = newFindCombo(1);
        rRepl = newReplaceCombo();
        rWhole = new JCheckBox(I18n.t("FindReplaceDialog.s11"));
        rCase = new JCheckBox(I18n.t("FindReplaceDialog.s12"));
        rWrap = new JCheckBox(I18n.t("FindReplaceDialog.s13"), true);
        rMode = modeRadios();

        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(3, 6, 3, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        gc.gridx = 0;
        gc.gridy = 0;
        JPanel r1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        r1.add(new JLabel(I18n.t("FindReplaceDialog.s14")));
        r1.add(rFind);
        top.add(r1, gc);
        JPanel r2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        r2.add(new JLabel(I18n.t("FindReplaceDialog.s27")));
        r2.add(rRepl);
        gc.gridy = 1;
        top.add(r2, gc);
        JPanel opts = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        opts.add(rWhole);
        opts.add(rCase);
        opts.add(rWrap);
        gc.gridy = 2;
        top.add(opts, gc);
        JPanel modeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        modeRow.add(new JLabel(I18n.t("FindReplaceDialog.s15")));
        for (JRadioButton r : rMode) modeRow.add(r);
        gc.gridy = 3;
        top.add(modeRow, gc);
        top.setBorder(BorderFactory.createEmptyBorder(6, 4, 2, 4));
        p.add(top, BorderLayout.NORTH);

        JPanel mid = new JPanel(new BorderLayout());
        mid.add(new JLabel(" "), BorderLayout.CENTER);
        p.add(mid, BorderLayout.CENTER);

        JPanel btns = new JPanel();
        btns.setLayout(new javax.swing.BoxLayout(btns, javax.swing.BoxLayout.Y_AXIS));
        btns.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 8));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s16"), new Runnable() {
            public void run() {
                findNextInCurR();
            }
        }));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s28"), new Runnable() { // 替换
            public void run() {
                replaceInCur();
            }
        }));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s29"), new Runnable() { // 全部替换
            public void run() {
                replaceAllInCur();
            }
        }));
        btns.add(listBtn(I18n.t("ApkInfoDialog.s402"), new Runnable() {
            public void run() {
                dispose();
            }
        }));
        JPanel east = new JPanel(new BorderLayout());
        east.add(btns, BorderLayout.NORTH);
        p.add(east, BorderLayout.EAST);
        return p;
    }

    private Spec rSpec() {
        String needle = rFind.getSelectedItem() == null ? "" : rFind.getSelectedItem().toString();
        if (needle.isEmpty()) {
            status.setText(I18n.t("FindReplaceDialog.s19"));
            return null;
        }
        try {
            rememberFind(rFind);
            return new Spec(needle, rMode[2].isSelected(), rMode[1].isSelected(),
                    rCase.isSelected(), rWhole.isSelected(), rWrap.isSelected(), false);
        } catch (PatternSyntaxException ex) {
            status.setText(I18n.t("FindReplaceDialog.s20") + ex.getMessage());
            return null;
        }
    }

    private void findNextInCurR() {
        Spec s = rSpec();
        CodeView cv = s == null ? null : needEditor();
        if (cv == null) return;
        String hay = cv.currentText();
        javax.swing.text.JTextComponent tc = cv.textComponent();
        int[] hit = s.next(hay, tc.getCaretPosition(), tc.getSelectedText() != null && !tc.getSelectedText().isEmpty());
        if (hit == null) {
            status.setText(I18n.t("FindReplaceDialog.s22"));
            return;
        }
        cv.reveal(hit[0], hit[1]);
        status.setText(I18n.t("FindReplaceDialog.s23") + lineOf(hay, hit[0]));
    }

    private void replaceInCur() {
        Spec s = rSpec();
        CodeView cv = s == null ? null : needEditor();
        if (cv == null) return;
        if (!cv.docEditable()) {
            status.setText(I18n.t("FindReplaceDialog.s30"));
            return;
        }
        String repl = rRepl.getSelectedItem() == null ? "" : rRepl.getSelectedItem().toString();
        javax.swing.text.JTextComponent tc = cv.textComponent();
        String sel = tc.getSelectedText();
        String hay = cv.currentText();
        int ss = tc.getSelectionStart(), se = tc.getSelectionEnd();
        boolean onHit = sel != null && !sel.isEmpty() && s.matchesAt(hay, ss, se);
        if (!onHit) {
            findNextInCurR();
            return;
        }
        try {
            javax.swing.text.Document d = tc.getDocument();
            String repText = s.regex ? s.replaceGroupAware(hay, ss, se, repl) : repl;
            d.remove(ss, se - ss);
            d.insertString(ss, repText, null);
        } catch (Exception ex) {
            status.setText(I18n.t("FindReplaceDialog.s31") + ex.getMessage());
            return;
        }
        findNextInCurR();
    }

    private void replaceAllInCur() {
        Spec s = rSpec();
        CodeView cv = s == null ? null : needEditor();
        if (cv == null) return;
        if (!cv.docEditable()) {
            status.setText(I18n.t("FindReplaceDialog.s30"));
            return;
        }
        String repl = rRepl.getSelectedItem() == null ? "" : rRepl.getSelectedItem().toString();
        int n = s.replaceAllDoc(cv.textComponent(), repl);
        status.setText(n < 0 ? I18n.t("FindReplaceDialog.s22")
                : I18n.t("FindReplaceDialog.s32") + n + I18n.t("CodeView.s387"));
    }

    // ================= 页签 3：文件查找 =================

    private JComboBox<String> dFind, dRepl, dDir, dType;
    private JCheckBox dWhole, dCase, dSub;
    private JRadioButton[] dMode;
    private FileHitList dList;
    private volatile SwingWorker<Void, FileHit> dWorker;

    private JPanel buildFileTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        dFind = newFindCombo(2);
        dRepl = newReplaceCombo();
        dType = new JComboBox<String>();
        dType.setEditable(true);
        dType.setPreferredSize(new Dimension(260, 26));
        dType.addItem("");
        dType.addItem("*.java; *.kt");
        dType.addItem("*.xml; *.html; *.htm");
        dType.addItem("*.txt; *.log; *.md");
        dType.addItem("*.properties; *.yml; *.yaml; *.json");
        dDir = new JComboBox<String>();
        dDir.setEditable(true);
        dDir.setPreferredSize(new Dimension(480, 28));
        File seed = main.activeFile();
        if (seed == null && main.getProject() != null) seed = main.getProject().unpackedDir;
        if (seed != null) dDir.addItem(seed.getParentFile() != null ? seed.getParentFile().getAbsolutePath() : seed.getAbsolutePath());
        File lastDir = lastScanDir();
        if (lastDir != null) dDir.addItem(lastDir.getAbsolutePath());
        dWhole = new JCheckBox(I18n.t("FindReplaceDialog.s11"));
        dCase = new JCheckBox(I18n.t("FindReplaceDialog.s12"));
        dSub = new JCheckBox(I18n.t("FindReplaceDialog.s33"), true);
        dMode = modeRadios();

        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(3, 6, 3, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        gc.gridx = 0;
        gc.gridy = 0;
        JPanel r1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        r1.add(new JLabel(I18n.t("FindReplaceDialog.s14")));
        r1.add(dFind);
        top.add(r1, gc);
        JPanel r2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        r2.add(new JLabel(I18n.t("FindReplaceDialog.s27")));
        r2.add(dRepl);
        gc.gridy = 1;
        top.add(r2, gc);
        JPanel r3 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        r3.add(new JLabel(I18n.t("FindReplaceDialog.s34")));
        r3.add(dType);
        gc.gridy = 2;
        top.add(r3, gc);
        JPanel r4 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        r4.add(new JLabel(I18n.t("FindReplaceDialog.s35")));
        r4.add(dDir);
        JButton browse = new JButton("...");
        browse.setMargin(new Insets(1, 8, 1, 8));
        browse.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                JFileChooser fc = new JFileChooser(dDir.getSelectedItem() == null ? null
                        : new File(dDir.getSelectedItem().toString()));
                fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                if (fc.showOpenDialog(FindReplaceDialog.this) == JFileChooser.APPROVE_OPTION) {
                    dDir.setSelectedItem(fc.getSelectedFile().getAbsolutePath());
                }
            }
        });
        r4.add(browse);
        gc.gridy = 3;
        top.add(r4, gc);
        JPanel opts = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        opts.add(dWhole);
        opts.add(dCase);
        opts.add(dSub);
        gc.gridy = 4;
        top.add(opts, gc);
        JPanel modeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        modeRow.add(new JLabel(I18n.t("FindReplaceDialog.s15")));
        for (JRadioButton r : dMode) modeRow.add(r);
        gc.gridy = 5;
        top.add(modeRow, gc);
        top.setBorder(BorderFactory.createEmptyBorder(6, 4, 2, 4));
        p.add(top, BorderLayout.NORTH);

        dList = new FileHitList();
        p.add(dList.scroll, BorderLayout.CENTER);

        JPanel btns = new JPanel();
        btns.setLayout(new javax.swing.BoxLayout(btns, javax.swing.BoxLayout.Y_AXIS));
        btns.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 8));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s36"), new Runnable() { // 全部查找
            public void run() {
                scanFiles(false);
            }
        }));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s37"), new Runnable() { // 在文件中替换
            public void run() {
                scanFiles(true);
            }
        }));
        btns.add(listBtn(I18n.t("SearchPanel.s551"), new Runnable() { // 停止
            public void run() {
                if (dWorker != null) dWorker.cancel(true);
            }
        }));
        btns.add(listBtn(I18n.t("ApkInfoDialog.s402"), new Runnable() {
            public void run() {
                dispose();
            }
        }));
        JPanel east = new JPanel(new BorderLayout());
        east.add(btns, BorderLayout.NORTH);
        p.add(east, BorderLayout.EAST);
        return p;
    }

    private File lastScanDir() {
        try {
            String s = Config.get().lastScanDir;
            return s == null || s.isEmpty() ? null : new File(s);
        } catch (Exception e) {
            return null;
        }
    }

    /** 文件查找/替换：后台扫描（替换模式=对命中文件执行替换写回） */
    private void scanFiles(final boolean replaceMode) {
        String needle = dFind.getSelectedItem() == null ? "" : dFind.getSelectedItem().toString();
        if (needle.isEmpty()) {
            status.setText(I18n.t("FindReplaceDialog.s19"));
            return;
        }
        String dirS = dDir.getSelectedItem() == null ? "" : dDir.getSelectedItem().toString().trim();
        final File root = new File(dirS.isEmpty() ? "." : dirS);
        if (!root.isDirectory()) {
            status.setText(I18n.t("FindReplaceDialog.s38") + root);
            return;
        }
        if (replaceMode && JOptionPane.showConfirmDialog(this,
                I18n.t("FindReplaceDialog.s39") + root + I18n.t("FindReplaceDialog.s40"),
                I18n.t("FindReplaceDialog.s37"), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            rememberFind(dFind);
            Config.get().lastScanDir = root.getAbsolutePath();
            Config.get().save();
        } catch (Exception ignored) {
        }
        final Spec spec;
        try {
            spec = new Spec(needle, dMode[2].isSelected(), dMode[1].isSelected(),
                    dCase.isSelected(), dWhole.isSelected(), false, false);
        } catch (PatternSyntaxException ex) {
            status.setText(I18n.t("FindReplaceDialog.s20") + ex.getMessage());
            return;
        }
        final String repl = dRepl.getSelectedItem() == null ? "" : dRepl.getSelectedItem().toString();
        final Set<String> exts = parseExts(dType.getSelectedItem() == null ? "" : dType.getSelectedItem().toString());
        if (dWorker != null) dWorker.cancel(true);
        dList.clear();
        status.setText(I18n.t("FindReplaceDialog.s41") + root);
        main.progressIndeterminate(true);
        final boolean sub = dSub.isSelected();
        dWorker = new SwingWorker<Void, FileHit>() {
            int files = 0, hits = 0, changed = 0;
            volatile boolean stop;

            protected Void doInBackground() {
                scanDir(root, exts, sub, spec, repl, replaceMode, this);
                return null;
            }

            void scanDir(File dir, Set<String> exts, boolean recursive, Spec sp, String rp, boolean doReplace, SwingWorker<Void, FileHit> w) {
                File[] kids = dir.listFiles();
                if (kids == null) return;
                for (File f : kids) {
                    if (w.isCancelled() || stop) return;
                    if (f.isDirectory()) {
                        if (recursive) scanDir(f, exts, recursive, sp, rp, doReplace, w);
                    } else if (exts == null || exts.contains(extOf(f))) {
                        files++;
                        if (files > MAX_SCAN_FILES) {
                            stop = true;
                            return;
                        }
                        scanOneFile(f, sp, rp, doReplace, w);
                    }
                }
            }

            void scanOneFile(File f, Spec sp, String rp, boolean doReplace, SwingWorker<Void, FileHit> w) {
                if (f.length() > (doReplace ? REPLACE_FILE_CAP : 2L * 1024 * 1024)) return;
                String[] encOut = new String[]{ENC_HINTS[0], "0"}; // [0]=编码 [1]=是否有 BOM
                String hay = readTextSmart(f, doReplace ? REPLACE_FILE_CAP : 2L * 1024 * 1024, encOut);
                if (hay == null || hay.isEmpty()) return;
                if (!doReplace) {
                    String[] lines = hay.split("\n", -1);
                    int shown = 0;
                    for (int i = 0; i < lines.length; i++) {
                        if (w.isCancelled()) return;
                        if (sp.matchesLine(lines[i])) {
                            hits++;
                            publish(new FileHit(f, i + 1, lines[i]));
                            if (++shown >= 200) break; // 单文件展示上限，防大日志刷屏
                        }
                    }
                } else {
                    List<int[]> all = sp.all(hay, 100000);
                    if (all.isEmpty()) return;
                    try {
                        HistoryStore.beforeWrite(f); // 先备份旧内容（与保存同一历史库）
                        String out = sp.replaceAllString(hay, rp);
                        writeTextSmart(f, out, encOut[0], "1".equals(encOut[1]));
                        changed++;
                        hits += all.size();
                        publish(new FileHit(f, all.size(), null));
                    } catch (Exception ex) {
                        publish(new FileHit(f, -1, "FAIL " + f.getName() + ": " + ex.getMessage()));
                    }
                }
            }

            protected void process(List<FileHit> chunks) {
                dList.add(chunks);
            }

            protected void done() {
                main.progressIndeterminate(false);
                dWorker = null;
                boolean cancelled = isCancelled();
                if (replaceMode) {
                    status.setText(I18n.t("FindReplaceDialog.s42") + changed
                            + I18n.t("FindReplaceDialog.s43") + hits + I18n.t("FindReplaceDialog.s44")
                            + (cancelled ? I18n.t("FindReplaceDialog.s45") : ""));
                } else {
                    status.setText(I18n.t("FindReplaceDialog.s46") + files
                            + I18n.t("FindReplaceDialog.s47") + hits + I18n.t("CodeView.s387")
                            + (cancelled ? I18n.t("FindReplaceDialog.s45") : ""));
                }
            }
        };
        dWorker.execute();
    }

    private static Set<String> parseExts(String s) {
        if (s == null || s.trim().isEmpty()) return null; // 空=全部文件
        Set<String> out = new HashSet<String>();
        for (String part : s.split("[;,\\s]+")) {
            part = part.trim().toLowerCase();
            while (part.startsWith("*")) part = part.substring(1);
            if (part.startsWith(".")) part = part.substring(1);
            if (!part.isEmpty()) out.add(part);
        }
        return out.isEmpty() ? null : out;
    }

    private static String extOf(File f) {
        String n = f.getName();
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase();
    }

    /**
     * 编码探测读取：BOM 优先 → 严格 UTF-8 试解码 → 失败按 GBK。
     * encOut[0] 返回实际使用的编码名；encOut[1] 返回 "1"=原文件有 BOM（写回时保持一致）。
     */
    static String readTextSmart(File f, long cap, String[] encOut) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > cap) break;
                bo.write(buf, 0, n);
            }
            byte[] b = bo.toByteArray();
            in.close();
            in = null;
            if (b.length == 0) {
                encOut[0] = ENC_HINTS[0];
                encOut[1] = "0";
                return "";
            }
            Charset cs;
            boolean bom = false;
            if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) {
                cs = StandardCharsets.UTF_8;
                bom = true;
            } else if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) {
                cs = StandardCharsets.UTF_16LE;
                bom = true;
            } else if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) {
                cs = StandardCharsets.UTF_16BE;
                bom = true;
            } else if (strictUtf8(b)) {
                cs = StandardCharsets.UTF_8;
            } else {
                cs = Charset.forName("GBK");
            }
            encOut[0] = cs.name();
            encOut[1] = bom ? "1" : "0";
            String t = new String(b, cs);
            return bom && t.startsWith("\uFEFF") ? t.substring(1) : t;
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }

    /** 严格 UTF-8 校验（多字节序列必须合法） */
    private static boolean strictUtf8(byte[] b) {
        try {
            CharsetDecoder dec = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            dec.decode(java.nio.ByteBuffer.wrap(b));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 与 readTextSmart 对应的写回：编码不变，BOM 有无跟随原文件（不制造脏 diff） */
    static void writeTextSmart(File f, String text, String enc, boolean withBom) throws Exception {
        Charset cs = Charset.forName(enc);
        FileOutputStream fo = new FileOutputStream(f);
        try {
            if (withBom) {
                if (cs.equals(StandardCharsets.UTF_8)) {
                    fo.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
                } else if (cs.equals(StandardCharsets.UTF_16LE)) {
                    fo.write(new byte[]{(byte) 0xFF, (byte) 0xFE});
                } else if (cs.equals(StandardCharsets.UTF_16BE)) {
                    fo.write(new byte[]{(byte) 0xFE, (byte) 0xFF});
                }
            }
            Writer w = new OutputStreamWriter(fo, cs);
            w.write(text);
            w.flush();
        } finally {
            fo.close();
        }
    }

    // ================= 页签 4：工程中查找 =================

    private JComboBox<String> pFind;
    private JCheckBox pCase, pRegex;
    private JComboBox<String> pType;
    private ProjHitList pList;
    private volatile SwingWorker<Void, SearchHit> pWorker;

    private JPanel buildProjectTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        pFind = newFindCombo(3);
        pCase = new JCheckBox(I18n.t("FindReplaceDialog.s12"));
        pRegex = new JCheckBox(I18n.t("FindReplaceDialog.s48"));
        pType = new JComboBox<String>();
        pType.addItem(I18n.t("MainFrame.s305"));
        pType.addItem(I18n.t("SearchPanel.s546"));
        pType.addItem(I18n.t("SearchPanel.s547"));
        pType.addItem(I18n.t("SearchPanel.s548"));
        pType.addItem(I18n.t("SearchPanel.s549"));
        pType.addItem(I18n.t("SearchPanel.s550"));

        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(3, 6, 3, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        gc.gridx = 0;
        gc.gridy = 0;
        JPanel r1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        r1.add(new JLabel(I18n.t("FindReplaceDialog.s14")));
        r1.add(pFind);
        top.add(r1, gc);
        JPanel r2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        r2.add(pCase);
        r2.add(pRegex);
        r2.add(new JLabel(I18n.t("ReplaceDialog.s504")));
        r2.add(pType);
        gc.gridy = 1;
        top.add(r2, gc);
        top.setBorder(BorderFactory.createEmptyBorder(6, 4, 2, 4));
        p.add(top, BorderLayout.NORTH);

        pList = new ProjHitList();
        p.add(pList.scroll, BorderLayout.CENTER);

        JPanel btns = new JPanel();
        btns.setLayout(new javax.swing.BoxLayout(btns, javax.swing.BoxLayout.Y_AXIS));
        btns.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 8));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s36"), new Runnable() { // 全部查找
            public void run() {
                searchProject();
            }
        }));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s49"), new Runnable() { // 打开替换对话框（带历史快照）
            public void run() {
                String t = pFind.getSelectedItem() == null ? "" : pFind.getSelectedItem().toString();
                main.showReplaceDialog(t);
            }
        }));
        btns.add(listBtn(I18n.t("SearchPanel.s551"), new Runnable() {
            public void run() {
                if (pWorker != null) pWorker.cancel(true);
                if (main.getEngine() != null) main.getEngine().destroy();
            }
        }));
        btns.add(listBtn(I18n.t("ApkInfoDialog.s402"), new Runnable() {
            public void run() {
                dispose();
            }
        }));
        JPanel east = new JPanel(new BorderLayout());
        east.add(btns, BorderLayout.NORTH);
        p.add(east, BorderLayout.EAST);
        return p;
    }

    private void searchProject() {
        String needle = pFind.getSelectedItem() == null ? "" : pFind.getSelectedItem().toString().trim();
        Project pr = main.getProject();
        if (needle.isEmpty()) {
            status.setText(I18n.t("FindReplaceDialog.s19"));
            return;
        }
        if (pr == null) {
            status.setText(I18n.t("MainFrame.s230"));
            return;
        }
        if (pWorker != null && !pWorker.isDone()) {
            status.setText(I18n.t("FindReplaceDialog.s50"));
            return;
        }
        rememberFind(pFind);
        final boolean ic = !pCase.isSelected(), re = pRegex.isSelected();
        final int type = pType.getSelectedIndex();
        pList.clear();
        main.progressIndeterminate(true);
        pWorker = new SwingWorker<Void, SearchHit>() {
            List<SearchHit> hits;
            String fail;

            protected Void doInBackground() {
                try {
                    EngineLog log = new EngineLog() {
                        public void info(String m) { /* 静默：结果列表即反馈 */ }
                    };
                    Project.Progress prog = new Project.Progress() {
                        public boolean on(String s, int done, int total) {
                            main.progressValue(done, total);
                            return !isCancelled();
                        }
                    };
                    hits = pr.search(needle, ic, re, type, false, false, log, prog);
                } catch (Exception e) {
                    fail = String.valueOf(e.getMessage());
                }
                return null;
            }

            protected void process(List<SearchHit> chunks) {
                pList.add(chunks);
            }

            protected void done() {
                main.progressIndeterminate(false);
                pWorker = null;
                if (fail != null) {
                    status.setText(I18n.t("MainFrame.s193") + fail);
                    return;
                }
                if (hits != null) pList.add(hits);
                status.setText(I18n.t("CodeView.s386") + hits.size()
                        + I18n.t("CodeView.s387") + (isCancelled() ? I18n.t("FindReplaceDialog.s45") : ""));
            }
        };
        pWorker.execute();
    }

    // ================= 页签 5：标记（当前文件） =================

    private JComboBox<String> mFind;
    private JCheckBox mWhole, mCase;
    private JRadioButton[] mMode;

    private JPanel buildMarkTab() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        mFind = newFindCombo(4);
        mWhole = new JCheckBox(I18n.t("FindReplaceDialog.s11"));
        mCase = new JCheckBox(I18n.t("FindReplaceDialog.s12"));
        mMode = modeRadios();

        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(3, 6, 3, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1;
        gc.gridx = 0;
        gc.gridy = 0;
        JPanel r1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        r1.add(new JLabel(I18n.t("FindReplaceDialog.s14")));
        r1.add(mFind);
        top.add(r1, gc);
        JPanel opts = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        opts.add(mWhole);
        opts.add(mCase);
        gc.gridy = 1;
        top.add(opts, gc);
        JPanel modeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        modeRow.add(new JLabel(I18n.t("FindReplaceDialog.s15")));
        for (JRadioButton r : mMode) modeRow.add(r);
        gc.gridy = 2;
        top.add(modeRow, gc);
        top.setBorder(BorderFactory.createEmptyBorder(6, 4, 2, 4));
        p.add(top, BorderLayout.NORTH);

        JPanel mid = new JPanel(new BorderLayout());
        mid.add(new JLabel(I18n.t("FindReplaceDialog.s51")), BorderLayout.NORTH);
        p.add(mid, BorderLayout.CENTER);

        JPanel btns = new JPanel();
        btns.setLayout(new javax.swing.BoxLayout(btns, javax.swing.BoxLayout.Y_AXIS));
        btns.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 8));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s52"), new Runnable() { // 全部标记
            public void run() {
                markAll();
            }
        }));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s53"), new Runnable() { // 清除
            public void run() {
                CodeView cv = main.activeEditor();
                if (cv != null) cv.clearLineMarks();
                status.setText(I18n.t("FindReplaceDialog.s54"));
            }
        }));
        btns.add(listBtn(I18n.t("FindReplaceDialog.s55"), new Runnable() { // 复制标记文本
            public void run() {
                copyMarked();
            }
        }));
        btns.add(listBtn(I18n.t("ApkInfoDialog.s402"), new Runnable() {
            public void run() {
                dispose();
            }
        }));
        JPanel east = new JPanel(new BorderLayout());
        east.add(btns, BorderLayout.NORTH);
        p.add(east, BorderLayout.EAST);
        return p;
    }

    private void markAll() {
        String needle = mFind.getSelectedItem() == null ? "" : mFind.getSelectedItem().toString();
        CodeView cv = needle.isEmpty() ? null : needEditor();
        if (cv == null) {
            if (needle.isEmpty()) status.setText(I18n.t("FindReplaceDialog.s19"));
            return;
        }
        Spec s;
        try {
            rememberFind(mFind);
            s = new Spec(needle, mMode[2].isSelected(), mMode[1].isSelected(),
                    mCase.isSelected(), mWhole.isSelected(), false, false);
        } catch (PatternSyntaxException ex) {
            status.setText(I18n.t("FindReplaceDialog.s20") + ex.getMessage());
            return;
        }
        String hay = cv.currentText();
        List<int[]> all = s.all(hay, 5000);
        javax.swing.text.Element root = cv.textComponent().getDocument().getDefaultRootElement();
        List<Integer> lines = new ArrayList<Integer>();
        for (int[] hit : all) {
            lines.add(root.getElementIndex(hit[0]) + 1);
        }
        cv.setLineMarks(lines);
        status.setText(I18n.t("FindReplaceDialog.s56") + lines.size() + I18n.t("CodeView.s387"));
    }

    private void copyMarked() {
        CodeView cv = main.activeEditor();
        if (cv == null) return;
        List<Integer> lines = cv.markedLines();
        if (lines.isEmpty()) {
            status.setText(I18n.t("FindReplaceDialog.s57"));
            return;
        }
        try {
            javax.swing.text.Document d = cv.textComponent().getDocument();
            javax.swing.text.Element root = d.getDefaultRootElement();
            StringBuilder sb = new StringBuilder();
            for (Integer ln : lines) {
                if (ln > root.getElementCount()) continue;
                javax.swing.text.Element el = root.getElement(ln - 1);
                int a = el.getStartOffset();
                int b = Math.min(el.getEndOffset(), d.getLength());
                String t = d.getText(a, b - a);
                if (t.endsWith("\n")) t = t.substring(0, t.length() - 1);
                sb.append(t).append('\n');
            }
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(sb.toString()), null);
            status.setText(I18n.t("FindReplaceDialog.s58") + lines.size() + I18n.t("CodeView.s387"));
        } catch (Exception ex) {
            status.setText(I18n.t("FindReplaceDialog.s31") + ex.getMessage());
        }
    }

    // ================= 公共小件 =================

    private JRadioButton[] modeRadios() {
        JRadioButton[] rs = new JRadioButton[MODES.length];
        javax.swing.ButtonGroup bg = new javax.swing.ButtonGroup();
        for (int i = 0; i < MODES.length; i++) {
            rs[i] = new JRadioButton(MODES[i], i == 0);
            bg.add(rs[i]);
        }
        return rs;
    }

    private static JButton listBtn(String text, final Runnable run) {
        JButton b = new JButton(text);
        b.setAlignmentX(Component.CENTER_ALIGNMENT);
        b.setMargin(new Insets(3, 14, 3, 14));
        b.setMaximumSize(new Dimension(190, 30));
        b.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                run.run();
            }
        });
        return b;
    }

    // ================= 匹配规格（统一正则实现） =================

    /** 匹配规格：普通/扩展/正则 + 全词/大小写/循环/反向，全部归一到正则执行 */
    static final class Spec {
        final Pattern p;
        final boolean regex;
        final boolean reverse, wrap;

        Spec(String needle, boolean regexMode, boolean extended, boolean caseSensitive,
             boolean wholeWord, boolean wrapAll, boolean reverseAll) throws PatternSyntaxException {
            this.regex = regexMode;
            this.reverse = reverseAll;
            this.wrap = wrapAll;
            String core;
            if (regexMode) {
                core = needle;
            } else {
                String lit = extended ? decodeExtended(needle) : needle;
                core = Pattern.quote(lit);
            }
            if (wholeWord) core = "\\b(?:" + core + ")\\b";
            int flags = caseSensitive ? 0 : (Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            p = Pattern.compile(core, flags | Pattern.MULTILINE);
        }

        /** 扩展模式解码：\n \r \t \0 \xHH \\ 其余按字面 */
        static String decodeExtended(String s) {
            StringBuilder b = new StringBuilder(s.length());
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c != '\\') {
                    b.append(c);
                    continue;
                }
                i++;
                if (i >= s.length()) {
                    b.append('\\');
                    break;
                }
                char e = s.charAt(i);
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case '0': b.append('\0'); break;
                    case 'x':
                        if (i + 2 < s.length()) {
                            try {
                                b.append((char) Integer.parseInt(s.substring(i + 1, i + 3), 16));
                                i += 2;
                            } catch (Exception ex) {
                                b.append('x');
                            }
                        } else b.append('x');
                        break;
                    case '\\': b.append('\\'); break;
                    default: b.append('\\').append(e); break;
                }
            }
            return b.toString();
        }

        /** 下一个命中：{start,end}；wrap=true 时回绕 */
        int[] next(String hay, int caret, boolean selActive) {
            if (reverse) {
                // 反向：收集全部命中（有上限），取光标之前最后一个；无则回绕取全文最后一个
                List<int[]> all = all(hay, MAX_HITS_COUNT);
                int[] best = null, bestWrap = null;
                for (int[] h : all) {
                    if (h[1] <= caret) best = h;
                    if (bestWrap == null || h[1] > bestWrap[1]) bestWrap = h;
                }
                return best != null ? best : (wrap ? bestWrap : null);
            }
            // 正向：从光标（或选区尾）向后找；找不到按 wrap 回绕从头找
            Matcher m = p.matcher(hay);
            m.region(Math.min(Math.max(0, caret), hay.length()), hay.length());
            if (m.find()) return new int[]{m.start(), m.end()};
            if (wrap) {
                m.region(0, Math.min(hay.length(), Math.max(0, caret) + 1));
                if (m.find()) return new int[]{m.start(), m.end()};
            }
            return null;
        }

        /** 单行是否命中（文件扫描逐行用） */
        boolean matchesLine(String line) {
            return p.matcher(line).find();
        }

        /** 指定区间 [a,b) 是否整体命中（替换当前选区判断） */
        boolean matchesAt(String hay, int a, int b) {
            if (a < 0 || b > hay.length() || a >= b) return false;
            Matcher m = p.matcher(hay);
            m.region(a, b);
            return m.matches() && m.end() - m.start() == b - a;
        }

        int count(String hay, int limit) {
            Matcher m = p.matcher(hay);
            int n = 0;
            while (m.find()) {
                n++;
                if (n >= limit) break;
                if (m.end() == m.start()) { // 零长匹配防死循环
                    if (m.end() >= hay.length()) break;
                    m.region(m.end() + 1, hay.length());
                }
            }
            return n;
        }

        /** 全部命中 {start,end}，上限 limit */
        List<int[]> all(String hay, int limit) {
            List<int[]> out = new ArrayList<int[]>();
            Matcher m = p.matcher(hay);
            int guard = 0;
            while (m.find()) {
                out.add(new int[]{m.start(), m.end()});
                if (out.size() >= limit) break;
                if (++guard > MAX_HITS_COUNT) break;
                if (m.end() == m.start()) {
                    if (m.end() >= hay.length()) break;
                    m.region(m.end() + 1, hay.length());
                }
            }
            return out;
        }

        /** 文档内全部替换（逐命中从后往前改，保序），返回替换数；-1=无命中 */
        int replaceAllDoc(javax.swing.text.JTextComponent tc, String repl) {
            try {
                String hay = tc.getDocument().getText(0, tc.getDocument().getLength());
                List<int[]> hits = all(hay, MAX_HITS_COUNT);
                if (hits.isEmpty()) return -1;
                javax.swing.text.Document d = tc.getDocument();
                for (int k = hits.size() - 1; k >= 0; k--) {
                    int a = hits.get(k)[0], b = hits.get(k)[1];
                    String rep = regex ? replaceGroupAware(hay, a, b, repl) : repl;
                    d.remove(a, b - a);
                    d.insertString(a, rep, null);
                }
                return hits.size();
            } catch (Exception e) {
                return -1;
            }
        }

        /** 全文字符串替换（文件替换用）：正则模式 repl 支持 $1 组引用；字面量模式整串替换 */
        String replaceAllString(String hay, String repl) {
            Matcher m = p.matcher(hay);
            return regex ? m.replaceAll(repl) : m.replaceAll(Matcher.quoteReplacement(repl));
        }

        /** 单个命中替换：正则时支持 $1..$n 组引用 */
        String replaceGroupAware(String hay, int a, int b, String repl) {
            if (!regex) return repl;
            Matcher m = p.matcher(hay);
            m.region(a, b);
            if (!m.matches()) return repl;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < repl.length(); i++) {
                char c = repl.charAt(i);
                if (c == '$' && i + 1 < repl.length()) {
                    char n = repl.charAt(i + 1);
                    if (n >= '0' && n <= '9') {
                        int g = n - '0';
                        if (g <= m.groupCount()) {
                            String gr = m.group(g);
                            sb.append(gr == null ? "" : gr);
                            i++;
                            continue;
                        }
                    }
                }
                sb.append(c);
            }
            return sb.toString();
        }
    }

    // ================= 结果列表 =================

    /** 当前文件命中列表：单击跳转 */
    private final class DefaultHitList {
        final javax.swing.DefaultListModel<String> model = new javax.swing.DefaultListModel<String>();
        final JList<String> list = new JList<String>(model);
        final JScrollPane scroll = new JScrollPane(list);
        List<int[]> hits = new ArrayList<int[]>();
        String hay = "";

        DefaultHitList() {
            list.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    int i = list.locationToIndex(e.getPoint());
                    if (i < 0 || !list.getCellBounds(i, i).contains(e.getPoint())) return;
                    CodeView cv = main.activeEditor();
                    if (cv == null || i >= hits.size()) return;
                    cv.reveal(hits.get(i)[0], hits.get(i)[1]);
                }
            });
        }

        void setHitsCur(String hay0, List<int[]> all) {
            hay = hay0;
            hits = all;
            model.clear();
            for (int[] h : all) {
                int ln = lineOf(hay, h[0]);
                int le = hay.indexOf('\n', h[1]);
                if (le < 0) le = hay.length();
                int ls = hay.lastIndexOf('\n', Math.max(0, h[0] - 1)) + 1;
                String text = hay.substring(ls, le);
                model.addElement(I18n.t("FindReplaceDialog.s59") + ln + I18n.t("FindReplaceDialog.s60")
                        + (text.length() > 160 ? text.substring(0, 160) + "…" : text.trim()));
            }
        }
    }

    /** 文件命中行 */
    static final class FileHit {
        final File f;
        final int line; // -1=替换完成行（text=null）
        final String text;

        FileHit(File f, int line, String text) {
            this.f = f;
            this.line = line;
            this.text = text;
        }

        public String toString() {
            if (text == null) return f.getAbsolutePath() + (line >= 0 ? I18n.t("FindReplaceDialog.s61") + line : "");
            return f.getName() + ":" + line + "  " + (text.length() > 120 ? text.substring(0, 120) + "…" : text.trim());
        }
    }

    /** 文件命中列表：单击打开文件并跳行 */
    private final class FileHitList {
        final javax.swing.DefaultListModel<FileHit> model = new javax.swing.DefaultListModel<FileHit>();
        final JList<FileHit> list = new JList<FileHit>(model);
        final JScrollPane scroll = new JScrollPane(list);

        FileHitList() {
            list.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    int i = list.locationToIndex(e.getPoint());
                    if (i < 0 || !list.getCellBounds(i, i).contains(e.getPoint())) return;
                    FileHit h = model.get(i);
                    if (h.text == null || h.line <= 0) return;
                    main.openInput(h.f);
                    CodeView cv = main.activeEditor();
                    if (cv != null) cv.revealLine(h.line);
                }
            });
        }

        void clear() {
            model.clear();
        }

        void add(List<FileHit> chunks) {
            for (FileHit h : chunks) {
                if (model.size() < MAX_HITS_LIST) model.addElement(h);
            }
        }
    }

    /** 工程命中列表（SearchHit）：单击跳转 */
    private final class ProjHitList {
        final javax.swing.DefaultListModel<SearchHit> model = new javax.swing.DefaultListModel<SearchHit>();
        final JList<SearchHit> list = new JList<SearchHit>(model);
        final JScrollPane scroll = new JScrollPane(list);

        ProjHitList() {
            list.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    int i = list.locationToIndex(e.getPoint());
                    if (i < 0 || !list.getCellBounds(i, i).contains(e.getPoint())) return;
                    SearchHit h = model.get(i);
                    main.showJavaRel(h.javaRel, h.line);
                }
            });
        }

        void clear() {
            model.clear();
        }

        void add(List<SearchHit> chunks) {
            for (SearchHit h : chunks) {
                if (model.size() < MAX_HITS_LIST) model.addElement(h);
            }
        }
    }
}

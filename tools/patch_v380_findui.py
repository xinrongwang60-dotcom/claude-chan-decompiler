# -*- coding: utf-8 -*-
"""
v3.8.0 B 批次：查找/替换对话框 UI 重构（wxr 2026-12-04）
- 五个页签的顶部表单全部换成 FormGrid（标签列对齐 + 输入列拉伸）
- 输入框统一 28px 高、标签右对齐、间距统一
- 选项区/模式区用统一的横向间距行
- 右侧按钮列加标题边框、宽度统一
"""
import io, sys

BASE = r'D:\wxr-tools\decompiler-cn'
P = BASE + r'\src\cn\wxr\decompiler\ui\FindReplaceDialog.java'


def read(p):
    return io.open(p, encoding='utf-8').read()


def write(p, s):
    io.open(p, 'w', encoding='utf-8').write(s)


s = read(P)


def repAll(old, new, tag, expect):
    global s
    n = s.count(old)
    if n != expect:
        print('FAIL[%s] count=%d expect=%d :: %r' % (tag, n, expect, old[:120]))
        sys.exit(2)
    s = s.replace(old, new)
    print('OK %s x%d' % (tag, n))


def rep(old, new, tag):
    global s
    if s.count(old) != 1:
        print('FAIL[%s] count=%d :: %r' % (tag, s.count(old), old[:120]))
        sys.exit(2)
    s = s.replace(old, new, 1)
    print('OK ' + tag)


# ---------------------------------------------------------------- 页签1：查找
rep(
"""        JPanel top = new JPanel(new GridBagLayout());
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
""",
"""        // v3.8.0 wxr：统一表单栅格（标签列对齐 + 输入列拉伸）
        FormGrid fg = new FormGrid();
        fg.add(I18n.t("FindReplaceDialog.s14"), fFind);
        fg.addFull(FormGrid.optionsRow(fReverse, fWhole, fCase, fWrap));
        JPanel modeRow = FormGrid.optionsRow(new JLabel(I18n.t("FindReplaceDialog.s15")));
        for (JRadioButton r : fMode) modeRow.add(r);
        fg.addFull(modeRow);
        p.add(fg.panel(), BorderLayout.NORTH);
""",
'findTab')

# ---------------------------------------------------------------- 页签2：替换
rep(
"""        JPanel top = new JPanel(new GridBagLayout());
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
""",
"""        // v3.8.0 wxr：统一表单栅格
        FormGrid fg = new FormGrid();
        fg.add(I18n.t("FindReplaceDialog.s14"), rFind);
        fg.add(I18n.t("FindReplaceDialog.s27"), rRepl);
        fg.addFull(FormGrid.optionsRow(rWhole, rCase, rWrap));
        JPanel modeRow = FormGrid.optionsRow(new JLabel(I18n.t("FindReplaceDialog.s15")));
        for (JRadioButton r : rMode) modeRow.add(r);
        fg.addFull(modeRow);
        p.add(fg.panel(), BorderLayout.NORTH);
""",
'replaceTab')

# ---------------------------------------------------------------- 页签3：文件查找
rep(
"""        JPanel top = new JPanel(new GridBagLayout());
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
""",
"""        // v3.8.0 wxr：统一表单栅格
        FormGrid fg = new FormGrid();
        fg.add(I18n.t("FindReplaceDialog.s14"), dFind);
        fg.add(I18n.t("FindReplaceDialog.s27"), dRepl);
        fg.add(I18n.t("FindReplaceDialog.s34"), dType);
        JButton browse = new JButton("...");
        browse.setMargin(new Insets(1, 10, 1, 10));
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
        fg.addMulti(I18n.t("FindReplaceDialog.s35"), dDir, browse);
        fg.addFull(FormGrid.optionsRow(dWhole, dCase, dSub));
        JPanel modeRow = FormGrid.optionsRow(new JLabel(I18n.t("FindReplaceDialog.s15")));
        for (JRadioButton r : dMode) modeRow.add(r);
        fg.addFull(modeRow);
        p.add(fg.panel(), BorderLayout.NORTH);
""",
'fileTab')

# ---------------------------------------------------------------- 页签4：工程中查找
rep(
"""        JPanel top = new JPanel(new GridBagLayout());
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
""",
"""        // v3.8.0 wxr：统一表单栅格
        FormGrid fg = new FormGrid();
        fg.add(I18n.t("FindReplaceDialog.s14"), pFind);
        JPanel typeRow = FormGrid.optionsRow(pCase, pRegex,
                new JLabel(I18n.t("ReplaceDialog.s504")), pType);
        fg.addFull(typeRow);
        p.add(fg.panel(), BorderLayout.NORTH);
""",
'projectTab')

# ---------------------------------------------------------------- 页签5：标记
rep(
"""        JPanel top = new JPanel(new GridBagLayout());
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
""",
"""        // v3.8.0 wxr：统一表单栅格
        FormGrid fg = new FormGrid();
        fg.add(I18n.t("FindReplaceDialog.s14"), mFind);
        fg.addFull(FormGrid.optionsRow(mWhole, mCase));
        JPanel modeRow = FormGrid.optionsRow(new JLabel(I18n.t("FindReplaceDialog.s15")));
        for (JRadioButton r : mMode) modeRow.add(r);
        fg.addFull(modeRow);
        p.add(fg.panel(), BorderLayout.NORTH);
""",
'markTab')

# ---------------------------------------------------------------- 输入框高度与边框
rep(
"""    private JComboBox<String> newFindCombo(int slot) {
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
""",
"""    private JComboBox<String> newFindCombo(int slot) {
        JComboBox<String> c = new JComboBox<String>();
        c.setEditable(true);
        // wxr 2026-12-04 v3.4.2：空历史时塌缩成箭头宽（布局 bug），给足首选宽度
        // v3.8.0 wxr：宽度交给 FormGrid 的输入列拉伸，这里只保底高度
        c.setPreferredSize(new Dimension(420, FormGrid.INPUT_H));
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, FormGrid.INPUT_H));
        for (UserData.SearchRec r : UserData.searches()) {
            c.addItem(r.query);
        }
        findCombos[slot] = c;
        return c;
    }

    private JComboBox<String> newReplaceCombo() {
        JComboBox<String> c = new JComboBox<String>();
        c.setEditable(true);
        c.setPreferredSize(new Dimension(420, FormGrid.INPUT_H));
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, FormGrid.INPUT_H));
        return c;
    }
""",
'comboSize')

# ---------------------------------------------------------------- 目录/类型下拉尺寸
rep(
"""        dType.setPreferredSize(new Dimension(260, 26));""",
"""        dType.setPreferredSize(new Dimension(260, FormGrid.INPUT_H));""",
'dTypeSize')

rep(
"""        dDir.setPreferredSize(new Dimension(480, 28));""",
"""        dDir.setPreferredSize(new Dimension(480, FormGrid.INPUT_H));
        dDir.setMaximumSize(new Dimension(Integer.MAX_VALUE, FormGrid.INPUT_H));""",
'dDirSize')

# ---------------------------------------------------------------- 按钮列统一（5 处 east 面板）
# wxr 2026-12-04 v3.8.0：按钮列样式完全一致，用 repAll 一次性全部替换
repAll(
"""        JPanel btns = new JPanel();
        btns.setLayout(new javax.swing.BoxLayout(btns, javax.swing.BoxLayout.Y_AXIS));
        btns.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 8));
""",
"""        JPanel btns = new JPanel();
        btns.setLayout(new javax.swing.BoxLayout(btns, javax.swing.BoxLayout.Y_AXIS));
        // v3.8.0 wxr：按钮列加左分隔线，与结果区视觉分区
        btns.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, ModernUI.BORDER),
                BorderFactory.createEmptyBorder(6, 8, 6, 10)));
""",
'btnBorder', 5)

# ---------------------------------------------------------------- 列表按钮宽度统一
rep(
"""    private static JButton listBtn(String text, final Runnable run) {
        JButton b = new JButton(text);
        b.setAlignmentX(Component.CENTER_ALIGNMENT);
        b.setMargin(new Insets(3, 14, 3, 14));
        b.setMaximumSize(new Dimension(190, 30));
""",
"""    private static JButton listBtn(String text, final Runnable run) {
        JButton b = new JButton(text);
        b.setAlignmentX(Component.CENTER_ALIGNMENT);
        b.setMargin(new Insets(3, 14, 3, 14));
        // v3.8.0 wxr：统一按钮尺寸，避免长短文案导致按钮宽度参差
        b.setPreferredSize(new Dimension(132, 30));
        b.setMaximumSize(new Dimension(132, 30));
        b.setMinimumSize(new Dimension(132, 30));
""",
'listBtn')

# ---------------------------------------------------------------- 窗口尺寸
rep(
"""        setSize(700, 470); // v3.6.0 wxr：窗口尺寸合理化（1366x850 屏占比<40%，不遮挡代码区）""",
"""        setSize(760, 520); // v3.8.0 wxr：加宽到 760 让输入列更舒展（1366x850 屏占比仍<40%）""",
'winSize')

write(P, s)
print('B batch done')

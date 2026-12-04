# -*- coding: utf-8 -*-
"""v3.7.0 wxr 2026-12-04：设置中心「关于」页加更新检查开关 + 立即检查按钮"""
import io, sys

p = 'src/cn/wxr/decompiler/ui/SettingsDialog.java'
s = io.open(p, encoding='utf-8').read()

def rep(old, new, tag):
    global s
    if s.count(old) != 1:
        print('BAD %s count=%d' % (tag, s.count(old))); sys.exit(2)
    s = s.replace(old, new, 1)

# 1) 字段声明
rep(
'''    private final JComboBox<Integer> uiScaleBox = new JComboBox<Integer>();
''',
'''    private final JComboBox<Integer> uiScaleBox = new JComboBox<Integer>();
    /** v3.7.0 wxr：启动时自动检查更新开关 */
    private final JCheckBox updateEnabledBox = new JCheckBox(I18n.t("SettingsDialog.s39"));
''', 'field')

# 2) buildAboutPane：在 tip 后、JScrollPane 前插入开关面板
rep(
'''        JLabel tip = new JLabel(I18n.t("SettingsDialog.s10"));
        tip.setFont(small);
        p.add(tip, gc);

        JScrollPane sp = new JScrollPane(p);
''',
'''        JLabel tip = new JLabel(I18n.t("SettingsDialog.s10"));
        tip.setFont(small);
        p.add(tip, gc);

        // v3.7.0 wxr：更新检查设置（低风险版，只检查/只提示）
        gc.gridy++;
        gc.insets = new Insets(12, 4, 4, 4);
        JPanel updateRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        updateRow.setOpaque(false);
        updateRow.add(updateEnabledBox);
        JButton checkNow = new JButton(I18n.t("SettingsDialog.s40"));
        checkNow.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                if (main != null) main.checkUpdateAsync(true);
            }
        });
        updateRow.add(checkNow);
        p.add(updateRow, gc);

        JScrollPane sp = new JScrollPane(p);
''', 'about-pane')

# 3) loadValues：回填开关
rep(
'''        uiScaleBox.setSelectedItem(Integer.valueOf(c.uiScale));
        // 历史备份
''',
'''        uiScaleBox.setSelectedItem(Integer.valueOf(c.uiScale));
        // v3.7.0 wxr：更新检查开关
        updateEnabledBox.setSelected(c.updateCheckEnabled);
        // 历史备份
''', 'load')

# 4) saveAndApply：保存开关
rep(
'''            c.uiScale = us == null ? 100 : us;
            // 历史备份
''',
'''            c.uiScale = us == null ? 100 : us;
            // v3.7.0 wxr：更新检查开关
            c.updateCheckEnabled = updateEnabledBox.isSelected();
            // 历史备份
''', 'save')

io.open(p, 'w', encoding='utf-8').write(s)
print('OK SettingsDialog update patch applied')

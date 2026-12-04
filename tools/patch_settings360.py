# -*- coding: utf-8 -*-
# wxr 2026-12-04 v3.6.0：设置中心外观页加「界面字号」「界面缩放」，并接回被遗漏的代码字号 fontBox
import io

P = r'D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\ui\SettingsDialog.java'
s = io.open(P, encoding='utf-8').read()
orig = s

# 1) 新字段
anchor = 'private final JComboBox<Integer> fontBox = new JComboBox<Integer>();'
assert anchor in s
s = s.replace(anchor, anchor + '''
    // v3.6.0 wxr：全局界面字号与缩放
    private final JComboBox<Integer> uiFontBox = new JComboBox<Integer>();
    private final JComboBox<Integer> uiScaleBox = new JComboBox<Integer>();''', 1)

# 2) 外观页加三行（代码字号 + 界面字号 + 缩放）
old = '''        p.add(langBox, gc);
        return p;
    }

    // ---------- 页 3：历史备份 ----------'''
new = '''        p.add(langBox, gc);
        // v3.6.0 wxr：字号与缩放——参考 web 组件库「用户能一眼看清」原则，三项集中外观页
        int[] fontSizes = {12, 13, 14, 15, 16, 17, 18, 20, 22};
        for (int v : fontSizes) fontBox.addItem(v);
        for (int v : fontSizes) uiFontBox.addItem(v);
        int[] scales = {80, 90, 100, 110, 120, 130, 140, 150};
        for (int v : scales) uiScaleBox.addItem(v);
        String[] sizeLabels = {
                I18n.t("SettingsDialog.s36"),  // 代码字号
                I18n.t("SettingsDialog.s37"),  // 界面字号
                I18n.t("SettingsDialog.s38")   // 界面缩放
        };
        JComboBox<Integer>[] boxes = new JComboBox[]{fontBox, uiFontBox, uiScaleBox};
        for (int i = 0; i < boxes.length; i++) {
            gc.gridx = 0; gc.gridy = i + 2; gc.fill = GridBagConstraints.NONE; gc.weightx = 0;
            p.add(new JLabel(sizeLabels[i]), gc);
            gc.gridx = 1; gc.fill = GridBagConstraints.HORIZONTAL; gc.weightx = 1;
            p.add(boxes[i], gc);
        }
        return p;
    }

    // ---------- 页 3：历史备份 ----------'''
assert old in s
s = s.replace(old, new, 1)

# 3) loadValues 加载三个值
old = '''        langBox.setSelectedIndex("en".equals(c.uiLanguage) ? 1
                : "ja".equals(c.uiLanguage) ? 2 : "ko".equals(c.uiLanguage) ? 3 : 0);'''
new = '''        langBox.setSelectedIndex("en".equals(c.uiLanguage) ? 1
                : "ja".equals(c.uiLanguage) ? 2 : "ko".equals(c.uiLanguage) ? 3 : 0);
        // v3.6.0 wxr：字号/缩放回填
        fontBox.setSelectedItem(Integer.valueOf(c.editorFontSize));
        uiFontBox.setSelectedItem(Integer.valueOf(c.uiFontSize));
        uiScaleBox.setSelectedItem(Integer.valueOf(c.uiScale));'''
assert old in s
s = s.replace(old, new, 1)

# 4) saveAndApply 保存三个值 + 应用全局字号
old = '''            // 历史备份
            c.historyEnabled = histEnabled.isSelected();'''
new = '''            // v3.6.0 wxr：字号/缩放
            Integer fs = (Integer) fontBox.getSelectedItem();
            c.editorFontSize = fs == null ? 15 : fs;
            Integer ufs = (Integer) uiFontBox.getSelectedItem();
            c.uiFontSize = ufs == null ? 13 : ufs;
            Integer us = (Integer) uiScaleBox.getSelectedItem();
            c.uiScale = us == null ? 100 : us;
            // 历史备份
            c.historyEnabled = histEnabled.isSelected();'''
assert old in s
s = s.replace(old, new, 1)

old = '''        main.applyEditorFontSize(c.editorFontSize);'''
new = '''        main.applyEditorFontSize(c.editorFontSize);
        // v3.6.0 wxr：全局字号即时应用（不重建窗口）
        ModernUI.applyFontSize(main);
        for (java.awt.Window w : java.awt.Window.getWindows()) {
            if (w != main && w.isShowing()) ModernUI.applyFontSize(w);
        }'''
assert old in s
s = s.replace(old, new, 1)

assert s != orig
io.open(P, 'w', encoding='utf-8', newline='\n').write(s)
print('SettingsDialog.java patched: uiFontBox/uiScaleBox/fontBox wired')

# -*- coding: utf-8 -*-
# wxr 2026-12-04 v3.6.0：搜索菜单按功能归类（查找/替换/导航/工程搜索四组）+ 查找对话框尺寸合理化
import io

# ---------- 1. 搜索菜单归类（加分隔线） ----------
P = r'D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\ui\MainFrame.java'
s = io.open(P, encoding='utf-8').read()
old = '''        mSearch.add(miFindCur);
        mSearch.add(miFindNext);
        mSearch.add(miFindPrev);
        mSearch.add(miGoto);
        mSearch.add(miSearch);
        mSearch.add(miReplace);
        mSearch.add(miReplaceAllFiles);
        mSearch.add(miHistory);
        mSearch.add(miBookmark);
        mSearch.add(miClearFilter);'''
new = '''        // v3.6.0 wxr：搜索菜单按「查找 → 替换 → 导航 → 工程级」四组归类（Notepad++ 风格）
        mSearch.add(miFindCur);
        mSearch.add(miFindNext);
        mSearch.add(miFindPrev);
        mSearch.addSeparator();
        mSearch.add(miReplace);
        mSearch.addSeparator();
        mSearch.add(miGoto);
        mSearch.add(miBookmark);
        mSearch.add(miHistory);
        mSearch.addSeparator();
        mSearch.add(miSearch);
        mSearch.add(miReplaceAllFiles);
        mSearch.add(miClearFilter);'''
assert old in s
s = s.replace(old, new, 1)
io.open(P, 'w', encoding='utf-8', newline='\n').write(s)
print('MainFrame search menu grouped')

# ---------- 2. 查找对话框尺寸 ----------
P2 = r'D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\ui\FindReplaceDialog.java'
s2 = io.open(P2, encoding='utf-8').read()
assert 'setSize(760, 540);' in s2
s2 = s2.replace('setSize(760, 540);',
                'setSize(700, 470); // v3.6.0 wxr：窗口尺寸合理化（1366x850 屏占比 < 40%，不遮挡代码区）', 1)
io.open(P2, 'w', encoding='utf-8', newline='\n').write(s2)
print('FindReplaceDialog size 700x470')

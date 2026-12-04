# -*- coding: utf-8 -*-
# wxr 2026-12-04 v3.6.0：Config 加全局 UI 缩放/字号字段
import io

P = r'D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\core\Config.java'
s = io.open(P, encoding='utf-8').read()
orig = s

# 1) 版本号
assert 'VERSION = "3.5.1"' in s
s = s.replace('VERSION = "3.5.1"', 'VERSION = "3.6.0"', 1)

# 2) 新字段（放 editorFontSize 后）
anchor = 'public volatile int editorFontSize = 15;'
assert anchor in s
s = s.replace(anchor, anchor + '''
    // v3.6.0 wxr 2026-12-04：全局界面字号（10~22）与缩放百分比（80~150），覆盖菜单/树/标签/表格/对话框
    public volatile int uiFontSize = 13;
    public volatile int uiScale = 100;''', 1)

# 3) load 读取
anchor = 'editorFontSize = intProp(p, "editorFontSize", 15);'
assert anchor in s
s = s.replace(anchor, anchor + '''
        uiFontSize = intProp(p, "uiFontSize", 13);
        if (uiFontSize < 10 || uiFontSize > 22) uiFontSize = 13;
        uiScale = intProp(p, "uiScale", 100);
        if (uiScale < 80 || uiScale > 150) uiScale = 100;''', 1)

# 4) save 写入
anchor = 'p.setProperty("editorFontSize", String.valueOf(editorFontSize));'
assert anchor in s
s = s.replace(anchor, anchor + '''
        p.setProperty("uiFontSize", String.valueOf(uiFontSize));
        p.setProperty("uiScale", String.valueOf(uiScale));''', 1)

assert s != orig
io.open(P, 'w', encoding='utf-8', newline='\n').write(s)
print('Config.java patched: VERSION=3.6.0, uiFontSize/uiScale added')

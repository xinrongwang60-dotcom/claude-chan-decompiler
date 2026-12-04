# -*- coding: utf-8 -*-
"""v3.7.0 wxr：给 CodeView 加导航动作接口、Ctrl+点击跳转、右键三个导航入口。"""
import io, sys

P = r"D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\ui\CodeView.java"
s = io.open(P, encoding="utf-8").read()
orig = s

def rep(old, new, tag):
    global s
    if old not in s:
        print("MISS:", tag); sys.exit(2)
    if s.count(old) != 1:
        print("AMBIG:", tag, s.count(old)); sys.exit(3)
    s = s.replace(old, new, 1)
    print("OK:", tag)

# 1) NavAction 接口（放在 WordAction 后）
rep(
'''    /** 选中单词后的动作（查找引用等） */
    public interface WordAction {
        void onWord(String word);
    }
''',
'''    /** 选中单词后的动作（查找引用等） */
    public interface WordAction {
        void onWord(String word);
    }

    /** 代码导航动作（v3.7.0 wxr）：kind 0=跳转定义 1=调用者 2=继承层级 */
    public interface NavAction {
        void navigate(String word, int kind);
    }
''', "NavAction interface")

# 2) 字段
rep(
'''    private PosListener posListener;
    private WordAction wordAction;
    private WordAction mappingAction;
''',
'''    private PosListener posListener;
    private WordAction wordAction;
    private WordAction mappingAction;
    private NavAction navAction;
''', "navAction field")

# 3) setter（放在 setMappingAction 后）
rep(
'''    void setMappingAction(WordAction a) {
        mappingAction = a;
    }
''',
'''    void setMappingAction(WordAction a) {
        mappingAction = a;
    }

    /** 注册代码导航动作（v3.7.0）：Ctrl+点击跳定义 / 右键调用者与继承 */
    void setNavAction(NavAction a) {
        navAction = a;
    }
''', "setNavAction")

# 4) 右键菜单：在 pop.add(miMap) 后插入导航三项 + 分隔
rep(
'''        pop.add(miRef);
        pop.add(miMap);
        pop.addSeparator();
''',
'''        pop.add(miRef);
        pop.add(miMap);
        pop.addSeparator();
        final JMenuItem miGoto = new JMenuItem(I18n.t("CodeView.s391"));
        miGoto.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) { fireNav(0); }
        });
        final JMenuItem miCallers = new JMenuItem(I18n.t("CodeView.s392"));
        miCallers.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) { fireNav(1); }
        });
        final JMenuItem miHierarchy = new JMenuItem(I18n.t("CodeView.s393"));
        miHierarchy.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent e) { fireNav(2); }
        });
        pop.add(miGoto);
        pop.add(miCallers);
        pop.add(miHierarchy);
        pop.addSeparator();
''', "popup nav items")

# 5) maybeShow 里 enable 三个导航项
rep(
'''                miMap.setEnabled(mappingAction != null && w != null);
                miMap.setText(w == null ? I18n.t("CodeView.s374") : I18n.t("CodeView.s375") + w + "」");
''',
'''                miMap.setEnabled(mappingAction != null && w != null);
                miMap.setText(w == null ? I18n.t("CodeView.s374") : I18n.t("CodeView.s375") + w + "」");
                miGoto.setEnabled(navAction != null && w != null);
                miCallers.setEnabled(navAction != null && w != null);
                miHierarchy.setEnabled(navAction != null && w != null);
''', "popup enable nav")

# 6) 鼠标监听：加 mouseClicked 处理 Ctrl+点击跳定义
rep(
'''        pane.addMouseListener(new MouseAdapter() {
            public void mousePressed(MouseEvent e) {
                maybeShow(e);
            }
''',
'''        pane.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                // v3.7.0 wxr：Ctrl+左键点击方法名直接跳转定义
                if (navAction != null && e.isControlDown() && !e.isPopupTrigger()
                        && e.getButton() == MouseEvent.BUTTON1) {
                    try {
                        int off = pane.viewToModel(e.getPoint());
                        if (off >= 0) {
                            String text = pane.getText();
                            int a = off, b = off;
                            if (a < text.length() && isIdent(text.charAt(a))) {
                                while (a > 0 && isIdent(text.charAt(a - 1))) a--;
                                while (b < text.length() && isIdent(text.charAt(b))) b++;
                                String w = text.substring(a, b);
                                if (!w.isEmpty()) navAction.navigate(w, 0);
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
            }

            public void mousePressed(MouseEvent e) {
                maybeShow(e);
            }
''', "ctrl-click nav")

# 7) fireNav helper（放在 selectedWord 前）
rep(
'''    /** 取选中文本；没有选区则取光标附近的标识符（字母数字 _$） */
    private String selectedWord() {
''',
'''    /** 触发导航动作（v3.7.0 wxr） */
    private void fireNav(int kind) {
        String w = selectedWord();
        if (w != null && navAction != null) navAction.navigate(w, kind);
    }

    /** 取选中文本；没有选区则取光标附近的标识符（字母数字 _$） */
    private String selectedWord() {
''', "fireNav helper")

# 文件头更新日期
s = s.replace("更新时间：2026-12-04（v3.6.0）", "更新时间：2026-12-04（v3.7.0）", 1)

assert s != orig
io.open(P, "w", encoding="utf-8").write(s)
print("DONE CodeView patched")
